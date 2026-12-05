package com.mguarinos.fridgetorecipe.llm

import android.net.Uri
import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunRecord
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelStatus
import java.io.File
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal class FakeRuntime : LlmRuntime {
    /** What a conversation does when it is sent a prompt. By default it answers at once. */
    var script: (FakeConversation) -> Unit = { it.answer("Hel", "lo") }
    var createError: (BackendKind) -> Throwable? = { null }
    var metrics = RuntimeMetrics()
    val engines = mutableListOf<FakeRuntimeEngine>()
    val conversations = mutableListOf<FakeConversation>()
    var maxOpenEngines = 0
    val openEngines get() = engines.count { !it.closed }

    override fun createEngine(modelPath: String, backend: BackendKind): RuntimeEngine {
        createError(backend)?.let { throw it }
        return FakeRuntimeEngine(modelPath, backend).also {
            engines += it
            maxOpenEngines = maxOf(maxOpenEngines, openEngines)
        }
    }

    inner class FakeRuntimeEngine(val modelPath: String, val backend: BackendKind) : RuntimeEngine {
        var closed = false

        override fun createConversation(
            systemPrompt: String,
            params: SamplerParams,
            history: List<ChatTurn>
        ): RuntimeConversation {
            check(!closed)
            return FakeConversation(systemPrompt).also { conversations += it }
        }

        override fun close() {
            closed = true
        }
    }

    inner class FakeConversation(val systemPrompt: String) : RuntimeConversation {
        var prompt: String? = null
        var cancelled = false
        var closed = false
        lateinit var listener: RuntimeListener

        fun answer(vararg chunks: String) {
            chunks.forEach(listener::onText)
            listener.onDone()
        }

        override fun send(prompt: String, listener: RuntimeListener) {
            this.prompt = prompt
            this.listener = listener
            script(this)
        }

        override fun cancel() {
            cancelled = true
            listener.onError(CancellationException("cancelled"))
        }

        override fun metrics() = this@FakeRuntime.metrics

        override fun close() {
            closed = true
        }
    }
}

internal class FakeMonitor : SystemMonitor {
    var pss = mutableListOf<Long>()
    var thermal = mutableListOf<Int>()
    var battery: Double? = null
    var available = 64L shl 30
    override fun processPssBytes(): Long? = pss.removeFirstOrNull()
    override fun thermalStatus(): Int? = thermal.removeFirstOrNull()
    override fun batteryTemperatureCelsius() = battery
    override fun availableMemoryBytes() = available
}

internal class FakeModels(vararg installed: String) : ModelRepository {
    private val statuses = ModelCatalog.all.associate {
        it.id to MutableStateFlow<ModelStatus>(ModelStatus.NotInstalled)
    }

    init {
        installed.forEach(::install)
    }

    fun install(modelId: String) {
        statuses.getValue(modelId).value = ModelStatus.Installed(File("/models/$modelId"))
    }

    override fun status(modelId: String) = statuses.getValue(modelId)
    override val importError = MutableStateFlow<ModelError?>(null)
    override fun startDownload(modelId: String) = Unit
    override fun cancelDownload(modelId: String) = Unit
    override fun startImport(uri: Uri) = Unit
    override fun installedFile(modelId: String) = (statuses[modelId]?.value as? ModelStatus.Installed)?.file
    override suspend fun delete(modelId: String) {
        statuses.getValue(modelId).value = ModelStatus.NotInstalled
    }
}

internal class FakeSettings(activeModelId: String) : SettingsRepository {
    override val settings = MutableStateFlow(AppSettings(activeModelId = activeModelId))
    override suspend fun update(transform: (AppSettings) -> AppSettings) = settings.update(transform)
}

internal class FakeDevice(private val variant: String? = "Google_Tensor_G5") : DeviceCapabilities {
    override fun profile() = DeviceProfile("Google", "Tensor G5", variant, 16L shl 30)
    override fun freeStorageBytes() = 64L shl 30
}

internal class FakeNpuStore : NpuResultStore {
    val records = MutableStateFlow<Map<String, NpuRecord>>(emptyMap())
    override fun observe(modelId: String) = records.map { it[modelId] }
    override suspend fun write(modelId: String, record: NpuRecord) = records.update { it + (modelId to record) }
    override suspend fun clear(modelId: String) = records.update { it - modelId }
}

internal object FakeNpuMessages : NpuMessages {
    override fun timedOut() = "timed out"
    override fun interrupted() = "interrupted"
    override fun noOutput() = "no output"
}

internal class FakeRunStats : RunStatsRepository {
    val rows = MutableStateFlow<List<RunRecord>>(emptyList())
    override fun observeAll() = rows
    override suspend fun add(stats: GenerationStats, source: RunSource) =
        rows.update { listOf(RunRecord(it.size + 1L, Instant.EPOCH, source, stats)) + it }
    override suspend fun clear() {
        rows.value = emptyList()
    }
}
