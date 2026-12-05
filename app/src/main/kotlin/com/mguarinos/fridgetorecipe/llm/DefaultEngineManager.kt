package com.mguarinos.fridgetorecipe.llm

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.util.Log
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Extra access to the single engine, for diagnostics and the NPU self-test. */
internal interface ModelSessions {
    /** Loads exactly [modelId], without fallback and without changing the active model. */
    suspend fun loadModel(modelId: String): LlmEngine

    /** Runs [block] with no model loaded and keeps others from loading one meanwhile. */
    suspend fun <T> exclusively(block: suspend () -> T): T
}

/** The NPU model can't run on this phone and no installed CPU model could take over. */
class NpuUnavailableException(message: String) : Exception(message)

private const val MEMORY_MARGIN_BYTES = 384L * 1024 * 1024

/**
 * Free RAM needed before loading a model. A heuristic (half the file plus working memory) to be
 * tuned against the peak memory measured on the device; ModelSpec.minTotalRamBytes is a gate on
 * total RAM and is far above what can be expected to be free.
 */
internal fun requiredAvailableBytes(spec: ModelSpec): Long = spec.sizeBytes / 2 + MEMORY_MARGIN_BYTES

/**
 * Owns the one engine of the app. An NPU model is only loaded after a passed self-test for the
 * current key; when it can't run, an installed CPU model serves the request instead (the active
 * model setting is left alone, and [state] and the statistics name the model actually used).
 */
internal class DefaultEngineManager(
    private val engine: LlmEngine,
    private val isEngineBusy: () -> Boolean,
    private val settings: SettingsRepository,
    private val models: ModelRepository,
    private val device: DeviceCapabilities,
    private val availableMemoryBytes: () -> Long,
    val selfTest: NpuSelfTest,
    val scope: CoroutineScope
) : EngineManager,
    ModelSessions,
    ComponentCallbacks2 {
    private val mutex = Mutex()

    /** NPU models that passed the self-test but then failed to load, until retried explicitly. */
    private val npuLoadFailures = ConcurrentHashMap<String, Exception>()

    override val state: StateFlow<EngineState> = engine.state

    override suspend fun ensureLoaded(): LlmEngine = mutex.withLock {
        val spec = specOf(settings.settings.first().activeModelId)
        if (spec.backend == BackendKind.NPU) loadNpuOrFallback(spec) else load(spec)
        engine
    }

    override suspend fun loadModel(modelId: String): LlmEngine = mutex.withLock {
        load(specOf(modelId))
        engine
    }

    override suspend fun <T> exclusively(block: suspend () -> T): T = mutex.withLock {
        engine.unload()
        block()
    }

    override suspend fun switchTo(modelId: String) {
        val spec = specOf(modelId)
        mutex.withLock {
            npuLoadFailures.remove(spec.id)
            val current = engine.state.value
            if (current !is EngineState.Ready || current.modelId != spec.id) engine.unload()
            settings.update { it.copy(activeModelId = spec.id) }
        }
    }

    override suspend fun unload() = mutex.withLock { engine.unload() }

    fun forgetNpuFailure(modelId: String) {
        npuLoadFailures.remove(modelId)
    }

    fun hasMemoryFor(spec: ModelSpec): Boolean = availableMemoryBytes() >= requiredAvailableBytes(spec)

    fun isSupported(spec: ModelSpec): Boolean =
        spec.requiredNpuVariant == null || spec.requiredNpuVariant == device.profile().npuVariant

    private fun specOf(modelId: String): ModelSpec =
        ModelCatalog.all.firstOrNull { it.id == modelId } ?: throw ModelNotReadyException(modelId)

    private fun installed(spec: ModelSpec): File =
        models.installedFile(spec.id)?.takeIf { isSupported(spec) } ?: throw ModelNotReadyException(spec.id)

    /** Must be called with [mutex] held. */
    private suspend fun load(spec: ModelSpec) {
        val file = installed(spec)
        val npu = spec.backend == BackendKind.NPU
        val verdict = if (npu) selfTest.cached(spec) else null
        if (verdict is NpuProbeResult.Failed) throw NpuUnavailableException(verdict.message)
        val current = engine.state.value
        if (current is EngineState.Ready && current.modelId == spec.id) return
        // Release the previous model first, so that its memory counts as available.
        engine.unload()
        if (!hasMemoryFor(spec)) throw InsufficientMemoryException(spec.id)
        if (npu && verdict == null) {
            val fresh = selfTest.execute(spec, file)
            if (fresh is NpuProbeResult.Failed) throw NpuUnavailableException(fresh.message)
        }
        engine.load(spec, file, spec.backend)
    }

    private suspend fun loadNpuOrFallback(spec: ModelSpec) {
        try {
            npuLoadFailures[spec.id]?.let { throw it }
            load(spec)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (memory: InsufficientMemoryException) {
            throw memory
        } catch (notReady: ModelNotReadyException) {
            // A supported model that isn't installed is a setup matter, not an NPU failure.
            if (isSupported(spec)) throw notReady
            loadFallback(notReady)
        } catch (error: Exception) {
            if (error !is NpuUnavailableException) npuLoadFailures[spec.id] = error
            loadFallback(error)
        }
    }

    private suspend fun loadFallback(cause: Exception) {
        val available = ModelCatalog.availableFor(device.profile())
        val fallback = FALLBACK_ORDER
            .mapNotNull { id -> available.firstOrNull { it.id == id } }
            .firstOrNull { models.installedFile(it.id) != null }
            ?: throw cause
        Log.w(TAG, "NPU model unavailable, using ${fallback.id}", cause)
        load(fallback)
    }

    /**
     * Android 14+ no longer delivers the RUNNING_* levels, so a process moved to the background
     * list also releases the model. A running generation is never interrupted; loading is lazy.
     */
    override fun onTrimMemory(level: Int) {
        @Suppress("DEPRECATION")
        val critical = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        if (critical || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) releaseIfIdle()
    }

    @Deprecated("Deprecated in ComponentCallbacks")
    override fun onLowMemory() = releaseIfIdle()

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    private fun releaseIfIdle() {
        if (isEngineBusy() || mutex.isLocked) return
        scope.launch { unload() }
    }

    private companion object {
        const val TAG = "EngineManager"
        val FALLBACK_ORDER = listOf(ModelCatalog.GEMMA4_E2B_CPU, ModelCatalog.GEMMA3_1B_CPU)
    }
}
