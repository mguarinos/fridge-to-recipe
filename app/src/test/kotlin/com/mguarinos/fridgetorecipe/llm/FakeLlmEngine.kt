package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Deterministic engine for tests and stubs. Each call consumes the next entry of [responses];
 * the last one repeats.
 */
class FakeLlmEngine(
    private val responses: List<Response> = listOf(Response.Text(CANNED_JSON)),
    private val chunkSize: Int = 16,
    private val chunkDelayMs: Long = 0
) : LlmEngine {
    sealed interface Response {
        data class Text(val text: String) : Response
        data class Error(val error: Throwable) : Response
    }

    private val mutableState = MutableStateFlow<EngineState>(EngineState.Unloaded)
    override val state: StateFlow<EngineState> = mutableState.asStateFlow()
    private val mutex = Mutex()

    val prompts = mutableListOf<Pair<String, String>>()

    override suspend fun load(spec: ModelSpec, file: File, backend: BackendKind) {
        mutableState.value = EngineState.Ready(spec.id, backend, loadTimeMs = 0)
    }

    val histories = mutableListOf<List<ChatTurn>>()

    override fun generate(
        systemPrompt: String,
        userPrompt: String,
        params: SamplerParams,
        history: List<ChatTurn>
    ): Flow<LlmEvent> = flow {
        mutex.withLock {
            histories += history
            val response = responses[minOf(prompts.size, responses.lastIndex)]
            prompts += systemPrompt to userPrompt
            when (response) {
                is Response.Error -> throw response.error
                is Response.Text -> {
                    val chunks = response.text.chunked(chunkSize)
                    for (chunk in chunks) {
                        delay(chunkDelayMs)
                        emit(LlmEvent.Chunk(chunk))
                    }
                    val ready = mutableState.value as? EngineState.Ready
                    emit(
                        LlmEvent.Completed(
                            GenerationStats(
                                modelId = ready?.modelId ?: "fake",
                                backend = ready?.backend ?: BackendKind.CPU,
                                chunkCount = chunks.size,
                                outputChars = response.text.length
                            )
                        )
                    )
                }
            }
        }
    }

    override suspend fun unload() {
        mutableState.value = EngineState.Unloaded
    }

    override fun close() {
        mutableState.value = EngineState.Unloaded
    }

    companion object {
        const val CANNED_JSON =
            """{"recipes":[{"title":"Tomato omelette","used":["eggs","tomato"],"missing":[],""" +
                """"steps":["Beat the eggs.","Cook with the tomato."],"minutes":10}]}"""
    }
}
