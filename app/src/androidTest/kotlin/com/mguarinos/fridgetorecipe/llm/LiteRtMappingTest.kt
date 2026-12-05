@file:OptIn(ExperimentalApi::class)

package com.mguarinos.fridgetorecipe.llm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.ai.edge.litertlm.BenchmarkInfo
import com.google.ai.edge.litertlm.ExperimentalApi
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Needs no model. On the device because litertlm-android ships Java 25 class files, which the
 * JDK 17 unit-test JVM can't load.
 */
@RunWith(AndroidJUnit4::class)
class LiteRtMappingTest {
    @Test
    fun zeroBenchmarkValuesMeanUnavailable() {
        val empty = runtimeMetrics(BenchmarkInfo(0.0, 0.0, 0, 0, 0.0, 0.0, emptyMap(), 0), 0)
        assertEquals(RuntimeMetrics(), empty)
        val full = runtimeMetrics(BenchmarkInfo(2.0, 0.5, 11, 7, 90.0, 14.0, emptyMap(), 0), 18)
        assertEquals(RuntimeMetrics(2.0, 11, 90.0, 7, 14.0, 0.5, 18), full)
        assertEquals(RuntimeMetrics(), runtimeMetrics(null, null))
    }

    @Test
    fun npuGetsNoCustomSampler() {
        assertNull(samplerConfig(BackendKind.NPU, SamplerParams(), seed = 7))
        val cpu = samplerConfig(BackendKind.CPU, SamplerParams(topK = 12, temperature = 0.5f), seed = 7)!!
        assertEquals(12, cpu.topK)
        assertEquals(0.5, cpu.temperature, 0.0)
        assertEquals(7, cpu.seed)
    }
}
