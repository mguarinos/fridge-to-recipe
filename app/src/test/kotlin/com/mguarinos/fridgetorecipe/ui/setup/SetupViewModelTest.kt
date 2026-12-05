package com.mguarinos.fridgetorecipe.ui.setup

import android.net.Uri
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.llm.DeviceCapabilities
import com.mguarinos.fridgetorecipe.llm.DeviceProfile
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.llm.LlmEngine
import com.mguarinos.fridgetorecipe.llm.NpuProbe
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.FakeTokenStore
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelRepositoryExtras
import com.mguarinos.fridgetorecipe.model.ModelStatus
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val NPU = ModelCatalog.GEMMA4_E2B_NPU_G5
private val E2B = ModelCatalog.GEMMA4_E2B_CPU
private val GEMMA3 = ModelCatalog.GEMMA3_1B_CPU

private class FakeModels :
    ModelRepository,
    ModelRepositoryExtras {
    val statuses = ModelCatalog.all.associate { it.id to MutableStateFlow<ModelStatus>(ModelStatus.NotInstalled) }
    val calls = mutableListOf<String>()
    override val importError = MutableStateFlow<ModelError?>(null)
    override val importRunning = MutableStateFlow(false)
    override val devImportAvailable = false

    fun install(id: String) {
        statuses.getValue(id).value = ModelStatus.Installed(File(id))
    }

    override fun status(modelId: String) = statuses.getValue(modelId)
    override fun installedFile(modelId: String) = (status(modelId).value as? ModelStatus.Installed)?.file
    override fun startDownload(modelId: String) {
        calls += "download $modelId"
    }
    override fun cancelDownload(modelId: String) {
        calls += "cancel $modelId"
    }
    override fun startImport(uri: Uri) = Unit
    override suspend fun delete(modelId: String) {
        calls += "delete $modelId"
    }
    override fun cancelImport() = Unit
    override fun hasPartialDownload(modelId: String) = false
    override fun dismissError(modelId: String?) {
        calls += "dismiss $modelId"
    }
    override fun scanDevImportFolder() = Unit
}

private class FakeSettings : SettingsRepository {
    override val settings = MutableStateFlow(AppSettings())
    override suspend fun update(transform: (AppSettings) -> AppSettings) = settings.update(transform)
}

private class FakeEngineManager(private val settings: SettingsRepository, private val calls: MutableList<String>) :
    EngineManager {
    override val state = MutableStateFlow<EngineState>(EngineState.Unloaded)
    override suspend fun ensureLoaded(): LlmEngine = error("not used")
    override suspend fun switchTo(modelId: String) = settings.update { it.copy(activeModelId = modelId) }
    override suspend fun unload() {
        calls += "unload"
    }
}

