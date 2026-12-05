package com.mguarinos.fridgetorecipe.model.download

import com.mguarinos.fridgetorecipe.model.CONTENT
import com.mguarinos.fridgetorecipe.model.FAKE_TOKEN
import com.mguarinos.fridgetorecipe.model.FakeSpace
import com.mguarinos.fridgetorecipe.model.FakeTokenStore
import com.mguarinos.fridgetorecipe.model.ModelEnvironment
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.TransferPhase
import com.mguarinos.fridgetorecipe.model.assertModelError
import com.mguarinos.fridgetorecipe.model.partial
import com.mguarinos.fridgetorecipe.model.response
import com.mguarinos.fridgetorecipe.model.testEnvironment
import com.mguarinos.fridgetorecipe.model.testHttp
import com.mguarinos.fridgetorecipe.model.testSpec
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.Headers
import okio.Buffer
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

class ModelDownloaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val cdn = MockWebServer()
    private val spec = testSpec()
    private val gated = testSpec(gated = true)

    @Before
    fun start() {
        server.start()
        cdn.start()
    }

    @After
    fun stop() {
        server.close()
        cdn.close()
    }

    private fun environment(model: ModelSpec = spec, token: String? = null, space: FakeSpace = FakeSpace()) =
        testEnvironment(folder.root, server, listOf(model), FakeTokenStore(token), space)

    private fun ModelEnvironment.part(model: ModelSpec = spec) = storage.downloadPart(model)

    private fun ModelEnvironment.writePart(bytes: ByteArray, model: ModelSpec = spec): File = part(model).apply {
        parentFile!!.mkdirs()
        writeBytes(bytes)
    }

    private fun ModelEnvironment.assertInstalled(model: ModelSpec = spec) {
        assertArrayEquals(CONTENT, storage.installedFile(model)!!.readBytes())
        assertFalse(part(model).exists())
    }

    @Test
    fun freshDownloadUsesPinnedUrlAndInstallsAtomically() = runBlocking {
        val env = environment()
        server.enqueue(response(200, CONTENT))

        env.downloader.download(spec)

        env.assertInstalled()
        val request = server.takeRequest()
        assertEquals("/org/repo/resolve/abc123/test-model.litertlm", request.url.encodedPath)
        assertNull(request.headers["Range"])
        assertNull(request.headers["Authorization"])
    }

    @Test
    fun publicModelsNeverSendAStoredToken() = runBlocking {
        val env = environment(token = FAKE_TOKEN)
        server.enqueue(response(200, CONTENT))

        env.downloader.download(spec)

        assertNull(server.takeRequest().headers["Authorization"])
    }

    @Test
    fun installedModelIsNotFetchedAgain() = runBlocking {
        val env = environment()
        env.storage.modelDir(spec).mkdirs()
        env.storage.modelFile(spec).writeBytes(CONTENT)

        env.downloader.download(spec)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun resumesWithRangeAndVerifiesTheWholeFile() = runBlocking {
        val env = environment()
        env.writePart(CONTENT.copyOfRange(0, 1000))
        server.enqueue(partial(1000))
        val phases = mutableSetOf<TransferPhase>()

        env.downloader.download(spec) { phase, _, _ -> phases += phase }

        env.assertInstalled()
        assertEquals("bytes=1000-", server.takeRequest().headers["Range"])
        assertTrue(TransferPhase.VERIFYING in phases)
    }

    @Test
    fun resumeDetectsCorruptionInTheOldBytes() = runBlocking {
        val env = environment()
        env.writePart(ByteArray(1000))
        server.enqueue(partial(1000))

        assertModelError(ModelError.HASH_MISMATCH) { env.downloader.download(spec) }

        assertFalse(env.part().exists())
        assertNull(env.storage.installedFile(spec))
    }

    @Test
    fun restartsWhenTheServerIgnoresTheRange() = runBlocking {
        val env = environment()
        env.writePart(ByteArray(1000))
        server.enqueue(response(200, CONTENT))

        env.downloader.download(spec)

        env.assertInstalled()
    }

    @Test
    fun droppedConnectionKeepsThePartForTheNextAttempt() = runBlocking {
        val env = environment()
        server.enqueue(
            MockResponse.Builder()
                .body(Buffer().write(CONTENT))
                .onResponseBody(SocketEffect.ShutdownConnection)
                .build()
        )

        val failure = assertModelError(ModelError.NETWORK) { env.downloader.download(spec) }

        assertTrue(failure.retryable)
        val kept = env.part().length().toInt()
        assertTrue("kept $kept bytes", kept in 1 until CONTENT.size)
        server.enqueue(partial(kept))
        env.downloader.download(spec)
        env.assertInstalled()
    }

    @Test
    fun rejectsAMisplacedRange() = runBlocking {
        val env = environment()
        env.writePart(CONTENT.copyOfRange(0, 1000))
        server.enqueue(partial(500))

        val failure = assertModelError(ModelError.NETWORK) { env.downloader.download(spec) }

        assertTrue(failure.retryable)
        assertFalse(env.part().exists())
    }

    @Test
    fun completePartIsVerifiedWithoutTheNetwork() = runBlocking {
        val env = environment()
        env.writePart(CONTENT)

        env.downloader.download(spec)

        env.assertInstalled()
        assertEquals(0, server.requestCount)
    }

    @Test
    fun rangeNotSatisfiableVerifiesWhatIsThere() = runBlocking {
        val env = environment()
        env.writePart(CONTENT.copyOfRange(0, 1000))
        server.enqueue(response(416))

        assertModelError(ModelError.SIZE_MISMATCH) { env.downloader.download(spec) }

        assertFalse(env.part().exists())
    }

    @Test
    fun hashMismatchDeletesThePart() = runBlocking {
        val env = environment()
        val flipped = CONTENT.copyOf().also { it[2000] = (it[2000] + 1).toByte() }
        server.enqueue(response(200, flipped))

        assertModelError(ModelError.HASH_MISMATCH) { env.downloader.download(spec) }

        assertFalse(env.part().exists())
        assertNull(env.storage.installedFile(spec))
    }

    @Test
    fun wrongAnnouncedSizeIsRejected() = runBlocking {
        val env = environment()
        server.enqueue(response(200, CONTENT.copyOf(CONTENT.size - 1)))

        assertModelError(ModelError.SIZE_MISMATCH) { env.downloader.download(spec) }

        assertFalse(env.part().exists())
    }

    @Test
    fun bodyEndingEarlyWithoutALengthIsASizeMismatch() = runBlocking {
        val env = environment()
        server.enqueue(MockResponse.Builder().chunkedBody(Buffer().write(CONTENT, 0, 5000), 1024).build())

        assertModelError(ModelError.SIZE_MISMATCH) { env.downloader.download(spec) }

        assertFalse(env.part().exists())
    }

    @Test
    fun notEnoughSpaceStopsBeforeAnyRequest() = runBlocking {
        val env = environment(space = FakeSpace(free = 100L * 1024 * 1024))

        assertModelError(ModelError.NO_SPACE) { env.downloader.download(spec) }

        assertEquals(0, server.requestCount)
    }

    @Test
    fun gatedModelWithoutATokenSendsNothing() = runBlocking {
        val env = environment(gated)

        assertModelError(ModelError.BAD_TOKEN) { env.downloader.download(gated) }

        assertEquals(0, server.requestCount)
    }

    @Test
    fun statusCodesMapToErrors() = runBlocking {
        val env = environment(gated, FAKE_TOKEN)
        val cases = mapOf(
            401 to (ModelError.BAD_TOKEN to false),
            403 to (ModelError.LICENCE_NOT_ACCEPTED to false),
            404 to (ModelError.UNKNOWN to false),
            429 to (ModelError.NETWORK to true),
            500 to (ModelError.NETWORK to true)
        )
        cases.forEach { (code, expected) ->
            server.enqueue(response(code))
            val failure = assertModelError(expected.first) { env.downloader.download(gated) }
            assertEquals("retryable for $code", expected.second, failure.retryable)
        }
    }

    @Test
    fun tokenIsKeptOnTheSameHostOnly() = runBlocking {
        val env = environment(gated, FAKE_TOKEN)
        env.writePart(CONTENT.copyOfRange(0, 1000), gated)
        server.enqueue(response(307, null, "Location" to "/api/resolve-cache/file"))
        server.enqueue(response(302, null, "Location" to cdn.url("/blob?sig=1").toString()))
        cdn.enqueue(partial(1000))

        env.downloader.download(gated)

        env.assertInstalled(gated)
        assertEquals("Bearer $FAKE_TOKEN", server.takeRequest().headers["Authorization"])
        assertEquals("Bearer $FAKE_TOKEN", server.takeRequest().headers["Authorization"])
        val onCdn = cdn.takeRequest()
        assertNull(onCdn.headers["Authorization"])
        assertEquals("bytes=1000-", onCdn.headers["Range"])
    }

    @Test
    fun anotherHostNameOnTheSamePortDoesNotGetTheToken() = runBlocking {
        val env = environment(gated, FAKE_TOKEN)
        val base = server.url("/")
        val other = base.newBuilder().host(if (base.host == "localhost") "127.0.0.1" else "localhost").build()
        server.enqueue(response(302, null, "Location" to other.resolve("/elsewhere").toString()))
        // Back on the first host: the token stays dropped.
        server.enqueue(response(302, null, "Location" to base.resolve("/back").toString()))
        server.enqueue(response(200, CONTENT))

        env.downloader.download(gated)

        assertEquals("Bearer $FAKE_TOKEN", server.takeRequest().headers["Authorization"])
        assertNull(server.takeRequest().headers["Authorization"])
        assertNull(server.takeRequest().headers["Authorization"])
    }

    @Test
    fun refusalByTheCdnIsRetried() = runBlocking {
        val env = environment(gated, FAKE_TOKEN)
        server.enqueue(response(302, null, "Location" to cdn.url("/blob").toString()))
        cdn.enqueue(response(403))

        val failure = assertModelError(ModelError.NETWORK) { env.downloader.download(gated) }

        assertTrue(failure.retryable)
    }

    @Test
    fun followsAtMostFiveRedirects() = runBlocking {
        val env = environment()
        repeat(5) { server.enqueue(response(302, null, "Location" to "/hop$it")) }
        server.enqueue(response(200, CONTENT))
        env.downloader.download(spec)
        env.assertInstalled()

        env.storage.modelFile(spec).delete()
        repeat(6) { server.enqueue(response(302, null, "Location" to "/hop$it")) }
        assertModelError(ModelError.NETWORK) { env.downloader.download(spec) }
        assertEquals(12, server.requestCount)
    }

    @Test
    fun refusesDisallowedRedirectTargets() = runBlocking {
        val http = testHttp(server) { it.port == server.port }
        server.enqueue(response(302, null, "Location" to cdn.url("/blob").toString()))

        assertModelError(ModelError.NETWORK) {
            http.get(server.url("/file"), null, Headers.Builder().build()) { _, _ -> }
        }

        assertEquals(0, cdn.requestCount)
    }

    @Test
    fun productionClientRequiresHttps() = runBlocking {
        val http = HfHttp(okhttp3.OkHttpClient())

        assertModelError(ModelError.NETWORK) {
            http.get(server.url("/file"), null, Headers.Builder().build()) { _, _ -> }
        }

        assertEquals(0, server.requestCount)
    }

    @Test
    fun cancellationAbortsAStalledTransfer() = runBlocking {
        val env = environment()
        server.enqueue(
            MockResponse.Builder()
                .body(Buffer().write(CONTENT))
                .throttleBody(1024, 1, TimeUnit.SECONDS)
                .build()
        )
        val job = launch(Dispatchers.Default) { env.downloader.download(spec) }
        server.takeRequest()
        delay(300)

        withTimeout(10_000) { job.cancelAndJoin() }

        assertNull(env.storage.installedFile(spec))
    }
}
