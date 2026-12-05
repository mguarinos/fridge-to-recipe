package com.mguarinos.fridgetorecipe.model

import okhttp3.OkHttpClient

/** Release builds never log HTTP traffic. */
fun OkHttpClient.Builder.addDebugHttpLogging(): OkHttpClient.Builder = this
