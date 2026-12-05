package com.mguarinos.fridgetorecipe.model

import com.mguarinos.fridgetorecipe.model.download.HfHttp
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import okhttp3.Headers
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DebugHttpLoggingTest {
    private val server = MockWebServer()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    @Test
    fun logsNeitherTheTokenNorSignedQueries() = runBlocking {
        val lines = CopyOnWriteArrayList<String>()
        val http = HfHttp(OkHttpClient.Builder().addDebugHttpLogging { lines += it }.build(), server.url("/")) { true }
        server.enqueue(response(302, null, "Location" to "/blob?X-Signature=topsecret"))
        server.enqueue(response(200, "ok".toByteArray()))

        http.get(server.url("/file"), FAKE_TOKEN.toCharArray(), Headers.Builder().build()) { _, _ -> }

        val log = lines.joinToString("\n")
        assertTrue(log, log.contains("Authorization: ██"))
        assertTrue(log, log.contains("200"))
        assertFalse(log, log.contains(FAKE_TOKEN))
        assertFalse(log, log.contains("Bearer"))
        assertFalse(log, log.contains("topsecret"))
    }
}
