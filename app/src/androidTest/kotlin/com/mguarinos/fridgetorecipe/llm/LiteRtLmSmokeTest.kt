package com.mguarinos.fridgetorecipe.llm

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real engine on a real device. Read the results with `adb logcat -s LlmSmoke`. */
@RunWith(AndroidJUnit4::class)
class LiteRtLmSmokeTest {
    @get:Rule
    val model = ModelRule()

    private fun newEngine() = LiteRtLmEngine(
        LiteRtRuntime(model.app.applicationInfo.nativeLibraryDir, File(model.app.cacheDir, "litertlm-test")),
        AndroidSystemMonitor(model.app)
    )

    private fun streamsAReply() = runBlocking {
        val engine = newEngine()
        try {
            withTimeout(TIMEOUT_MS) {
                engine.load(model.spec, model.file, model.spec.backend)
                repeat(2) { call ->
                    val events = engine.generate("You are a concise cook.", PROMPT).toList()
                    val text = events.filterIsInstance<LlmEvent.Chunk>().joinToString("") { it.text }
                    val stats = (events.last() as LlmEvent.Completed).stats
                    Log.i(TAG, "${model.spec.id} call $call: $stats")
                    Log.i(TAG, text)
                    assertTrue(text.isNotBlank())
                    assertEquals(call == 0, stats.coldStart)
                    assertEquals(model.spec.backend, stats.backend)
                    assertNotNull("benchmark info", stats.decodeTokensPerSecond)
                    assertNotNull("token count", stats.contextTokens)
                    assertNotNull("peak memory", stats.peakMemoryBytes)
                }
            }
        } finally {
            engine.unload()
        }
    }

    private fun survivesCancellation() = runBlocking {
        val engine = newEngine()
        try {
            withTimeout(TIMEOUT_MS) {
                engine.load(model.spec, model.file, model.spec.backend)
                engine.generate("", PROMPT).first()
                val events = engine.generate("", PROMPT).toList()
                assertTrue(events.last() is LlmEvent.Completed)
            }
        } finally {
            engine.unload()
        }
    }

    @Test
    @RequiresModel(ModelCatalog.GEMMA3_1B_CPU)
    fun gemma3StreamsAReplyOnCpu() = streamsAReply()

    @Test
    @RequiresModel(ModelCatalog.GEMMA3_1B_CPU)
    fun gemma3SurvivesCancellationOnCpu() = survivesCancellation()

    @Test
    @RequiresModel(ModelCatalog.GEMMA4_E2B_CPU)
    fun gemma4StreamsAReplyOnCpu() = streamsAReply()

    @Test
    @RequiresModel(ModelCatalog.GEMMA4_E2B_NPU_G5)
    fun gemma4StreamsAReplyOnNpu() = streamsAReply()

    @Test
    @RequiresModel(ModelCatalog.GEMMA4_E2B_NPU_G5)
    fun gemma4SurvivesCancellationOnNpu() = survivesCancellation()

    private companion object {
        const val TAG = "LlmSmoke"
        const val TIMEOUT_MS = 5 * 60_000L
        const val PROMPT = "Suggest one quick dish with eggs and tomatoes, in three short steps."
    }
}
