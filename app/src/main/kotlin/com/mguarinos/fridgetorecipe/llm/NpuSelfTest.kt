package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class NpuStatus { RUNNING, PASSED, FAILED, TIMED_OUT, NO_OUTPUT }

internal data class NpuRecord(val key: String, val status: NpuStatus, val message: String = "")

internal interface NpuResultStore {
    fun observe(modelId: String): Flow<NpuRecord?>
    suspend fun write(modelId: String, record: NpuRecord)
    suspend fun clear(modelId: String)
}

/** User-facing texts for failures that have no runtime error message. */
internal interface NpuMessages {
    fun timedOut(): String
    fun interrupted(): String
    fun noOutput(): String
}

/**
 * Loads a model on the NPU with a throwaway engine and generates a few tokens. The caller must make
 * sure no other model is loaded. A "running" marker is stored first, so that a native crash during
 * the test is reported as a failure on the next start instead of being repeated automatically.
 */
internal class NpuSelfTest(
    private val store: NpuResultStore,
    private val keyOf: (ModelSpec) -> String,
    private val newEngine: () -> LlmEngine,
    private val messages: NpuMessages,
    private val scope: CoroutineScope,
    private val timeoutMs: Long = TIMEOUT_MS
) {
    private val active = MutableStateFlow<Set<String>>(emptySet())

    /** Null when there is no result for the current key. */
    fun observe(spec: ModelSpec): Flow<NpuProbeResult?> =
        combine(store.observe(spec.id), active) { record, running -> resultOf(spec, record, spec.id in running) }
            .distinctUntilChanged()

    suspend fun cached(spec: ModelSpec): NpuProbeResult? = observe(spec).first()

    suspend fun execute(spec: ModelSpec, file: File): NpuProbeResult {
        val key = keyOf(spec)
        active.update { it + spec.id }
        var finished = false
        try {
            store.write(spec.id, NpuRecord(key, NpuStatus.RUNNING))
            val attempt = scope.async { attempt(spec, file, key) }
            val record = try {
                withTimeoutOrNull(timeoutMs) { attempt.await() } ?: NpuRecord(key, NpuStatus.TIMED_OUT)
            } catch (cancelled: CancellationException) {
                // Wait for the test engine to be released, so that no second model is loaded beside it.
                attempt.cancel()
                withContext(NonCancellable) { withTimeoutOrNull(timeoutMs) { attempt.join() } }
                throw cancelled
            } finally {
                // A blocking native call can't be interrupted; the attempt cleans up when it returns.
                attempt.cancel()
            }
            store.write(spec.id, record)
            finished = true
            return checkNotNull(resultOf(spec, record, running = false))
        } finally {
            withContext(NonCancellable) {
                if (!finished) store.clear(spec.id)
                active.update { it - spec.id }
            }
        }
    }

    private suspend fun attempt(spec: ModelSpec, file: File, key: String): NpuRecord {
        val engine = newEngine()
        return try {
            engine.load(spec, file, BackendKind.NPU)
            var chunks = 0
            engine.generate(systemPrompt = "", userPrompt = PROMPT)
                .filterIsInstance<LlmEvent.Chunk>()
                .take(CHUNKS)
                .collect { chunks++ }
            NpuRecord(key, if (chunks > 0) NpuStatus.PASSED else NpuStatus.NO_OUTPUT)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            // Includes linkage errors from a missing or mismatched native library.
            NpuRecord(key, NpuStatus.FAILED, (error.message ?: error.javaClass.simpleName).take(MESSAGE_LIMIT))
        } finally {
            withContext(NonCancellable) { runCatching { engine.unload() } }
        }
    }

    private fun resultOf(spec: ModelSpec, record: NpuRecord?, running: Boolean): NpuProbeResult? {
        if (record == null || record.key != keyOf(spec)) return null
        return when (record.status) {
            NpuStatus.PASSED -> NpuProbeResult.Passed
            NpuStatus.FAILED -> NpuProbeResult.Failed(record.message)
            NpuStatus.TIMED_OUT -> NpuProbeResult.Failed(messages.timedOut())
            NpuStatus.NO_OUTPUT -> NpuProbeResult.Failed(messages.noOutput())
            NpuStatus.RUNNING -> if (running) null else NpuProbeResult.Failed(messages.interrupted())
        }
    }

    companion object {
        const val TIMEOUT_MS = 60_000L
        const val CHUNKS = 8
        private const val PROMPT = "Count from one to ten."
        private const val MESSAGE_LIMIT = 500
    }
}
