package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * LiteRT-LM engine holding at most one native model. One mutex serialises loading, unloading and
 * generation, so the native engine is never closed while it is in use. It measures every call but
 * records nothing; callers decide what goes into the statistics history.
 */
internal class LiteRtLmEngine(
    private val runtime: LlmRuntime,
    private val monitor: SystemMonitor,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clockMs: () -> Long = { System.nanoTime() / NANOS_PER_MILLI }
) : LlmEngine {
    private class Loaded(
        val engine: RuntimeEngine,
        val spec: ModelSpec,
        val file: File,
        val backend: BackendKind,
        val loadTimeMs: Long
    ) {
        var calls = 0

        /** Set once the backend has refused to constrain its output. */
        var unconstrained = false
    }

    private val mutex = Mutex()
    private var loaded: Loaded? = null
    private val mutableState = MutableStateFlow<EngineState>(EngineState.Unloaded)
    override val state: StateFlow<EngineState> = mutableState.asStateFlow()

    /** True while a load, unload or generation is running. */
    val isBusy: Boolean get() = mutex.isLocked

    override suspend fun load(spec: ModelSpec, file: File, backend: BackendKind) {
        mutex.withLock {
            // Native initialisation can't be interrupted; finishing it keeps the engine owned.
            withContext(NonCancellable + dispatcher) {
                val current = loaded
                if (current != null &&
                    current.spec.id == spec.id &&
                    current.file == file &&
                    current.backend == backend
                ) {
                    return@withContext
                }
                release()
                mutableState.value = EngineState.Loading(spec.id)
                val start = clockMs()
                try {
                    val engine = runtime.createEngine(file.absolutePath, backend)
                    val loadTime = clockMs() - start
                    loaded = Loaded(engine, spec, file, backend, loadTime)
                    mutableState.value = EngineState.Ready(spec.id, backend, loadTime)
                } catch (error: Throwable) {
                    mutableState.value = EngineState.Failed(spec.id, error)
                    throw error
                }
            }
        }
    }

    override fun generate(
        systemPrompt: String,
        userPrompt: String,
        params: SamplerParams,
        history: List<ChatTurn>
    ): Flow<LlmEvent> = flow {
        mutex.withLock {
            val current = loaded ?: throw ModelNotReadyException("none")
            val coldStart = current.calls++ == 0
            val stats = measure(current, coldStart) {
                constrainedStream(current, Request(systemPrompt, userPrompt, history), params)
            }
            emit(LlmEvent.Completed(stats))
        }
    }.flowOn(dispatcher)

    private class Request(val systemPrompt: String, val userPrompt: String, val history: List<ChatTurn>)

    private class CallResult(
        val timeToFirstChunkMs: Long?,
        val totalTimeMs: Long,
        val chunkCount: Int,
        val outputChars: Int,
        val metrics: RuntimeMetrics
    )

    private suspend fun measure(current: Loaded, coldStart: Boolean, call: suspend () -> CallResult): GenerationStats {
        val thermalStart = monitor.thermalStatus()
        val peak = AtomicLong(0)
        fun sample() {
            monitor.processPssBytes()?.let { pss -> peak.updateAndGet { maxOf(it, pss) } }
        }
        sample()
        val result = coroutineScope {
            val sampler = launchSampler(::sample)
            try {
                call()
            } finally {
                sampler.cancel()
            }
        }
        sample()
        return GenerationStats(
            modelId = current.spec.id,
            backend = current.backend,
            engineLoadMs = current.loadTimeMs,
            coldStart = coldStart,
            nativeInitSeconds = result.metrics.nativeInitSeconds,
            prefillTokens = result.metrics.prefillTokens,
            prefillTokensPerSecond = result.metrics.prefillTokensPerSecond,
            decodeTokens = result.metrics.decodeTokens,
            decodeTokensPerSecond = result.metrics.decodeTokensPerSecond,
            nativeTimeToFirstTokenSeconds = result.metrics.timeToFirstTokenSeconds,
            timeToFirstChunkMs = result.timeToFirstChunkMs,
            totalTimeMs = result.totalTimeMs,
            chunkCount = result.chunkCount,
            outputChars = result.outputChars,
            maxContextTokens = current.engine.maxContextTokens,
            contextTokens = result.metrics.contextTokens,
            peakMemoryBytes = peak.get().takeIf { it > 0 },
            thermalStatusStart = thermalStart,
            thermalStatusEnd = monitor.thermalStatus(),
            batteryTemperatureCelsius = monitor.batteryTemperatureCelsius()
        )
    }

    private fun CoroutineScope.launchSampler(sample: () -> Unit) = launch {
        while (isActive) {
            delay(MEMORY_SAMPLE_INTERVAL_MS)
            sample()
        }
    }

    /** Not every backend can constrain its output; one that fails before writing is asked again without. */
    private suspend fun FlowCollector<LlmEvent>.constrainedStream(
        current: Loaded,
        request: Request,
        params: SamplerParams
    ): CallResult {
        val wanted = if (current.unconstrained) params.copy(jsonSchema = null) else params
        var wrote = false
        val watched = FlowCollector<LlmEvent> {
            wrote = true
            emit(it)
        }
        return try {
            watched.stream(current.engine, request, wanted)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (wanted.jsonSchema == null || wrote) throw error
            current.unconstrained = true
            stream(current.engine, request, wanted.copy(jsonSchema = null))
        }
    }

    private suspend fun FlowCollector<LlmEvent>.stream(
        engine: RuntimeEngine,
        request: Request,
        params: SamplerParams
    ): CallResult {
        val start = clockMs()
        val chunks = Channel<String>(Channel.UNLIMITED)
        val finished = CompletableDeferred<Long>()
        val firstChunkAt = AtomicLong(NOT_SET)
        val listener = object : RuntimeListener {
            override fun onText(text: String) {
                if (text.isEmpty()) return
                firstChunkAt.compareAndSet(NOT_SET, clockMs())
                chunks.trySend(text)
            }

            override fun onDone() {
                finished.complete(clockMs())
                chunks.close()
            }

            override fun onError(error: Throwable) {
                finished.complete(clockMs())
                // A native CancellationException must not look like the collector cancelling.
                chunks.close(LlmRuntimeException(error.message ?: error.javaClass.simpleName, error))
            }
        }
        val conversation = engine.createConversation(request.systemPrompt, params, request.history)
        var sent = false
        try {
            conversation.send(request.userPrompt, listener)
            sent = true
            var count = 0
            var characters = 0
            for (text in chunks) {
                count++
                characters += text.length
                emit(LlmEvent.Chunk(text))
            }
            return CallResult(
                timeToFirstChunkMs = firstChunkAt.get().takeIf { it != NOT_SET }?.let { it - start },
                totalTimeMs = finished.await() - start,
                chunkCount = count,
                outputChars = characters,
                metrics = conversation.metrics()
            )
        } finally {
            if (sent && !finished.isCompleted) {
                runCatching { conversation.cancel() }
                // Let the runtime acknowledge before the conversation is deleted.
                withContext(NonCancellable) { withTimeoutOrNull(CANCEL_TIMEOUT_MS) { finished.await() } }
            }
            runCatching { conversation.close() }
        }
    }

    override suspend fun unload() {
        mutex.withLock {
            withContext(NonCancellable + dispatcher) {
                release()
                mutableState.value = EngineState.Unloaded
            }
        }
    }

    /** Best effort for [AutoCloseable]; does nothing while busy. Prefer [unload]. */
    override fun close() {
        if (!mutex.tryLock()) return
        try {
            release()
            mutableState.value = EngineState.Unloaded
        } finally {
            mutex.unlock()
        }
    }

    private fun release() {
        loaded?.let { runCatching { it.engine.close() } }
        loaded = null
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
        const val NOT_SET = Long.MIN_VALUE
        const val MEMORY_SAMPLE_INTERVAL_MS = 500L
        const val CANCEL_TIMEOUT_MS = 10_000L
    }
}
