package com.mguarinos.fridgetorecipe.ui.results

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.data.SavedRecipeRepository
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.FailureReason
import com.mguarinos.fridgetorecipe.domain.model.GenerationResult
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.RejectedIdea
import com.mguarinos.fridgetorecipe.domain.model.RejectionReason
import com.mguarinos.fridgetorecipe.domain.model.ValidatedRecipe
import com.mguarinos.fridgetorecipe.domain.usecase.GenerationEvent
import com.mguarinos.fridgetorecipe.domain.usecase.RecipeGenerator
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SaveState { NOT_SAVED, SAVING, SAVED }

data class RecipeCardState(val validated: ValidatedRecipe, val saveState: SaveState = SaveState.NOT_SAVED)

sealed interface ResultsPhase {
    /** [call] is the model call in progress, from 1. Later calls are retries or further recipes. */
    data class Generating(
        val loadingModel: Boolean = false,
        val call: Int = 1,
        val chunks: Int = 0,
        val elapsedSeconds: Long = 0,
        /** The raw answer of the call in progress. */
        val output: String = ""
    ) : ResultsPhase

    data class Success(val cards: List<RecipeCardState>, val rejectedCount: Int) : ResultsPhase

    data class Failure(
        val reason: FailureReason,
        val rejected: List<RejectedIdea> = emptyList(),
        /** Ideas that only missed the time limit; the user may still want them. */
        val nearMisses: List<RecipeCardState> = emptyList(),
        /** A time limit that would admit the quickest idea that took too long. */
        val suggestedMinutes: Int? = null,
        val canAllowExtras: Boolean = false,
        /** What the model wrote in its last call. */
        val rawOutput: String = ""
    ) : ResultsPhase
}

data class ResultsUiState(
    val phase: ResultsPhase = ResultsPhase.Generating(),
    /** One entry per completed model call of the current run. */
    val stats: List<GenerationStats> = emptyList(),
    val saveFailed: Boolean = false,
    /** The model chosen when the run started. */
    val modelId: String = ""
)

