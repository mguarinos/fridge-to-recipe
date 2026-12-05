package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Behaviour every [LlmEngine] must show; run against the fake and against the real engine. */
abstract class LlmEngineContractTest {
    private val spec = ModelCatalog.byId(ModelCatalog.GEMMA3_1B_CPU)
    private val file = File("/models/model.litertlm")

    /** An engine answering [OUTPUT]; when [failFirst], its first call fails with [FAILURE]. */
    protected abstract fun TestScope.createEngine(failFirst: Boolean = false): LlmEngine

    private suspend fun TestScope.loadedEngine(failFirst: Boolean = false) =
        createEngine(failFirst).also { it.load(spec, file, BackendKind.CPU) }

    private fun List<LlmEvent>.text() = filterIsInstance<LlmEvent.Chunk>().joinToString("") { it.text }

    @Test
    fun loadMovesFromUnloadedToReady() = runTest {
        val engine = createEngine()
        assertEquals(EngineState.Unloaded, engine.state.value)
        engine.load(spec, file, BackendKind.CPU)
        val ready = engine.state.value as EngineState.Ready
        assertEquals(spec.id, ready.modelId)
        assertEquals(BackendKind.CPU, ready.backend)
    }

    @Test
    fun streamsChunksThenExactlyOneCompletion() = runTest {
        val events = loadedEngine().generate("system", "user").toList()
        assertEquals(OUTPUT, events.text())
        assertEquals(1, events.count { it is LlmEvent.Completed })
        val stats = (events.last() as LlmEvent.Completed).stats
        assertEquals(spec.id, stats.modelId)
        assertEquals(BackendKind.CPU, stats.backend)
        assertEquals(events.size - 1, stats.chunkCount)
        assertEquals(OUTPUT.length, stats.outputChars)
    }

    @Test
    fun failureEndsTheFlowAndTheNextCallWorks() = runTest {
        val engine = loadedEngine(failFirst = true)
        val events = mutableListOf<LlmEvent>()
        val failure = runCatching { engine.generate("s", "u").collect { events += it } }.exceptionOrNull()
        assertEquals(FAILURE, failure?.message)
        assertTrue(events.none { it is LlmEvent.Completed })
        assertEquals(OUTPUT, engine.generate("s", "u").toList().text())
    }

    @Test
    fun cancellingACallLeavesTheEngineUsable() = runTest {
        val engine = loadedEngine()
        engine.generate("s", "u").first()
        assertEquals(OUTPUT, engine.generate("s", "u").toList().text())
    }

    @Test
    fun concurrentCallsBothComplete() = runTest {
        val engine = loadedEngine()
        val first = async { engine.generate("s", "one").toList() }
        val second = async { engine.generate("s", "two").toList() }
        assertEquals(OUTPUT, first.await().text())
        assertEquals(OUTPUT, second.await().text())
    }

    @Test
    fun unloadReturnsToUnloaded() = runTest {
        val engine = loadedEngine()
        engine.unload()
        assertEquals(EngineState.Unloaded, engine.state.value)
    }

    protected companion object {
        const val OUTPUT = "Tomato omelette"
        const val FAILURE = "boom"
        const val CHUNK_SIZE = 4
    }
}

class FakeLlmEngineContractTest : LlmEngineContractTest() {
    override fun TestScope.createEngine(failFirst: Boolean): LlmEngine {
        val answer = FakeLlmEngine.Response.Text(OUTPUT)
        val failure = FakeLlmEngine.Response.Error(IllegalStateException(FAILURE))
        return FakeLlmEngine(if (failFirst) listOf(failure, answer) else listOf(answer), CHUNK_SIZE)
    }
}

class LiteRtLmEngineContractTest : LlmEngineContractTest() {
    override fun TestScope.createEngine(failFirst: Boolean): LlmEngine {
        val runtime = FakeRuntime()
        var failing = failFirst
        runtime.script = { conversation ->
            if (failing) {
                failing = false
                conversation.listener.onError(IllegalStateException(FAILURE))
            } else {
                conversation.answer(*OUTPUT.chunked(CHUNK_SIZE).toTypedArray())
            }
        }
        return LiteRtLmEngine(runtime, FakeMonitor(), StandardTestDispatcher(testScheduler))
    }
}
