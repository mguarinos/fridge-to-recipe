package com.mguarinos.fridgetorecipe.ui.diagnostics

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.llm.DeviceProfile
import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.llm.InsufficientMemoryException
import com.mguarinos.fridgetorecipe.llm.LlmEngine
import com.mguarinos.fridgetorecipe.llm.LlmEvent
import com.mguarinos.fridgetorecipe.llm.ModelNotReadyException
import com.mguarinos.fridgetorecipe.llm.NpuProbe
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.ModelStatus
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DiagnosticsPhase { IDLE, LOADING, GENERATING }

sealed interface DiagnosticsError {
    data class Known(@StringRes val messageRes: Int) : DiagnosticsError
    data class Runtime(val message: String) : DiagnosticsError
}

/** One model's answer to the compared prompt. */
data class ComparisonRow(
    val spec: ModelSpec,
    val output: String = "",
    val stats: GenerationStats? = null,
    val error: DiagnosticsError? = null,
    val done: Boolean = false
)

data class NpuStatusRow(val spec: ModelSpec, val result: NpuProbeResult?)

data class DiagnosticsUiState(
    val device: DeviceProfile,
    val installed: List<ModelSpec> = emptyList(),
    val selectedId: String? = null,
    val prompt: String = "",
    val output: String = "",
    val phase: DiagnosticsPhase = DiagnosticsPhase.IDLE,
    val chunks: Int = 0,
    val stats: GenerationStats? = null,
    val error: DiagnosticsError? = null,
    val engine: EngineState = EngineState.Unloaded,
    val npu: List<NpuStatusRow> = emptyList(),
    val selfTestRunning: Boolean = false,
    val comparison: List<ComparisonRow> = emptyList()
) {
    val canCompare: Boolean
        get() = phase == DiagnosticsPhase.IDLE && !selfTestRunning && installed.size > 1

    val canRun: Boolean
        get() = phase == DiagnosticsPhase.IDLE && !selfTestRunning && installed.any { it.id == selectedId }
}

