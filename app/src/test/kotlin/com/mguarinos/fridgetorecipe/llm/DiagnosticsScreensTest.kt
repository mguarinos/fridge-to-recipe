package com.mguarinos.fridgetorecipe.llm

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.App
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA3_1B_CPU as GEMMA3
import com.mguarinos.fridgetorecipe.ui.diagnostics.DiagnosticsScreen
import com.mguarinos.fridgetorecipe.ui.diagnostics.DiagnosticsViewModel
import com.mguarinos.fridgetorecipe.ui.diagnostics.StatsScreen
import com.mguarinos.fridgetorecipe.ui.diagnostics.StatsViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiagnosticsScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext<App>()
    private val runStats = FakeRunStats()

    private fun text(id: Int) = context.getString(id)

    private fun diagnostics(models: FakeModels) = DiagnosticsViewModel(
        models = models,
        engineState = MutableStateFlow(EngineState.Unloaded),
        loadModel = { FakeLlmEngine() },
        probe = object : NpuProbe {
            override val running = MutableStateFlow(false)
            override fun lastResult(modelId: String) = flowOf<NpuProbeResult?>(null)
            override suspend fun run(modelId: String) = NpuProbeResult.NotApplicable
        },
        device = FakeDevice().profile(),
        runStats = runStats
    )

    @Test
    fun cannotRunWithoutAnInstalledModel() {
        val vm = diagnostics(FakeModels())
        compose.setContent { DiagnosticsScreen(vm, onOpenStats = {}, onBack = {}) }
        compose.onNodeWithText(text(R.string.diag_no_models)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.diag_run)).assertIsNotEnabled()
    }

    @Test
    fun runsThePromptAndShowsTheRawOutput() {
        val vm = diagnostics(FakeModels(GEMMA3))
        compose.setContent { DiagnosticsScreen(vm, onOpenStats = {}, onBack = {}) }
        compose.onNodeWithText(text(R.string.diag_run)).assertIsEnabled().performClick()
        compose.onNodeWithText(FakeLlmEngine.CANNED_JSON).performScrollTo().assertIsDisplayed()
        assertTrue(runStats.rows.value.isNotEmpty())
    }

    @Test
    fun statisticsCanBeCopiedAndCleared() {
        runBlocking { runStats.add(GenerationStats(GEMMA3, BackendKind.CPU), RunSource.DIAGNOSTICS) }
        val vm = StatsViewModel(runStats)
        compose.setContent { StatsScreen(vm, onBack = {}) }

        compose.onNodeWithText(text(R.string.diag_stats_copy)).performClick()
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        assertTrue(clip!!.getItemAt(0).text.startsWith("id,created_at,source,model_id"))

        compose.onNodeWithText(text(R.string.diag_stats_clear)).performClick()
        compose.onNodeWithText(text(R.string.diag_stats_clear_confirm)).performClick()
        compose.onNodeWithText(text(R.string.diag_stats_empty)).assertIsDisplayed()
    }
}
