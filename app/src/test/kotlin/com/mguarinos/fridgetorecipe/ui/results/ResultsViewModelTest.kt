package com.mguarinos.fridgetorecipe.ui.results

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.domain.model.FailureReason
import com.mguarinos.fridgetorecipe.domain.model.GenerationResult
import com.mguarinos.fridgetorecipe.domain.usecase.GenerationEvent
import com.mguarinos.fridgetorecipe.ui.common.InMemorySavedRecipes
import com.mguarinos.fridgetorecipe.ui.common.InMemorySettings
import com.mguarinos.fridgetorecipe.ui.common.ScriptedRecipeGenerator
import com.mguarinos.fridgetorecipe.ui.common.sampleRequest
import com.mguarinos.fridgetorecipe.ui.common.sampleStats
import com.mguarinos.fridgetorecipe.ui.common.success
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ResultsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val generator = ScriptedRecipeGenerator()
    private val saved = InMemorySavedRecipes()
    private val settings = InMemorySettings()
    private val store = ViewModelStore()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.(ResultsViewModel) -> Unit) = runTest(dispatcher) {
        val factory = viewModelFactory {
            initializer {
                ResultsViewModel(sampleRequest, generator, saved, settings) { testScheduler.currentTime }
            }
        }
        val vm = ViewModelProvider.create(store, factory)[ResultsViewModel::class]
        runCurrent()
        try {
            body(vm)
        } finally {
            store.clear()
        }
    }

    private fun TestScope.send(vararg events: GenerationEvent) {
        generator.send(*events)
        runCurrent()
    }

    private fun ResultsViewModel.generating() = state.value.phase as ResultsPhase.Generating

    private fun ResultsViewModel.success() = state.value.phase as ResultsPhase.Success

    @Test
    fun reportsProgressAndElapsedTime() = test { vm ->
        assertEquals(listOf(sampleRequest), generator.requests)
        send(GenerationEvent.LoadingModel)
        assertTrue(vm.generating().loadingModel)

        send(GenerationEvent.AttemptStarted(1), GenerationEvent.Progress(1, 12))
        advanceTimeBy(3_100)
        assertEquals(ResultsPhase.Generating(call = 1, chunks = 12, elapsedSeconds = 3), vm.generating())

        send(
            GenerationEvent.AttemptFinished(1, "nonsense", parsed = false, stats = sampleStats()),
            GenerationEvent.AttemptStarted(2)
        )
        assertEquals(2, vm.generating().call)
        assertEquals(0, vm.generating().chunks)
        assertEquals(listOf(sampleStats()), vm.state.value.stats)

        send(success(attempts = 2, rejected = 2, stats = listOf(sampleStats(), sampleStats(9))))
        assertEquals(2, vm.success().rejectedCount)
        assertEquals(2, vm.state.value.stats.size)
    }

    @Test
    fun cancelStopsTheGeneratorAndRetryStartsAgain() = test { vm ->
        send(GenerationEvent.AttemptFinished(1, "", parsed = false, stats = sampleStats()))
        vm.cancel()
        runCurrent()
        assertEquals(ResultsPhase.Failure(FailureReason.CANCELLED), vm.state.value.phase)
        assertEquals(1, generator.cancellations)
        assertEquals(1, vm.state.value.stats.size)

        vm.generate()
        runCurrent()
        assertEquals(2, generator.requests.size)
        assertEquals(0, vm.state.value.stats.size)
        send(success())
        assertEquals(1, vm.success().cards.size)
    }

    @Test
    fun leavingTheScreenCancelsGeneration() = test {
        store.clear()
        runCurrent()
        assertEquals(1, generator.cancellations)
    }

    @Test
    fun failureResultKeepsItsReason() = test { vm ->
        send(GenerationEvent.Finished(GenerationResult.Failure(FailureReason.ALL_REJECTED, 2, listOf(sampleStats()))))
        assertEquals(FailureReason.ALL_REJECTED, (vm.state.value.phase as ResultsPhase.Failure).reason)
        assertEquals(listOf(sampleStats()), vm.state.value.stats)
    }

    @Test
    fun generatorExceptionBecomesAnEngineError() = test { vm ->
        generator.end(IllegalStateException("boom"))
        runCurrent()
        assertEquals(ResultsPhase.Failure(FailureReason.ENGINE_ERROR), vm.state.value.phase)
    }

    @Test
    fun flowWithoutAResultBecomesAnEngineError() = test { vm ->
        generator.end()
        runCurrent()
        assertEquals(ResultsPhase.Failure(FailureReason.ENGINE_ERROR), vm.state.value.phase)
    }

    @Test
    fun savesOnceWithTheRequestAndModel() = test { vm ->
        send(success(stats = listOf(sampleStats())))
        vm.save(0)
        vm.save(0)
        runCurrent()
        assertEquals(SaveState.SAVED, vm.success().cards[0].saveState)
        val row = saved.rows.value.single()
        assertEquals(sampleStats().modelId, row.modelId)
        assertEquals(sampleRequest.ingredients, row.inputIngredients)
    }

    @Test
    fun savingWithoutStatisticsUsesTheActiveModel() = test { vm ->
        send(success())
        vm.save(0)
        runCurrent()
        assertEquals(settings.settings.value.activeModelId, saved.rows.value.single().modelId)
    }

    @Test
    fun failedSaveCanBeRetried() = test { vm ->
        send(success())
        saved.failing = true
        vm.save(0)
        runCurrent()
        assertEquals(SaveState.NOT_SAVED, vm.success().cards[0].saveState)
        assertTrue(vm.state.value.saveFailed)
        vm.saveFailureShown()
        saved.failing = false
        vm.save(0)
        runCurrent()
        assertEquals(SaveState.SAVED, vm.success().cards[0].saveState)
    }
}
