package com.mguarinos.fridgetorecipe.ui.race

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.llm.LlmEngine
import com.mguarinos.fridgetorecipe.llm.LlmEvent
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A chunk of the answer and when it arrived, counted from the request. */
data class Moment(val atMs: Long, val text: String)

data class Lane(
    val modelId: String,
    val moments: List<Moment> = emptyList(),
    val stats: GenerationStats? = null,
    val running: Boolean = false,
    val failed: Boolean = false
)

data class RaceUiState(
    val lanes: List<Lane>,
    val ready: Boolean,
    val busy: Boolean = false,
    /** Position of the side by side replay; null when not replaying. */
    val replayMs: Long? = null
)

/**
 * The same prompt on the NPU and then on the CPU. A phone holds one model at a time, so the lanes
 * run one after the other and can then be replayed together from their recorded timings.
 */
class RaceViewModel(
    models: ModelRepository,
    private val loadModel: suspend (String) -> LlmEngine,
    private val runStats: RunStatsRepository,
    private val clockMs: () -> Long = SystemClock::elapsedRealtime
) : ViewModel() {
    private val contenders = listOf(ModelCatalog.GEMMA4_E2B_NPU_G5, ModelCatalog.GEMMA4_E2B_CPU)
    private val mutableState = MutableStateFlow(
        RaceUiState(contenders.map { Lane(it) }, ready = contenders.all { models.installedFile(it) != null })
    )
    val state: StateFlow<RaceUiState> = mutableState.asStateFlow()
    private var job: Job? = null

    fun race(prompt: String) {
        if (!state.value.ready || state.value.busy) return
        job?.cancel()
        mutableState.update { it.copy(lanes = contenders.map { id -> Lane(id) }, busy = true, replayMs = null) }
        job = viewModelScope.launch {
            try {
                contenders.indices.forEach { run(it, prompt) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun run(index: Int, prompt: String) {
        fun lane(change: (Lane) -> Lane) = mutableState.update {
            it.copy(lanes = it.lanes.mapIndexed { i, old -> if (i == index) change(old) else old })
        }
        lane { it.copy(running = true) }
        try {
            val engine = loadModel(contenders[index])
            val start = clockMs()
            engine.generate("", prompt).collect { event ->
                when (event) {
                    is LlmEvent.Chunk -> lane { it.copy(moments = it.moments + Moment(clockMs() - start, event.text)) }
                    is LlmEvent.Completed -> {
                        lane { it.copy(stats = event.stats) }
                        runStats.add(event.stats, RunSource.DIAGNOSTICS)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Run of ${contenders[index]} failed", error)
            lane { it.copy(failed = true) }
        } catch (error: OutOfMemoryError) {
            Log.w(TAG, "Run of ${contenders[index]} ran out of memory", error)
            lane { it.copy(failed = true) }
        } finally {
            lane { it.copy(running = false) }
        }
    }

    fun replay() {
        if (state.value.busy) return
        val end = state.value.lanes.maxOf { it.moments.lastOrNull()?.atMs ?: 0 }
        job?.cancel()
        job = viewModelScope.launch {
            var position = 0L
            while (position < end) {
                mutableState.update { it.copy(replayMs = position) }
                delay(FRAME_MS)
                position += FRAME_MS
            }
            mutableState.update { it.copy(replayMs = null) }
        }
    }

    companion object {
        private const val TAG = "Race"
        private const val FRAME_MS = 100L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                RaceViewModel(
                    models = container.models,
                    loadModel = container.modelSessions::loadModel,
                    runStats = container.runStats
                )
            }
        }
    }
}
