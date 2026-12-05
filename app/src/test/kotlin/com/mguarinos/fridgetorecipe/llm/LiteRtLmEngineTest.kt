@file:OptIn(ExperimentalCoroutinesApi::class)

package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiteRtLmEngineTest {
    private val spec = ModelCatalog.byId(ModelCatalog.GEMMA3_1B_CPU)
    private val file = File("/models/model.litertlm")
    private val runtime = FakeRuntime()
    private val monitor = FakeMonitor()
    private var now = 0L

    private fun TestScope.engine() = LiteRtLmEngine(runtime, monitor, StandardTestDispatcher(testScheduler)) { now }

    private suspend fun LlmEngine.completedStats() = (generate("s", "u").toList().last() as LlmEvent.Completed).stats

    @Test
    fun measuresTimesAndCopiesRuntimeValues() = runTest {
        runtime.metrics = RuntimeMetrics(1.5, 20, 100.0, 8, 12.0, 0.4, 28)
        runtime.script = {
            now += 300
            it.listener.onText("a")
            now += 700
            it.listener.onText("bc")
            it.listener.onDone()
        }
        monitor.pss = mutableListOf(100, 900)
        monitor.thermal = mutableListOf(0, 2)
        monitor.battery = 31.5
        val engine = engine()
        engine.load(spec, file, BackendKind.CPU)

        val stats = engine.completedStats()

        assertEquals(300L, stats.timeToFirstChunkMs)
        assertEquals(1000L, stats.totalTimeMs)
        assertEquals(2, stats.chunkCount)
        assertEquals(3, stats.outputChars)
        assertEquals(1.5, stats.nativeInitSeconds!!, 0.0)
        assertEquals(20, stats.prefillTokens)
        assertEquals(100.0, stats.prefillTokensPerSecond!!, 0.0)
        assertEquals(8, stats.decodeTokens)
        assertEquals(12.0, stats.decodeTokensPerSecond!!, 0.0)
        assertEquals(0.4, stats.nativeTimeToFirstTokenSeconds!!, 0.0)
        assertEquals(28, stats.contextTokens)
        assertEquals(900L, stats.peakMemoryBytes)
        assertEquals(0, stats.thermalStatusStart)
        assertEquals(2, stats.thermalStatusEnd)
        assertEquals(31.5, stats.batteryTemperatureCelsius!!, 0.0)
    }

    @Test
    fun unavailableValuesStayNull() = runTest {
        val engine = engine()
        engine.load(spec, file, BackendKind.CPU)
        val stats = engine.completedStats()
        assertNull(stats.nativeInitSeconds)
        assertNull(stats.decodeTokens)
        assertNull(stats.contextTokens)
        assertNull(stats.peakMemoryBytes)
        assertNull(stats.thermalStatusStart)
        assertNull(stats.batteryTemperatureCelsius)
    }

    @Test
    fun onlyTheFirstCallAfterALoadIsCold() = runTest {
        runtime.createError = { null }
        val engine = engine()
        engine.load(spec, file, BackendKind.CPU)
        assertTrue(engine.completedStats().coldStart)
        assertFalse(engine.completedStats().coldStart)
        engine.load(spec, file, BackendKind.CPU)
        assertFalse("loading the same model again is a no-op", engine.completedStats().coldStart)
        engine.unload()
        engine.load(spec, file, BackendKind.CPU)
        assertTrue(engine.completedStats().coldStart)
        assertEquals(2, runtime.engines.size)
    }

    @Test
    fun eachCallOpensAndClosesItsOwnConversation() = runTest {
        val engine = engine()
        engine.load(spec, file, BackendKind.CPU)
        engine.generate("rules", "first").toList()
        engine.generate("rules", "second").toList()
        assertEquals(listOf("first", "second"), runtime.conversations.map { it.prompt })
        assertTrue(runtime.conversations.all { it.closed && !it.cancelled })
    }

    @Test
    fun cancellingTheCollectorCancelsTheRuntimeAndClosesTheConversation() = runTest {
        runtime.script = { it.listener.onText("a") }
        val engine = engine()
        engine.load(spec, file, BackendKind.CPU)
        val job = launch { engine.generate("s", "u").collect {} }
        runCurrent()
        assertTrue(engine.isBusy)

        job.cancelAndJoin()
        runCurrent()

        val conversation = runtime.conversations.single()
        assertTrue(conversation.cancelled)
        assertTrue(conversation.closed)
        assertFalse(engine.isBusy)
    }

    @Test
    fun unloadAndNextCallWaitForTheRunningOne() = runTest {
        runtime.script = {}
        val engine = engine()
        engine.load(spec, file, BackendKind.CPU)
        val first = launch { engine.generate("s", "one").collect {} }
        runCurrent()
        val second = launch { engine.generate("s", "two").collect {} }
        runCurrent()
        assertEquals(1, runtime.conversations.size)

        runtime.conversations[0].answer("done")
        advanceTimeBy(1)
        runCurrent()
        assertEquals(2, runtime.conversations.size)
        val unload = launch { engine.unload() }
        runCurrent()
        assertEquals(1, runtime.openEngines)

        runtime.conversations[1].answer("done")
        first.join()
        second.join()
        unload.join()
        assertEquals(0, runtime.openEngines)
    }

    @Test
    fun failedLoadIsReportedInTheState() = runTest {
        runtime.createError = { IllegalStateException("bad file") }
        val engine = engine()
        val failure = runCatching { engine.load(spec, file, BackendKind.CPU) }.exceptionOrNull()
        assertEquals("bad file", failure?.message)
        assertEquals(spec.id, (engine.state.value as EngineState.Failed).modelId)
    }

    @Test
    fun generatingWithoutAModelFails() = runTest {
        val failure = runCatching { engine().generate("s", "u").toList() }.exceptionOrNull()
        assertTrue(failure is ModelNotReadyException)
    }
}
