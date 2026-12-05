@file:OptIn(ExperimentalCoroutinesApi::class)

package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunRecord
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA3_1B_CPU as GEMMA3
import com.mguarinos.fridgetorecipe.ui.diagnostics.CSV_FIELDS
import com.mguarinos.fridgetorecipe.ui.diagnostics.DiagnosticsError
import com.mguarinos.fridgetorecipe.ui.diagnostics.DiagnosticsPhase
import com.mguarinos.fridgetorecipe.ui.diagnostics.DiagnosticsViewModel
import com.mguarinos.fridgetorecipe.ui.diagnostics.diagnosticsReport
import com.mguarinos.fridgetorecipe.ui.diagnostics.runsToCsv
import com.mguarinos.fridgetorecipe.ui.diagnostics.summarise
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DiagnosticsTest {
    private val runStats = FakeRunStats()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(load: suspend (String) -> LlmEngine) = DiagnosticsViewModel(
        models = FakeModels(GEMMA3),
        engineState = MutableStateFlow(EngineState.Unloaded),
        loadModel = load,
        probe = object : NpuProbe {
            override val running = MutableStateFlow(false)
            override fun lastResult(modelId: String) = flowOf<NpuProbeResult?>(null)
            override suspend fun run(modelId: String) = NpuProbeResult.NotApplicable
        },
        device = FakeDevice().profile(),
        runStats = runStats
    )

    @Test
    fun streamsOutputAndRecordsADiagnosticsRun() {
        val engine = FakeLlmEngine()
        val vm = viewModel { engine }
        assertEquals(GEMMA3, vm.state.value.selectedId)

        vm.run("fallback")

        val state = vm.state.value
        assertEquals(FakeLlmEngine.CANNED_JSON, state.output)
        assertEquals(DiagnosticsPhase.IDLE, state.phase)
        assertEquals("fallback", engine.prompts.single().second)
        assertEquals(RunSource.DIAGNOSTICS, runStats.rows.value.single().source)
        val report = diagnosticsReport(state, null)
        assertTrue("decode_tokens: unavailable" in report)
        assertTrue(FakeLlmEngine.CANNED_JSON in report)
    }

    @Test
    fun explainsWhyAModelCouldNotRun() {
        val vm = viewModel { throw InsufficientMemoryException(it) }
        vm.run("p")
        assertTrue(vm.state.value.error is DiagnosticsError.Known)
        assertEquals(DiagnosticsPhase.IDLE, vm.state.value.phase)
        assertTrue(runStats.rows.value.isEmpty())

        val failing = viewModel { throw IllegalStateException("native failure") }
        failing.run("p")
        assertEquals(DiagnosticsError.Runtime("native failure"), failing.state.value.error)
    }

    private fun record(id: Long, stats: GenerationStats) = RunRecord(id, Instant.EPOCH, RunSource.RECIPES, stats)

    @Test
    fun csvLeavesUnavailableValuesEmpty() {
        val lines = runsToCsv(listOf(record(1, GenerationStats("a,\"b\"", BackendKind.CPU)))).trim().lines()
        assertEquals(2, lines.size)
        assertEquals(CSV_FIELDS.size + 3, lines[0].split(",").size)
        assertTrue(lines[1].startsWith("1,1970-01-01T00:00:00Z,RECIPES,\"a,\"\"b\"\"\",CPU,,false,,,"))
    }

    @Test
    fun averagesUseOnlyReportedValues() {
        val cold = GenerationStats(GEMMA3, BackendKind.CPU, engineLoadMs = 800, coldStart = true, totalTimeMs = 1000)
        val warm = cold.copy(coldStart = false, totalTimeMs = 3000, decodeTokensPerSecond = 10.0)
        val npu = cold.copy(backend = BackendKind.NPU)

        val summaries = summarise(listOf(record(1, cold), record(2, warm), record(3, npu)))

        assertEquals(2, summaries.size)
        val cpu = summaries.first { it.backend == BackendKind.CPU }
        assertEquals(2, cpu.runs)
        assertEquals(800.0, cpu.engineLoadMs!!, 0.0)
        assertEquals(2000.0, cpu.totalTimeMs!!, 0.0)
        assertEquals(10.0, cpu.decodeTokensPerSecond!!, 0.0)
        assertNull(cpu.prefillTokensPerSecond)
        assertNull(cpu.peakMemoryBytes)
    }
}
