package com.mguarinos.fridgetorecipe.eval

import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.llm.ChatTurn
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.LlmEngine
import com.mguarinos.fridgetorecipe.llm.LlmEvent
import com.mguarinos.fridgetorecipe.llm.SamplerParams
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach

class RecordedCall(val systemPrompt: String, val userPrompt: String) {
    val output = StringBuffer()

    @Volatile
    var stats: GenerationStats? = null

    @Volatile
    var error: String? = null
}

/**
 * Passes everything through to the real engine and notes what each model call was asked and what it
 * returned, including calls that fail and therefore produce no GenerationEvent.AttemptFinished.
 */
class CallRecorder(private val manager: EngineManager) : EngineManager by manager {
    val calls = CopyOnWriteArrayList<RecordedCall>()

    override suspend fun ensureLoaded(): LlmEngine = Recording(manager.ensureLoaded())

    private inner class Recording(private val engine: LlmEngine) : LlmEngine by engine {
        override fun generate(
            systemPrompt: String,
            userPrompt: String,
            params: SamplerParams,
            history: List<ChatTurn>
        ): Flow<LlmEvent> {
            val call = RecordedCall(systemPrompt, userPrompt)
            calls += call
            return engine.generate(systemPrompt, userPrompt, params, history)
                .onEach { event ->
                    when (event) {
                        is LlmEvent.Chunk -> call.output.append(event.text)
                        is LlmEvent.Completed -> call.stats = event.stats
                    }
                }
                .onCompletion { cause -> call.error = cause?.let { "${it.javaClass.simpleName}: ${it.message}" } }
        }
    }
}