class DiagnosticsViewModel internal constructor(
    models: ModelRepository,
    engineState: StateFlow<EngineState>,
    private val loadModel: suspend (String) -> LlmEngine,
    private val probe: NpuProbe,
    device: DeviceProfile,
    private val runStats: RunStatsRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow(DiagnosticsUiState(device))
    val state: StateFlow<DiagnosticsUiState> = mutableState.asStateFlow()
    private var generation: Job? = null

    init {
        viewModelScope.launch {
            combine(ModelCatalog.all.map { models.status(it.id) }) { statuses ->
                ModelCatalog.all.filterIndexed { index, _ -> statuses[index] is ModelStatus.Installed }
            }.distinctUntilChanged().collectLatest { installed ->
                mutableState.update { current ->
                    current.copy(
                        installed = installed,
                        selectedId = current.selectedId?.takeIf { id -> installed.any { it.id == id } }
                            ?: installed.firstOrNull()?.id
                    )
                }
                observeNpu(installed.filter { it.backend == BackendKind.NPU })
            }
        }
        viewModelScope.launch { engineState.collect { value -> mutableState.update { it.copy(engine = value) } } }
        viewModelScope.launch {
            probe.running.collect { running -> mutableState.update { it.copy(selfTestRunning = running) } }
        }
    }

    private suspend fun observeNpu(specs: List<ModelSpec>) {
        if (specs.isEmpty()) {
            mutableState.update { it.copy(npu = emptyList()) }
            return
        }
        combine(specs.map { probe.lastResult(it.id) }) { results ->
            specs.mapIndexed { index, spec -> NpuStatusRow(spec, results[index]) }
        }.collect { rows -> mutableState.update { it.copy(npu = rows) } }
    }

    fun select(modelId: String) = mutableState.update { it.copy(selectedId = modelId) }

    fun setPrompt(prompt: String) = mutableState.update { it.copy(prompt = prompt) }

    /** Runs the typed prompt, or [fallbackPrompt] when the box is empty. */
    fun run(fallbackPrompt: String) {
        val current = mutableState.value
        val modelId = current.selectedId ?: return
        if (!current.canRun) return
        val prompt = current.prompt.ifBlank { fallbackPrompt }
        mutableState.update {
            it.copy(phase = DiagnosticsPhase.LOADING, output = "", chunks = 0, stats = null, error = null)
        }
        generation = viewModelScope.launch {
            try {
                val engine = loadModel(modelId)
                mutableState.update { it.copy(phase = DiagnosticsPhase.GENERATING) }
                engine.generate(systemPrompt = "", userPrompt = prompt).collect { event ->
                    when (event) {
                        is LlmEvent.Chunk -> mutableState.update {
                            it.copy(output = it.output + event.text, chunks = it.chunks + 1)
                        }

                        is LlmEvent.Completed -> {
                            mutableState.update { it.copy(stats = event.stats) }
                            runStats.add(event.stats, RunSource.DIAGNOSTICS)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                mutableState.update { it.copy(error = errorOf(error)) }
            } finally {
                mutableState.update { it.copy(phase = DiagnosticsPhase.IDLE) }
            }
        }
    }

    /** Sends the same prompt to every installed model, one after the other. */
    fun compare(fallbackPrompt: String) {
        val current = mutableState.value
        if (!current.canCompare) return
        val prompt = current.prompt.ifBlank { fallbackPrompt }
        mutableState.update {
            it.copy(
                phase = DiagnosticsPhase.LOADING,
                comparison = current.installed.map { spec -> ComparisonRow(spec) },
                error = null
            )
        }
        generation = viewModelScope.launch {
            try {
                current.installed.forEachIndexed { index, spec -> compareOne(index, spec, prompt) }
            } finally {
                mutableState.update { it.copy(phase = DiagnosticsPhase.IDLE) }
            }
        }
    }

    private suspend fun compareOne(index: Int, spec: ModelSpec, prompt: String) {
        fun row(change: (ComparisonRow) -> ComparisonRow) = mutableState.update {
            it.copy(comparison = it.comparison.mapIndexed { i, old -> if (i == index) change(old) else old })
        }
        try {
            mutableState.update { it.copy(phase = DiagnosticsPhase.LOADING) }
            val engine = loadModel(spec.id)
            mutableState.update { it.copy(phase = DiagnosticsPhase.GENERATING) }
            engine.generate(systemPrompt = "", userPrompt = prompt).collect { event ->
                when (event) {
                    is LlmEvent.Chunk -> row { it.copy(output = it.output + event.text) }
                    is LlmEvent.Completed -> {
                        row { it.copy(stats = event.stats) }
                        runStats.add(event.stats, RunSource.DIAGNOSTICS)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            row { it.copy(error = errorOf(error)) }
        }
        row { it.copy(done = true) }
    }

    fun cancel() {
        generation?.cancel()
    }

    fun runSelfTest(modelId: String) {
        val current = mutableState.value
        if (current.phase != DiagnosticsPhase.IDLE || current.selfTestRunning) return
        mutableState.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                // A stored result shows up through lastResult; other failures are only returned.
                val result = probe.run(modelId)
                if (result is NpuProbeResult.Failed) {
                    mutableState.update { it.copy(error = DiagnosticsError.Runtime(result.message)) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                mutableState.update { it.copy(error = errorOf(error)) }
            }
        }
    }

    private fun errorOf(error: Throwable): DiagnosticsError = when (error) {
        is ModelNotReadyException -> DiagnosticsError.Known(R.string.diag_error_not_installed)
        is InsufficientMemoryException -> DiagnosticsError.Known(R.string.diag_error_memory)
        else -> DiagnosticsError.Runtime(error.message ?: error.javaClass.simpleName)
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                DiagnosticsViewModel(
                    models = container.models,
                    engineState = container.engineManager.state,
                    // Diagnostics tries any installed model without changing the user's choice.
                    loadModel = container.modelSessions::loadModel,
                    probe = container.npuProbe,
                    device = container.device.profile(),
                    runStats = container.runStats
                )
            }
        }
    }
}
