package com.mguarinos.fridgetorecipe.model.download

import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelException
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.addDebugHttpLogging
import java.io.IOException
import java.nio.CharBuffer
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private const val MAX_REDIRECTS = 5
private const val CONNECT_TIMEOUT_SECONDS = 30L
private const val READ_TIMEOUT_SECONDS = 60L
private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    .addDebugHttpLogging()
    .build()

/**
 * GET requests to Hugging Face with redirects followed by hand: the token is only ever sent to
 * [baseUrl]'s scheme, host and port, and is dropped for good as soon as a redirect leaves them.
 * Other headers (such as `Range`) are kept. [isAllowed] restricts every hop to HTTPS.
 */
class HfHttp(
    client: OkHttpClient = defaultHttpClient(),
    val baseUrl: HttpUrl = "https://huggingface.co/".toHttpUrl(),
    private val isAllowed: (HttpUrl) -> Boolean = { it.isHttps }
) {
    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /**
     * Runs [block] on the final response, on an IO thread; cancelling the caller aborts the request.
     * The flag passed to [block] says whether that response came from the token host.
     */
    suspend fun <T> get(
        url: HttpUrl,
        token: CharArray?,
        headers: Headers,
        block: suspend (response: Response, fromHub: Boolean) -> T
    ): T = withContext(Dispatchers.IO) {
        var current = url
        var tokenAllowed = true
        var outcome: Outcome<T>? = null
        var hops = 0
        while (outcome !is Outcome.Done) {
            if (!isAllowed(current) || hops++ > MAX_REDIRECTS) throw ModelException(ModelError.NETWORK)
            val fromHub = isHub(current)
            tokenAllowed = tokenAllowed && fromHub
            val request = Request.Builder()
                .url(current)
                .headers(headers)
                // Keeps byte counts and ranges meaningful.
                .header("Accept-Encoding", "identity")
                .apply { if (tokenAllowed && token != null) header("Authorization", bearer(token)) }
                .build()
            val from = current
            outcome = execute(request) { response ->
                val location = response.header("Location")
                if (response.code in REDIRECT_CODES && location != null) {
                    Outcome.Redirect(from.resolve(location) ?: throw ModelException(ModelError.NETWORK))
                } else {
                    Outcome.Done(block(response, fromHub))
                }
            }
            if (outcome is Outcome.Redirect) current = outcome.url
        }
        outcome.value
    }

    private suspend fun <T> execute(request: Request, block: suspend (Response) -> T): T {
        val call = client.newCall(request)
        return try {
            coroutineScope {
                // Blocking reads only stop when the call itself is cancelled.
                val canceller = launch {
                    try {
                        awaitCancellation()
                    } finally {
                        call.cancel()
                    }
                }
                try {
                    call.execute().use { block(it) }
                } finally {
                    canceller.cancel()
                }
            }
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            throw e
        }
    }

    private fun isHub(url: HttpUrl) =
        url.scheme == baseUrl.scheme && url.host == baseUrl.host && url.port == baseUrl.port

    private fun bearer(token: CharArray): String = StringBuilder("Bearer ").append(CharBuffer.wrap(token)).toString()

    private sealed interface Outcome<out T> {
        data class Redirect(val url: HttpUrl) : Outcome<Nothing>
        data class Done<T>(val value: T) : Outcome<T>
    }
}

/** Maps an unsuccessful status. Only the token host speaks for the token and the licence. */
fun httpFailure(spec: ModelSpec, code: Int, fromHub: Boolean): ModelException = when {
    fromHub && spec.gated && code == 401 -> ModelException(ModelError.BAD_TOKEN, spec.id)
    fromHub && spec.gated && code == 403 -> ModelException(ModelError.LICENCE_NOT_ACCEPTED, spec.id)
    // Signed CDN links expire; a new attempt gets a fresh one.
    !fromHub && (code == 401 || code == 403) -> ModelException(ModelError.NETWORK, spec.id, retryable = true)
    code == 408 || code == 429 || code >= 500 -> ModelException(ModelError.NETWORK, spec.id, retryable = true)
    else -> ModelException(ModelError.UNKNOWN, spec.id)
}
