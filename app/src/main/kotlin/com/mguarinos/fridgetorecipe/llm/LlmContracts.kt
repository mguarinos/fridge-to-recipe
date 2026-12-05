package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class SamplerParams(
    val topK: Int = 40,
    val topP: Float = 0.95f,
    val temperature: Float = 0.4f,
    /** When set, the runtime is asked to constrain the answer to this JSON schema. */
    val jsonSchema: String? = null
)

/** An earlier message of a conversation. */
data class ChatTurn(val fromUser: Boolean, val text: String)

sealed interface EngineState {
    data object Unloaded : EngineState
    data class Loading(val modelId: String) : EngineState
    data class Ready(val modelId: String, val backend: BackendKind, val loadTimeMs: Long) : EngineState
    data class Failed(val modelId: String, val error: Throwable) : EngineState
}

sealed interface LlmEvent {
    data class Chunk(val text: String) : LlmEvent

    /** Always the last event of a successful call. */
    data class Completed(val stats: GenerationStats) : LlmEvent
}

interface LlmEngine : AutoCloseable {
    val state: StateFlow<EngineState>
    suspend fun load(spec: ModelSpec, file: File, backend: BackendKind)

    /** New conversation per call, seeded with [history]; cancellable. Concurrent calls are serialised. */
    fun generate(
        systemPrompt: String,
        userPrompt: String,
        params: SamplerParams = SamplerParams(),
        history: List<ChatTurn> = emptyList()
    ): Flow<LlmEvent>
    suspend fun unload()
}

/** The active model is missing or not installed. */
class ModelNotReadyException(val modelId: String) : Exception("Model not ready: $modelId")

/** Not enough free RAM to load the model. */
class InsufficientMemoryException(val modelId: String) : Exception("Not enough memory for: $modelId")

interface EngineManager {
    val state: StateFlow<EngineState>

    /**
     * Loads the active model (AppSettings.activeModelId) if needed and returns its engine.
     * Throws [ModelNotReadyException], [InsufficientMemoryException] or the runtime's error.
     */
    suspend fun ensureLoaded(): LlmEngine

    /** Unloads the current engine and persists [modelId] as the active model. Loading stays lazy. */
    suspend fun switchTo(modelId: String)
    suspend fun unload()
}

data class DeviceProfile(
    val socManufacturer: String,
    val socModel: String,
    val npuVariant: String?,
    val totalRamBytes: Long
)

interface DeviceCapabilities {
    fun profile(): DeviceProfile
    fun freeStorageBytes(): Long
}

sealed interface NpuProbeResult {
    data object NotApplicable : NpuProbeResult
    data object Passed : NpuProbeResult
    data class Failed(val message: String) : NpuProbeResult
}

interface NpuProbe {
    val running: StateFlow<Boolean>

    /** Null when there is no result for the current model file, app version and OS build. */
    fun lastResult(modelId: String): Flow<NpuProbeResult?>
    suspend fun run(modelId: String): NpuProbeResult
}
