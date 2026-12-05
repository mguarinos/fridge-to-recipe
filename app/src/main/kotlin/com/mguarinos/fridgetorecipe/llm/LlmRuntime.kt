package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind

/**
 * The narrow slice of the native runtime that [LiteRtLmEngine] needs. It keeps the engine's
 * lifecycle, cancellation and statistics testable on the JVM, where the native library can't load.
 * All calls block and must run off the main thread.
 */
internal interface LlmRuntime {
    fun createEngine(modelPath: String, backend: BackendKind): RuntimeEngine
}

internal interface RuntimeEngine : AutoCloseable {
    val maxContextTokens: Int? get() = null

    fun createConversation(systemPrompt: String, params: SamplerParams, history: List<ChatTurn>): RuntimeConversation
}

internal interface RuntimeConversation : AutoCloseable {
    /** Returns at once; [listener] is called from a runtime thread. */
    fun send(prompt: String, listener: RuntimeListener)

    /** Asks a running [send] to stop; the listener still receives a final callback. */
    fun cancel()

    /** Only meaningful after [RuntimeListener.onDone]. */
    fun metrics(): RuntimeMetrics
}

internal interface RuntimeListener {
    fun onText(text: String)
    fun onDone()
    fun onError(error: Throwable)
}

/** Values reported by the runtime itself; null when it does not report them. */
internal data class RuntimeMetrics(
    val nativeInitSeconds: Double? = null,
    val prefillTokens: Int? = null,
    val prefillTokensPerSecond: Double? = null,
    val decodeTokens: Int? = null,
    val decodeTokensPerSecond: Double? = null,
    val timeToFirstTokenSeconds: Double? = null,
    val contextTokens: Int? = null
)

/** The native runtime reported a failure during generation. */
class LlmRuntimeException(message: String, cause: Throwable? = null) : Exception(message, cause)
