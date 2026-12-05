package com.mguarinos.fridgetorecipe.ui.race

import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunRecord
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.llm.FakeLlmEngine
import com.mguarinos.fridgetorecipe.llm.LlmEngine
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.ui.common.FakeModels
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RaceViewModelTest {
    private class Stats : RunStatsRepository {
        var added = 0
        override fun observeAll() = MutableStateFlow(emptyList<RunRecord>())
        override suspend fun add(stats: GenerationStats, source: RunSource) {
            added++
        }
        override suspend fun clear() = Unit
    }

    private val stats = Stats()
    private val loaded = mutableListOf<String>()

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(installed: Boolean = true, load: (String) -> LlmEngine): RaceViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return RaceViewModel(
            models = FakeModels(installed),
            loadModel = { id ->
                loaded += id
                load(id)
            },
            runStats = stats,
            clockMs = { testScheduler.currentTime }
        )
    }

    @Test
    fun theNpuRunsFirstThenTheCpu() = runTest {
        val vm = viewModel { FakeLlmEngine() }

        vm.race("sauce")
        advanceUntilIdle()

        assertEquals(listOf(ModelCatalog.GEMMA4_E2B_NPU_G5, ModelCatalog.GEMMA4_E2B_CPU), loaded)
        assertTrue(vm.state.value.lanes.all { it.stats != null && it.moments.isNotEmpty() })
        assertFalse(vm.state.value.busy)
        assertEquals(2, stats.added)
    }

    @Test
    fun oneFailingLaneLeavesTheOtherRunning() = runTest {
        val vm = viewModel { id ->
            if (id == ModelCatalog.GEMMA4_E2B_NPU_G5) throw IOException("no NPU")
            FakeLlmEngine()
        }

        vm.race("sauce")
        advanceUntilIdle()

        val (npu, cpu) = vm.state.value.lanes
        assertTrue(npu.failed)
        assertFalse(cpu.failed)
        assertTrue(cpu.stats != null)
    }

    @Test
    fun nothingRunsUntilBothModelsAreInstalled() = runTest {
        val vm = viewModel(installed = false) { FakeLlmEngine() }

        vm.race("sauce")
        advanceUntilIdle()

        assertTrue(loaded.isEmpty())
    }
}
