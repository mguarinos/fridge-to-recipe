@file:OptIn(ExperimentalApi::class)

package com.mguarinos.fridgetorecipe.llm

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.BenchmarkInfo
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import java.io.File
import kotlin.random.Random

/** [LlmRuntime] backed by litertlm-android. */
internal class LiteRtRuntime(private val nativeLibraryDir: String, private val cacheDir: File) : LlmRuntime {
    override fun createEngine(modelPath: String, backend: BackendKind): RuntimeEngine {
        // Read by Engine.initialize(), so it has to be set before the engine is created.
        ExperimentalFlags.enableBenchmark = true
        cacheDir.mkdirs()
        val engine = Engine(
            EngineConfig(
                modelPath = modelPath,
                backend = when (backend) {
                    BackendKind.CPU -> Backend.CPU()
                    // The vendor dispatch library is loaded by path from this directory.
                    BackendKind.NPU -> Backend.NPU(nativeLibraryDir = nativeLibraryDir)
                },
                cacheDir = cacheDir.absolutePath
            )
        )
        try {
            engine.initialize()
        } catch (error: Throwable) {
            runCatching { engine.close() }
            throw error
        }
        val context = runCatching { ModelInfo.from(modelPath).use { it.maxContextTokens() } }.getOrNull()
        return LiteRtEngine(engine, backend, context?.takeIf { it > 0 })
    }

    private class LiteRtEngine(
        private val engine: Engine,
        private val backend: BackendKind,
        override val maxContextTokens: Int?
    ) : RuntimeEngine {
        override fun createConversation(
            systemPrompt: String,
            params: SamplerParams,
            history: List<ChatTurn>
        ): RuntimeConversation = LiteRtConversation(
            engine.createConversation(
                ConversationConfig(
                    systemInstruction = systemPrompt.takeIf { it.isNotBlank() }?.let { Contents.of(it) },
                    initialMessages = history.map {
                        if (it.fromUser) Message.user(it.text) else Message.model(it.text)
                    },
                    samplerConfig = samplerConfig(backend, params, Random.nextInt(1, Int.MAX_VALUE)),
                    enableResponseFormat = params.jsonSchema != null
                )
            ),
            params.jsonSchema?.let { ResponseFormat.json(it) }
        )

        override fun close() = engine.close()
    }

    private class LiteRtConversation(private val conversation: Conversation, private val format: ResponseFormat?) :
        RuntimeConversation {
        override fun send(prompt: String, listener: RuntimeListener) {
            // The callback API is used instead of the Flow one: cancelling that Flow does not stop
            // the native generation in 0.20.1.
            conversation.sendMessageAsync(
                prompt,
                object : MessageCallback {
                    override fun onMessage(message: Message) = listener.onText(message.text())
                    override fun onDone() = listener.onDone()
                    override fun onError(throwable: Throwable) = listener.onError(throwable)
                },
                responseFormat = format
            )
        }

        override fun cancel() = conversation.cancelProcess()

        override fun metrics(): RuntimeMetrics = runtimeMetrics(
            benchmark = runCatching { conversation.getBenchmarkInfo() }.getOrNull(),
            tokenCount = runCatching { conversation.getTokenCount() }.getOrNull()
        )

        override fun close() = conversation.close()
    }
}

private fun Message.text(): String = contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }

/**
 * NPU executors sample inside the compiled model and reject a custom sampler, so none is passed.
 * On CPU each call gets its own [seed]; the library default (0) would repeat the same answer.
 */
internal fun samplerConfig(backend: BackendKind, params: SamplerParams, seed: Int): SamplerConfig? = when (backend) {
    BackendKind.NPU -> null
    BackendKind.CPU -> SamplerConfig(
        topK = params.topK,
        topP = params.topP.toDouble(),
        temperature = params.temperature.toDouble(),
        seed = seed
    )
}

/** The runtime reports zero for values it did not measure; those become null. */
internal fun runtimeMetrics(benchmark: BenchmarkInfo?, tokenCount: Int?) = RuntimeMetrics(
    nativeInitSeconds = benchmark?.initTimeInSecond.measured(),
    prefillTokens = benchmark?.lastPrefillTokenCount.measured(),
    prefillTokensPerSecond = benchmark?.lastPrefillTokensPerSecond.measured(),
    decodeTokens = benchmark?.lastDecodeTokenCount.measured(),
    decodeTokensPerSecond = benchmark?.lastDecodeTokensPerSecond.measured(),
    timeToFirstTokenSeconds = benchmark?.timeToFirstTokenInSecond.measured(),
    contextTokens = tokenCount.measured()
)

private fun Double?.measured(): Double? = this?.takeIf { it.isFinite() && it > 0.0 }

private fun Int?.measured(): Int? = this?.takeIf { it > 0 }