/** Generation starts immediately and stops with the ViewModel, i.e. when the screen is left. */
class ResultsViewModel(
    private var request: RecipeRequest,
    private val generator: RecipeGenerator,
    private val savedRecipes: SavedRecipeRepository,
    private val settings: SettingsRepository,
    private val clockMs: () -> Long = SystemClock::elapsedRealtime
) : ViewModel() {
    private val mutableState = MutableStateFlow(ResultsUiState())
    val state: StateFlow<ResultsUiState> = mutableState.asStateFlow()

    private var job: Job? = null
    private var run = 0
    private var activeModelId = ""
    private var lastOutput = ""

    init {
        generate()
    }

    /** Starts over, for both "Retry" and "New ideas". */
    fun generate() {
        job?.cancel()
        run++
        lastOutput = ""
        mutableState.value = ResultsUiState()
        job = viewModelScope.launch {
            val ticker = launch { tick() }
            try {
                activeModelId = settings.settings.first().activeModelId
                mutableState.update { it.copy(modelId = activeModelId) }
                var finished = false
                generator.generate(request).collect { event ->
                    if (event is GenerationEvent.Finished) finished = true
                    onEvent(event)
                }
                if (!finished) fail(FailureReason.ENGINE_ERROR)
            } catch (e: CancellationException) {
                throw e
            } catch (_: OutOfMemoryError) {
                fail(FailureReason.OUT_OF_MEMORY)
            } catch (_: Exception) {
                fail(FailureReason.ENGINE_ERROR)
            } finally {
                ticker.cancel()
            }
        }
    }

    val maxMinutes: Int get() = request.maxMinutes

    /** Loosens this search only; the stored settings stay as they are. */
    fun allowMinutes(minutes: Int) {
        request = request.copy(maxMinutes = minutes)
        generate()
    }

    fun allowExtras() {
        request = request.copy(allowExtras = true)
        generate()
    }

    fun cancel() {
        if (state.value.phase !is ResultsPhase.Generating) return
        job?.cancel()
        fail(FailureReason.CANCELLED)
    }

    fun save(index: Int) {
        val card = card(index) ?: return
        if (card.saveState != SaveState.NOT_SAVED) return
        val savedRun = run
        val modelId = state.value.stats.lastOrNull()?.modelId ?: activeModelId
        setSaveState(index, SaveState.SAVING)
        viewModelScope.launch {
            try {
                savedRecipes.save(card.validated.recipe, request, modelId)
                if (run == savedRun) setSaveState(index, SaveState.SAVED)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (run == savedRun) setSaveState(index, SaveState.NOT_SAVED)
                mutableState.update { it.copy(saveFailed = true) }
            }
        }
    }

    fun saveFailureShown() = mutableState.update { it.copy(saveFailed = false) }

    private suspend fun tick() {
        val start = clockMs()
        while (viewModelScope.isActive) {
            delay(TICK_MS)
            val seconds = (clockMs() - start) / 1000
            updateProgress { it.copy(elapsedSeconds = seconds) }
        }
    }

    private fun onEvent(event: GenerationEvent) {
        when (event) {
            GenerationEvent.LoadingModel -> updateProgress { it.copy(loadingModel = true) }

            is GenerationEvent.AttemptStarted ->
                updateProgress { it.copy(loadingModel = false, call = event.attempt, chunks = 0, output = "") }

            is GenerationEvent.Progress ->
                updateProgress {
                    val output = (it.output + event.text).takeLast(MAX_OUTPUT)
                    it.copy(loadingModel = false, call = event.attempt, chunks = event.chunks, output = output)
                }

            is GenerationEvent.AttemptFinished -> {
                lastOutput = event.rawOutput.takeLast(MAX_OUTPUT)
                event.stats?.let { stats -> mutableState.update { it.copy(stats = it.stats + stats) } }
            }

            is GenerationEvent.Finished -> onResult(event.result)
        }
    }

    private fun onResult(result: GenerationResult) {
        val phase = when (result) {
            is GenerationResult.Success ->
                ResultsPhase.Success(result.recipes.map { RecipeCardState(it) }, result.rejectedCount)

            is GenerationResult.Failure -> failurePhase(result)
        }
        mutableState.update { it.copy(phase = phase, stats = result.stats.ifEmpty { it.stats }) }
    }

    private fun failurePhase(result: GenerationResult.Failure): ResultsPhase.Failure {
        val quickest = result.rejected
            .filter { it.reason == RejectionReason.TOO_LONG }
            .mapNotNull { it.recipe?.minutes }
            .minOrNull()
        return ResultsPhase.Failure(
            reason = result.reason,
            rejected = result.rejected,
            nearMisses = result.rejected.mapNotNull { it.recipe }
                .take(MAX_NEAR_MISSES)
                .map { RecipeCardState(ValidatedRecipe(it, emptyList())) },
            suggestedMinutes = quickest?.let { roundUp(it) }?.takeIf { it <= LONGEST_SUGGESTION },
            canAllowExtras = result.reason == FailureReason.ALL_REJECTED && !request.allowExtras,
            rawOutput = lastOutput
        )
    }

    private fun roundUp(minutes: Int) = (minutes + STEP - 1) / STEP * STEP

    private fun fail(reason: FailureReason) = mutableState.update { it.copy(phase = ResultsPhase.Failure(reason)) }

    private fun updateProgress(change: (ResultsPhase.Generating) -> ResultsPhase.Generating) = mutableState.update {
        val phase = it.phase
        if (phase is ResultsPhase.Generating) it.copy(phase = change(phase)) else it
    }

    private fun card(index: Int) = when (val phase = state.value.phase) {
        is ResultsPhase.Success -> phase.cards.getOrNull(index)
        is ResultsPhase.Failure -> phase.nearMisses.getOrNull(index)
        is ResultsPhase.Generating -> null
    }

    private fun setSaveState(index: Int, saveState: SaveState) = mutableState.update {
        fun List<RecipeCardState>.updated() =
            mapIndexed { i, card -> if (i == index) card.copy(saveState = saveState) else card }
        when (val phase = it.phase) {
            is ResultsPhase.Success -> it.copy(phase = phase.copy(cards = phase.cards.updated()))
            is ResultsPhase.Failure -> it.copy(phase = phase.copy(nearMisses = phase.nearMisses.updated()))
            is ResultsPhase.Generating -> it
        }
    }

    companion object {
        private const val TICK_MS = 500L
        private const val STEP = 5
        private const val MAX_OUTPUT = 6_000
        private const val MAX_NEAR_MISSES = 3
        private const val LONGEST_SUGGESTION = 180

        fun factory(container: AppContainer, request: RecipeRequest): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ResultsViewModel(request, container.recipeGenerator, container.savedRecipes, container.settings)
            }
        }
    }
}
