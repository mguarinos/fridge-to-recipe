package com.mguarinos.fridgetorecipe.model.importer

import com.mguarinos.fridgetorecipe.model.CONTENT
import com.mguarinos.fridgetorecipe.model.FAKE_TOKEN
import com.mguarinos.fridgetorecipe.model.FakeSpace
import com.mguarinos.fridgetorecipe.model.FakeTokenStore
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.assertModelError
import com.mguarinos.fridgetorecipe.model.sha256
import com.mguarinos.fridgetorecipe.model.testEnvironment
import com.mguarinos.fridgetorecipe.model.testSpec
import com.mguarinos.fridgetorecipe.model.treeResponse
import java.io.File
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelImporterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val model = testSpec("first")
    private val otherContent = CONTENT.copyOf(CONTENT.size / 2)
    private val other = testSpec("second", otherContent)
    private val gated = testSpec("gated", sha = "", gated = true)

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun environment(
        specs: List<ModelSpec> = listOf(model, other),
        token: String? = null,
        space: FakeSpace = FakeSpace(),
        supported: List<ModelSpec> = specs
    ) = testEnvironment(folder.root, server, specs, FakeTokenStore(token), space) { supported }

    private fun source(bytes: ByteArray, size: Long? = bytes.size.toLong()) = ImportSource(size) { bytes.inputStream() }

    private fun leftovers() = File(folder.root, ".import").listFiles().orEmpty().toList()

    @Test
    fun detectsTheModelBySizeAndHash() = runBlocking {
        val env = environment()

        val result = env.importer.import(source(otherContent), "key")

        assertEquals("second", result.spec.id)
        assertTrue(result.copied)
        assertArrayEquals(otherContent, env.storage.installedFile(other)!!.readBytes())
        assertNull(env.storage.installedFile(model))
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun detectsTheModelWhenTheSizeIsUnknown() = runBlocking {
        val env = environment()

        assertEquals("first", env.importer.import(source(CONTENT, size = null), "key").spec.id)
    }

    @Test
    fun truncatedFileIsRejected() = runBlocking {
        val env = environment()
        val truncated = CONTENT.copyOf(CONTENT.size - 1)

        assertModelError(ModelError.WRONG_FILE) { env.importer.import(source(truncated), "key") }
        assertModelError(ModelError.WRONG_FILE) { env.importer.import(source(truncated, size = null), "key") }

        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun flippedByteIsRejected() = runBlocking {
        val env = environment()
        val flipped = CONTENT.copyOf().also { it[10] = (it[10] + 1).toByte() }

        val failure = assertModelError(ModelError.HASH_MISMATCH) { env.importer.import(source(flipped), "key") }

        assertEquals("first", failure.modelId)
        assertNull(env.storage.installedFile(model))
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun providerAnnouncingTheWrongSizeIsRejected() = runBlocking {
        val env = environment()

        assertModelError(ModelError.SIZE_MISMATCH) {
            env.importer.import(source(CONTENT.copyOf(100), size = CONTENT.size.toLong()), "key")
        }
        Unit
    }

    @Test
    fun unsupportedModelIsRefusedWithoutAModelId() = runBlocking {
        val env = environment(supported = listOf(other))

        val failure = assertModelError(ModelError.UNSUPPORTED_DEVICE) { env.importer.import(source(CONTENT), "key") }

        assertNull(failure.modelId)
    }

    @Test
    fun requiresFreeSpace() = runBlocking {
        val env = environment(space = FakeSpace(free = 0))

        assertModelError(ModelError.NO_SPACE) { env.importer.import(source(CONTENT), "key") }
        Unit
    }

    @Test
    fun installedModelIsNotCopiedAgain() = runBlocking {
        val env = environment()
        env.importer.import(source(CONTENT), "key")

        assertFalse(env.importer.import(source(CONTENT), "key").copied)
    }

    @Test
    fun importRemovesAStalePartialDownload() = runBlocking {
        val env = environment()
        env.storage.modelDir(model).mkdirs()
        env.storage.downloadPart(model).writeText("partial")

        env.importer.import(source(CONTENT), "key")

        assertFalse(env.storage.downloadPart(model).exists())
    }

    @Test
    fun gatedImportWithoutATokenFailsBeforeCopying() = runBlocking {
        val env = environment(listOf(gated))
        var opened = false
        val source = ImportSource(CONTENT.size.toLong()) {
            opened = true
            CONTENT.inputStream()
        }

        val failure = assertModelError(ModelError.BAD_TOKEN) { env.importer.import(source, "key") }

        assertEquals("gated", failure.modelId)
        assertFalse(opened)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun gatedImportVerifiesAgainstTheFetchedHash() = runBlocking {
        val env = environment(listOf(gated), FAKE_TOKEN)
        server.enqueue(treeResponse(gated, sha256(CONTENT)))

        env.importer.import(source(CONTENT, size = null), "key")

        assertArrayEquals(CONTENT, env.storage.installedFile(gated)!!.readBytes())
    }
}
