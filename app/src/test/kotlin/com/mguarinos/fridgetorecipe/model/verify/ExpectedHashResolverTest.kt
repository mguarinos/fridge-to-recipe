package com.mguarinos.fridgetorecipe.model.verify

import com.mguarinos.fridgetorecipe.model.CONTENT
import com.mguarinos.fridgetorecipe.model.FAKE_TOKEN
import com.mguarinos.fridgetorecipe.model.FakeTokenStore
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.TokenStore
import com.mguarinos.fridgetorecipe.model.assertModelError
import com.mguarinos.fridgetorecipe.model.response
import com.mguarinos.fridgetorecipe.model.sha256
import com.mguarinos.fridgetorecipe.model.storage.ModelStorage
import com.mguarinos.fridgetorecipe.model.testEnvironment
import com.mguarinos.fridgetorecipe.model.testHttp
import com.mguarinos.fridgetorecipe.model.testSpec
import com.mguarinos.fridgetorecipe.model.treeResponse
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExpectedHashResolverTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val gated = testSpec(sha = "", gated = true)
    private val hash = sha256(CONTENT)

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun resolver(tokens: TokenStore = FakeTokenStore(FAKE_TOKEN)) =
        ExpectedHashResolver(ModelStorage(folder.root), testHttp(server), tokens)

    @Test
    fun catalogValueNeedsNoRequest() = runBlocking {
        assertEquals(hash, resolver().resolve(testSpec()))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun readsTheLfsIdAtThePinnedRevisionAndCachesIt() = runBlocking {
        server.enqueue(treeResponse(gated, hash))

        assertEquals(hash, resolver().resolve(gated))
        // Cached: works without a token or a connection.
        assertEquals(hash, resolver(FakeTokenStore()).resolve(gated))

        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("/api/models/org/repo/tree/abc123", request.url.encodedPath)
        assertEquals("Bearer $FAKE_TOKEN", request.headers["Authorization"])
    }

    @Test
    fun tokenIsDroppedOnACrossHostRedirect() = runBlocking {
        val other = MockWebServer().apply { start() }
        try {
            server.enqueue(response(302, null, "Location" to other.url("/tree").toString()))
            other.enqueue(treeResponse(gated, hash))

            resolver().resolve(gated)

            assertNull(other.takeRequest().headers["Authorization"])
        } finally {
            other.close()
        }
    }

    @Test
    fun missingTokenIsReportedWithoutARequest() = runBlocking {
        assertModelError(ModelError.BAD_TOKEN) { resolver(FakeTokenStore()).resolve(gated) }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun maskedIdMeansTheLicenceWasNotAccepted() = runBlocking {
        server.enqueue(treeResponse(gated, "*".repeat(64)))

        assertModelError(ModelError.LICENCE_NOT_ACCEPTED) { resolver().resolve(gated) }
        Unit
    }

    @Test
    fun errorsAreMapped() = runBlocking {
        server.enqueue(response(401))
        assertModelError(ModelError.BAD_TOKEN) { resolver().resolve(gated) }
        server.enqueue(response(403))
        assertModelError(ModelError.LICENCE_NOT_ACCEPTED) { resolver().resolve(gated) }
        server.enqueue(response(503))
        assertModelError(ModelError.NETWORK) { resolver().resolve(gated) }
        server.enqueue(response(200, "<html>".toByteArray()))
        assertModelError(ModelError.UNKNOWN) { resolver().resolve(gated) }
        server.enqueue(response(200, "[]".toByteArray()))
        assertModelError(ModelError.UNKNOWN) { resolver().resolve(gated) }
        Unit
    }

    @Test
    fun downloadOfAGatedModelIsVerifiedAgainstTheFetchedHash() = runBlocking {
        val env = testEnvironment(folder.root, server, listOf(gated), FakeTokenStore(FAKE_TOKEN))
        server.enqueue(treeResponse(gated, sha256(byteArrayOf(1))))
        server.enqueue(response(200, CONTENT))

        assertModelError(ModelError.HASH_MISMATCH) { env.downloader.download(gated) }
        Unit
    }
}