private class FakeProbe(var outcome: NpuProbeResult = NpuProbeResult.Passed) : NpuProbe {
    override val running = MutableStateFlow(false)
    val results = MutableStateFlow<NpuProbeResult?>(null)
    var runs = 0
    override fun lastResult(modelId: String) = results
    override suspend fun run(modelId: String): NpuProbeResult {
        runs++
        results.value = outcome
        return outcome
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {
    private val models = FakeModels()
    private val settings = FakeSettings()
    private val tokens = FakeTokenStore()
    private val probe = FakeProbe()
    private val engine = FakeEngineManager(settings, models.calls)

    @Before
    fun setMain() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun viewModel(npuVariant: String? = "Google_Tensor_G5") = SetupViewModel(
        models,
        models,
        tokens,
        settings,
        engine,
        probe,
        object : DeviceCapabilities {
            override fun profile() = DeviceProfile("Google", "Tensor G5", npuVariant, 16L shl 30)
            override fun freeStorageBytes() = Long.MAX_VALUE
        }
    )

    private fun active() = settings.settings.value.activeModelId

    @Test
    fun listsOnlyModelsAvailableOnTheDevice() = runTest {
        assertEquals(listOf(GEMMA3, E2B), viewModel(npuVariant = null).state.value.models.map { it.spec.id })
        assertEquals(3, viewModel().state.value.models.size)
    }

    @Test
    fun continueNeedsTheDisclaimerAndAnInstalledSelection() = runTest {
        val vm = viewModel()
        vm.acceptDisclaimer(true)
        assertFalse(vm.state.value.canContinue)

        models.install(E2B)

        assertEquals(E2B, active())
        assertTrue(vm.state.value.canContinue)
        vm.acceptDisclaimer(false)
        assertFalse(vm.state.value.canContinue)
    }

    @Test
    fun anInstalledSelectionIsNotReplaced() = runTest {
        models.install(GEMMA3)
        val vm = viewModel()

        models.install(E2B)

        assertEquals(GEMMA3, active())
        vm.use(E2B)
        assertEquals(E2B, active())
    }

    @Test
    fun npuInstallRunsTheSelfTestOnce() = runTest {
        val vm = viewModel()
        assertEquals(0, probe.runs)

        models.install(NPU)

        assertEquals(1, probe.runs)
        assertEquals(NpuProbeResult.Passed, vm.state.value.npu.result)
        assertEquals(NPU, active())
    }

    @Test
    fun storedResultIsNotTestedAgain() = runTest {
        probe.results.value = NpuProbeResult.Passed
        models.install(NPU)

        viewModel()

        assertEquals(0, probe.runs)
    }

    @Test
    fun failedSelfTestFallsBackToAnInstalledModel() = runTest {
        probe.outcome = NpuProbeResult.Failed("dispatch error")
        models.install(E2B)
        val vm = viewModel()
        vm.use(NPU)

        models.install(NPU)

        assertEquals(E2B, active())
        assertEquals(E2B, vm.state.value.npu.switchedTo?.id)
    }

    @Test
    fun failedSelfTestWithoutAFallbackOffersOne() = runTest {
        probe.outcome = NpuProbeResult.Failed("dispatch error")
        val vm = viewModel()
        vm.acceptDisclaimer(true)

        models.install(NPU)

        assertEquals(NPU, active())
        assertEquals(listOf(E2B, GEMMA3), vm.state.value.npu.fallbacks.map { it.id })
        assertFalse(vm.state.value.canContinue)
        vm.use(GEMMA3)
        assertEquals(GEMMA3, active())
        assertTrue(vm.state.value.npu.fallbacks.isEmpty())
    }

    @Test
    fun savingATokenClearsTheCallerArrayAndOldTokenErrors() = runTest {
        models.statuses.getValue(GEMMA3).value = ModelStatus.Error(ModelError.BAD_TOKEN)
        val vm = viewModel()
        val input = " hf_testtoken123 ".toCharArray()

        vm.saveToken(input)

        assertTrue(input.all { it == '\u0000' })
        // The store writes on this dispatcher in the fake, so the state is already up to date.
        assertArrayEquals("hf_testtoken123".toCharArray(), tokens.read())
        assertTrue(vm.state.value.hasToken)
        assertTrue("dismiss $GEMMA3" in models.calls)
    }

    @Test
    fun invalidTokenIsReported() = runTest {
        val vm = viewModel()

        vm.saveToken("not a token".toCharArray())

        assertEquals(TokenProblem.INVALID, vm.state.value.tokenProblem)
        assertNull(tokens.read())
    }

    @Test
    fun deleteUnloadsTheEngineFirst() = runTest {
        viewModel().delete(GEMMA3)

        assertEquals(listOf("unload", "delete $GEMMA3"), models.calls)
    }

    @Test
    fun changingTheNetworkChoiceRequeuesDownloads() = runTest {
        models.statuses.getValue(GEMMA3).value = ModelStatus.Downloading(1, 2)

        viewModel().setWifiOnly(false)

        assertFalse(settings.settings.value.wifiOnly)
        assertEquals(listOf("cancel $GEMMA3", "download $GEMMA3"), models.calls)
    }
}
