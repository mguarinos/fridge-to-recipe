package com.mguarinos.fridgetorecipe.model

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor

private val QUERY = Regex("""\?\S+""")
private val TOKEN = Regex("""hf_[A-Za-z0-9]+""")

/** Debug builds log request and response headers, without credentials or signed query strings. */
fun OkHttpClient.Builder.addDebugHttpLogging(log: (String) -> Unit = { Log.d("ModelHttp", it) }): OkHttpClient.Builder {
    val interceptor = HttpLoggingInterceptor { line ->
        log(line.replace(QUERY, "?<redacted>").replace(TOKEN, "hf_<redacted>"))
    }
    listOf("Authorization", "Cookie", "Set-Cookie").forEach(interceptor::redactHeader)
    interceptor.level = HttpLoggingInterceptor.Level.HEADERS
    // A network interceptor sees the headers as they are sent on every hop.
    return addNetworkInterceptor(interceptor)
}
