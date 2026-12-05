package com.mguarinos.fridgetorecipe.ui.settings

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA3_1B_CPU
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA4_E2B_CPU
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA4_E2B_NPU_G5
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val fakes = SettingsFakes()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = fakes.viewModel(dispatcher).also { vm ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
    }

    @Test
    fun listsTheModelsThisPhoneCanRun() = runTest(dispatcher) {
        assertEquals(
            listOf(GEMMA3_1B_CPU, GEMMA4_E2B_NPU_G5, GEMMA4_E2B_CPU),
            viewModel().state.value.models.map { it.spec.id }
        )
    }

    @Test
    fun unsupportedModelsAreListedOnlyWhileTheirFileIsInstalled() = runTest(dispatcher) {
        val phone = SettingsFakes(npuPhone = false)
        val vm = phone.viewModel(dispatcher)
        backgroundScope.launch { vm.state.collect() }
        assertEquals(listOf(GEMMA3_1B_CPU, GEMMA4_E2B_CPU), vm.state.value.models.map { it.spec.id })

        phone.install(GEMMA4_E2B_NPU_G5)

        assertFalse(vm.state.value.models.single { it.spec.id == GEMMA4_E2B_NPU_G5 }.supported)
    }

    @Test
    fun selectingAnInstalledModelSwitchesTheEngine() = runTest(dispatcher) {
        fakes.install(GEMMA4_E2B_CPU)
        val vm = viewModel()

        vm.select(GEMMA4_E2B_CPU)

        assertEquals(listOf("switch $GEMMA4_E2B_CPU"), fakes.log)
        assertEquals(GEMMA4_E2B_CPU, vm.state.value.models.single { it.active }.spec.id)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun aModelThatIsNotInstalledCannotBeSelected() = runTest(dispatcher) {
        viewModel().select(GEMMA4_E2B_CPU)

        assertEquals(emptyList<String>(), fakes.log)
    }

    @Test
    fun anUntestedNpuModelIsTestedBeforeSwitching() = runTest(dispatcher) {
        fakes.install(GEMMA4_E2B_NPU_G5)

        viewModel().select(GEMMA4_E2B_NPU_G5)

        assertEquals(listOf("probe $GEMMA4_E2B_NPU_G5", "switch $GEMMA4_E2B_NPU_G5"), fakes.log)
    }

    @Test
    fun aFailedSelfTestKeepsTheCurrentModel() = runTest(dispatcher) {
        fakes.install(GEMMA4_E2B_NPU_G5)
        fakes.probe.next = NpuProbeResult.Failed("no TPU")
        val vm = viewModel()

        vm.select(GEMMA4_E2B_NPU_G5)

        assertEquals(listOf("probe $GEMMA4_E2B_NPU_G5"), fakes.log)
        assertEquals(SettingsMessage.NPU_TEST_FAILED, vm.state.value.message)
        assertEquals(GEMMA3_1B_CPU, fakes.current.activeModelId)
        assertTrue(vm.state.value.models.single { it.isNpu }.npuFailed)
    }

    @Test
    fun theSelfTestCanBeRunAgain() = runTest(dispatcher) {
        fakes.install(GEMMA4_E2B_NPU_G5)
        fakes.probe.stored.value = NpuProbeResult.Failed("old")
        val vm = viewModel()

        vm.runNpuTest(GEMMA4_E2B_NPU_G5)

        assertEquals(NpuProbeResult.Passed, vm.state.value.models.single { it.isNpu }.npuResult)
        assertFalse(vm.state.value.npuTestRunning)
    }

    @Test
    fun theEngineIsUnloadedBeforeAModelIsDeleted() = runTest(dispatcher) {
        fakes.install(GEMMA3_1B_CPU)

        viewModel().delete(GEMMA3_1B_CPU)

        assertEquals(listOf("unload", "delete $GEMMA3_1B_CPU"), fakes.log)
    }

    @Test
    fun aFailedDeletionIsReported() = runTest(dispatcher) {
        fakes.install(GEMMA3_1B_CPU)
        fakes.models.failDelete = true
        val vm = viewModel()

        vm.delete(GEMMA3_1B_CPU)

        assertEquals(SettingsMessage.DELETE_FAILED, vm.state.value.message)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun onlyGatedModelsNeedATokenBeforeDownloading() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.needsSetup(GEMMA3_1B_CPU))
        assertFalse(vm.needsSetup(GEMMA4_E2B_CPU))

        fakes.tokens.save(charArrayOf('x'))

        assertFalse(vm.needsSetup(GEMMA3_1B_CPU))
    }

    @Test
    fun changingLanguageStoresItThenAppliesIt() = runTest(dispatcher) {
        viewModel().setLanguage(AppLanguage.FR)

        assertEquals(AppLanguage.FR, fakes.current.language)
        assertEquals(listOf("apply fr"), fakes.log)
        assertEquals(SettingsFakes.FRENCH_STAPLES, fakes.current.staples)
    }

    @Test
    fun staplesTheUserEditedAreNotTranslated() = runTest(dispatcher) {
        val vm = viewModel()
        vm.addStaples("flour")

        vm.setLanguage(AppLanguage.FR)

        assertEquals(SettingsFakes.ENGLISH_STAPLES + "flour", fakes.current.staples)
    }

    @Test
    fun aLanguagePickedInSystemSettingsIsWrittenBack() = runTest(dispatcher) {
        val vm = viewModel()
        vm.syncLanguage()
        assertEquals(AppLanguage.EN, fakes.current.language)

        fakes.locales.applied = AppLanguage.ES
        vm.syncLanguage()

        assertEquals(AppLanguage.ES, fakes.current.language)
        assertEquals(emptyList<String>(), fakes.log)
    }

    @Test
    fun theTokenCanBeDeleted() = runTest(dispatcher) {
        fakes.tokens.save(charArrayOf('x'))
        val vm = viewModel()
        assertTrue(vm.state.value.hasToken)

        vm.deleteToken()

        assertFalse(vm.state.value.hasToken)
        assertEquals(SettingsMessage.TOKEN_DELETED, vm.state.value.message)
    }
}
