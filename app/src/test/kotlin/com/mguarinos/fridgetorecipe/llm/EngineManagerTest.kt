@file:OptIn(ExperimentalCoroutinesApi::class)

package com.mguarinos.fridgetorecipe.llm

import android.content.ComponentCallbacks2
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA3_1B_CPU as GEMMA3
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA4_E2B_CPU as E2B_CPU
import com.mguarinos.fridgetorecipe.model.ModelCatalog.GEMMA4_E2B_NPU_G5 as E2B_NPU
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EngineManagerTest {
    private val runtime = FakeRuntime()
    private val monitor = FakeMonitor()
    private val store = FakeNpuStore()
    private val models = FakeModels(GEMMA3, E2B_NPU)
    private val settings = FakeSettings(GEMMA3)
    private var device: DeviceCapabilities = FakeDevice()

    private fun TestScope.manager(): DefaultEngineManager {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = LiteRtLmEngine(runtime, monitor, dispatcher)
        val selfTest = NpuSelfTest(
            store = store,
            keyOf = { "key-${it.id}" },
            newEngine = { LiteRtLmEngine(runtime, monitor, dispatcher) },
            messages = FakeNpuMessages,
            scope = backgroundScope
        )
        return DefaultEngineManager(
            engine = engine,
            isEngineBusy = { engine.isBusy },
            settings = settings,
            models = models,
            device = device,
            availableMemoryBytes = monitor::availableMemoryBytes,
            selfTest = selfTest,
            scope = backgroundScope
        )
    }

    private fun TestScope.probe(manager: DefaultEngineManager) = DefaultNpuProbe(
        manager,
        models,
        object : NpuRequestMessages {
            override fun notInstalled() = "not installed"
            override fun notEnoughMemory() = "no memory"
        }
    )

    private fun EngineManager.readyModel() = (state.value as EngineState.Ready).modelId

    private fun failNpu() {
        runtime.createError = { if (it == BackendKind.NPU) IllegalStateException("DISPATCH_OP") else null }
    }

    @Test
    fun loadsTheActiveModelOnce() = runTest {
        val manager = manager()
        assertEquals(EngineState.Unloaded, manager.state.value)
        val first = manager.ensureLoaded()
        assertTrue(first === manager.ensureLoaded())
        assertEquals(GEMMA3, manager.readyModel())
        assertEquals(1, runtime.engines.size)
    }

    @Test
    fun switchingUnloadsFirstAndLoadsLazily() = runTest {
        models.install(E2B_CPU)
        val manager = manager()
        manager.ensureLoaded()

        manager.switchTo(E2B_CPU)

        assertEquals(E2B_CPU, settings.settings.value.activeModelId)
        assertEquals(EngineState.Unloaded, manager.state.value)
        manager.ensureLoaded()
        assertEquals(E2B_CPU, manager.readyModel())
        assertEquals(1, runtime.maxOpenEngines)
    }

    @Test
    fun switchingWaitsForTheRunningGeneration() = runTest {
        models.install(E2B_CPU)
        runtime.script = {}
        val manager = manager()
        val engine = manager.ensureLoaded()
        val generation = launch { engine.generate("s", "u").collect {} }
        runCurrent()

        val switch = launch { manager.switchTo(E2B_CPU) }
        runCurrent()
        assertFalse(switch.isCompleted)
        assertEquals(1, runtime.openEngines)

        runtime.conversations.single().answer("done")
        generation.join()
        switch.join()
        assertEquals(0, runtime.openEngines)
    }

    @Test
    fun refusesModelsThatAreNotInstalled() = runTest {
        settings.update { it.copy(activeModelId = E2B_CPU) }
        val failure = runCatching { manager().ensureLoaded() }.exceptionOrNull()
        assertEquals(E2B_CPU, (failure as ModelNotReadyException).modelId)
        settings.update { it.copy(activeModelId = "unknown") }
        assertTrue(runCatching { manager().ensureLoaded() }.exceptionOrNull() is ModelNotReadyException)
    }

    @Test
    fun refusesToLoadWithoutEnoughFreeMemory() = runTest {
        monitor.available = 100L shl 20
        val failure = runCatching { manager().ensureLoaded() }.exceptionOrNull()
        assertTrue(failure is InsufficientMemoryException)
        assertTrue(runtime.engines.isEmpty())
    }

    @Test
    fun testsTheNpuBeforeFirstUse() = runTest {
        settings.update { it.copy(activeModelId = E2B_NPU) }
        val manager = manager()
        manager.ensureLoaded()
        assertEquals(E2B_NPU, manager.readyModel())
        assertEquals(NpuStatus.PASSED, store.records.value.getValue(E2B_NPU).status)
        assertEquals(2, runtime.engines.size)
        assertEquals(1, runtime.maxOpenEngines)
    }

    @Test
    fun fallsBackToACpuModelWhenTheNpuFails() = runTest {
        settings.update { it.copy(activeModelId = E2B_NPU) }
        models.install(E2B_CPU)
        failNpu()
        val manager = manager()

        manager.ensureLoaded()
        manager.ensureLoaded()

        assertEquals("E2B on CPU is preferred", E2B_CPU, manager.readyModel())
        assertEquals("the user's choice is kept", E2B_NPU, settings.settings.value.activeModelId)
        assertEquals("the fallback stays loaded", 1, runtime.engines.size)
    }

    @Test
    fun reportsAnUnusableNpuWhenNothingCanReplaceIt() = runTest {
        settings.update { it.copy(activeModelId = E2B_NPU) }
        models.delete(GEMMA3)
        failNpu()
        val failure = runCatching { manager().ensureLoaded() }.exceptionOrNull()
        assertEquals("DISPATCH_OP", (failure as NpuUnavailableException).message)
    }

    @Test
    fun fallsBackWhenTheChipHasNoNpuBuild() = runTest {
        settings.update { it.copy(activeModelId = E2B_NPU) }
        device = FakeDevice(variant = null)
        val manager = manager()
        manager.ensureLoaded()
        assertEquals(GEMMA3, manager.readyModel())
    }

    @Test
    fun aLoadFailureAfterAPassedTestIsNotRetriedUntilReselected() = runTest {
        settings.update { it.copy(activeModelId = E2B_NPU) }
        store.write(E2B_NPU, NpuRecord("key-$E2B_NPU", NpuStatus.PASSED))
        var npuAttempts = 0
        runtime.createError = { backend ->
            if (backend == BackendKind.NPU) IllegalStateException("flaky").also { npuAttempts++ } else null
        }
        val manager = manager()
        manager.ensureLoaded()
        manager.ensureLoaded()
        assertEquals(GEMMA3, manager.readyModel())
        assertEquals(1, npuAttempts)

        manager.switchTo(E2B_NPU)
        manager.ensureLoaded()
        assertEquals(2, npuAttempts)
    }

    @Test
    fun releasesTheModelInTheBackgroundButNotDuringGeneration() = runTest {
        val manager = manager()
        val engine = manager.ensureLoaded()
        manager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        advanceUntilIdle()
        runCurrent()
        assertEquals(1, runtime.openEngines)

        runtime.script = {}
        val generation = launch { engine.generate("s", "u").collect {} }
        runCurrent()
        manager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        runtime.conversations.single().answer("done")
        generation.join()
        runCurrent()
        assertEquals(1, runtime.openEngines)

        manager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        runCurrent()
        manager.state.first { it == EngineState.Unloaded }
        assertEquals(0, runtime.openEngines)
    }

    @Test
    fun diagnosticsLoadingKeepsTheActiveModel() = runTest {
        models.install(E2B_CPU)
        val manager = manager()
        manager.loadModel(E2B_CPU)
        assertEquals(E2B_CPU, manager.readyModel())
        assertEquals(GEMMA3, settings.settings.value.activeModelId)
    }

    @Test
    fun selfTestOnRequestRunsWithNothingElseLoaded() = runTest {
        val manager = manager()
        manager.ensureLoaded()
        val probe = probe(manager)

        assertEquals(NpuProbeResult.Passed, probe.run(E2B_NPU))

        assertEquals(1, runtime.maxOpenEngines)
        assertEquals(0, runtime.openEngines)
        assertFalse(probe.running.value)
        assertEquals(NpuProbeResult.Passed, probe.lastResult(E2B_NPU).first())
    }

    @Test
    fun selfTestDoesNotApplyToCpuModelsOrOtherChips() = runTest {
        assertEquals(NpuProbeResult.NotApplicable, probe(manager()).run(GEMMA3))
        device = FakeDevice(variant = null)
        assertEquals(NpuProbeResult.NotApplicable, probe(manager()).run(E2B_NPU))
        assertEquals(NpuProbeResult.NotApplicable, probe(manager()).lastResult(E2B_NPU).first())
    }

    @Test
    fun memoryShortageIsNotStoredAsAnNpuFailure() = runTest {
        monitor.available = 0
        assertEquals(NpuProbeResult.Failed("no memory"), probe(manager()).run(E2B_NPU))
        assertTrue(store.records.value.isEmpty())
    }
}
