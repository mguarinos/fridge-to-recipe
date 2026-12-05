@file:OptIn(ExperimentalCoroutinesApi::class)

package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.model.ModelCatalog
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NpuSelfTestTest {
    private val spec = ModelCatalog.byId(ModelCatalog.GEMMA4_E2B_NPU_G5)
    private val file = File("/models/npu.litertlm")
    private val runtime = FakeRuntime()
    private val store = FakeNpuStore()
    private var build = "build-1"

    private fun TestScope.selfTest(): NpuSelfTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return NpuSelfTest(
            store = store,
            keyOf = { npuResultKey(it, versionCode = 1, fingerprint = build) },
            newEngine = { LiteRtLmEngine(runtime, FakeMonitor(), dispatcher) },
            messages = FakeNpuMessages,
            scope = backgroundScope
        )
    }

    @Test
    fun passesAfterAFewTokensAndReleasesTheEngine() = runTest {
        runtime.script = { conversation -> repeat(20) { conversation.listener.onText("x") } }
        assertEquals(NpuProbeResult.Passed, selfTest().execute(spec, file))
        assertTrue(runtime.conversations.single().cancelled)
        assertEquals(0, runtime.openEngines)
    }

    @Test
    fun storesTheRuntimeError() = runTest {
        runtime.createError = { UnsatisfiedLinkError("libedgetpu_litert.so") }
        val test = selfTest()
        val expected = NpuProbeResult.Failed("libedgetpu_litert.so")
        assertEquals(expected, test.execute(spec, file))
        assertEquals(expected, test.cached(spec))
    }

    @Test
    fun failsWhenNothingIsGenerated() = runTest {
        runtime.script = { it.answer() }
        assertEquals(NpuProbeResult.Failed("no output"), selfTest().execute(spec, file))
    }

    @Test
    fun timesOutAfterSixtySeconds() = runTest {
        runtime.script = {}
        assertEquals(NpuProbeResult.Failed("timed out"), selfTest().execute(spec, file))
        assertEquals(NpuSelfTest.TIMEOUT_MS, testScheduler.currentTime)
        runCurrent()
        assertEquals(0, runtime.openEngines)
    }

    @Test
    fun resultExpiresWhenTheBuildChanges() = runTest {
        val test = selfTest()
        test.execute(spec, file)
        assertEquals(NpuProbeResult.Passed, test.cached(spec))
        build = "build-2"
        assertNull(test.cached(spec))
    }

    @Test
    fun anUnfinishedTestFromAnEarlierProcessCountsAsFailed() = runTest {
        store.write(spec.id, NpuRecord(npuResultKey(spec, 1, build), NpuStatus.RUNNING))
        assertEquals(NpuProbeResult.Failed("interrupted"), selfTest().cached(spec))
    }

    @Test
    fun aRunningTestHasNoResultAndCancellingItStoresNone() = runTest {
        runtime.script = {}
        val test = selfTest()
        val job = launch { test.execute(spec, file) }
        runCurrent()
        assertNull(test.cached(spec))
        job.cancelAndJoin()
        assertNull(test.cached(spec))
        assertTrue(store.records.value.isEmpty())
    }
}
