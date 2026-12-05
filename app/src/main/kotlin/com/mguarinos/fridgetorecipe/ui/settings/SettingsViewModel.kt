package com.mguarinos.fridgetorecipe.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.ingredients.IngredientParser
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.llm.DeviceCapabilities
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.NpuProbe
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.ModelStatus
import com.mguarinos.fridgetorecipe.model.TokenStore
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ModelRow(
    val spec: ModelSpec,
    val status: ModelStatus,
    val active: Boolean,
    /** Only meaningful for NPU models; null when there is no valid self-test result. */
    val npuResult: NpuProbeResult?,
    /** False for an installed file this phone no longer qualifies for; it can only be deleted. */
    val supported: Boolean
) {
    val installed: Boolean get() = status is ModelStatus.Installed
    val isNpu: Boolean get() = spec.backend == BackendKind.NPU
    val npuFailed: Boolean get() = isNpu && npuResult is NpuProbeResult.Failed
}

enum class SettingsMessage { SWITCH_FAILED, DELETE_FAILED, SAVE_FAILED, NPU_TEST_FAILED, TOKEN_DELETED }

data class SettingsUiState(
    val loading: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val models: List<ModelRow> = emptyList(),
    val storageUsedBytes: Long = 0,
    val storageFreeBytes: Long = 0,
    val importError: ModelError? = null,
    val hasToken: Boolean = false,
    val npuTestRunning: Boolean = false,
    /** A model operation (switch or delete) is in progress. */
    val busy: Boolean = false,
    val message: SettingsMessage? = null
)

@Suppress("LongParameterList", "TooManyFunctions")
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val modelRepository: ModelRepository,
    private val tokenStore: TokenStore,
    private val engineManager: EngineManager,
    private val npuProbe: NpuProbe,
    private val device: DeviceCapabilities,
    private val locales: AppLocales,
    private val defaultStaples: DefaultStaples,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {
    private data class Local(
        val busy: Boolean = false,
        val testing: Boolean = false,
        val message: SettingsMessage? = null
    )

    private data class ModelsSnapshot(val rows: List<ModelRow>, val usedBytes: Long, val freeBytes: Long)

    private data class Environment(val importError: ModelError?, val hasToken: Boolean, val probing: Boolean)

    private val local = MutableStateFlow(Local())

    private val models = combine(
        combine(ModelCatalog.all.map { modelRepository.status(it.id) }) { it.toList() },
        combine(
            ModelCatalog.all.map { spec ->
                if (spec.backend == BackendKind.NPU) {
                    npuProbe.lastResult(spec.id).onStart { emit(null) }
                } else {
                    flowOf(null)
                }
            }
        ) { it.toList() }
    ) { statuses, probes ->
        val supported = ModelCatalog.availableFor(device.profile()).map { it.id }.toSet()
        val rows = ModelCatalog.all.mapIndexed { index, spec ->
            ModelRow(spec, statuses[index], active = false, probes[index], spec.id in supported)
        }
        ModelsSnapshot(
            rows = rows.filter { it.supported || it.installed },
            usedBytes = ModelCatalog.all.sumOf { modelRepository.installedFile(it.id)?.length() ?: 0L },
            freeBytes = device.freeStorageBytes()
        )
    }.flowOn(ioDispatcher)

    private val environment =
        combine(modelRepository.importError, tokenStore.hasToken, npuProbe.running, ::Environment)

    val state: StateFlow<SettingsUiState> =
        combine(settingsRepository.settings, models, environment, local) { settings, snapshot, env, local ->
            SettingsUiState(
                loading = false,
                settings = settings,
                models = snapshot.rows.map { it.copy(active = it.spec.id == settings.activeModelId) },
                storageUsedBytes = snapshot.usedBytes,
                storageFreeBytes = snapshot.freeBytes,
                importError = env.importError,
                hasToken = env.hasToken,
                npuTestRunning = env.probing || local.testing,
                busy = local.busy,
                message = local.message
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    /** Makes [modelId] the active model. An NPU model is only used if its self-test does not fail. */
    fun select(modelId: String) {
        if (modelRepository.installedFile(modelId) == null) return
        modelOperation(SettingsMessage.SWITCH_FAILED) {
            val isNpu = ModelCatalog.byId(modelId).backend == BackendKind.NPU
            if (isNpu && (npuProbe.lastResult(modelId).first() ?: probe(modelId)) is NpuProbeResult.Failed) {
                show(SettingsMessage.NPU_TEST_FAILED)
            } else {
                engineManager.switchTo(modelId)
            }
        }
    }

    fun runNpuTest(modelId: String) {
        if (local.value.testing || npuProbe.running.value) return
        viewModelScope.launch {
            guarded(SettingsMessage.NPU_TEST_FAILED) {
                if (probe(modelId) is NpuProbeResult.Failed) show(SettingsMessage.NPU_TEST_FAILED)
            }
        }
    }

    /** True when a download needs a Hugging Face token that has not been entered yet. */
    suspend fun needsSetup(modelId: String): Boolean = ModelCatalog.byId(modelId).gated && !tokenStore.hasToken.first()

    fun download(modelId: String) = modelRepository.startDownload(modelId)

    fun cancelDownload(modelId: String) = modelRepository.cancelDownload(modelId)

    fun import(uri: Uri) = modelRepository.startImport(uri)

    fun delete(modelId: String) = modelOperation(SettingsMessage.DELETE_FAILED) {
        // Leaving the screen must not stop half-way, with the engine unloaded and the file kept.
        withContext(NonCancellable) {
            engineManager.unload()
            modelRepository.delete(modelId)
        }
    }

    /** Stores the language, then applies it to the interface. */
    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            guarded(SettingsMessage.SAVE_FAILED) {
                settingsRepository.storeLanguage(language, defaultStaples)
                locales.apply(language)
            }
        }
    }

    /** Follows a language picked in the system's per-app language settings. */
    fun syncLanguage() {
        viewModelScope.launch {
            guarded(SettingsMessage.SAVE_FAILED) { settingsRepository.syncLanguage(locales, defaultStaples) }
        }
    }

    fun addStaples(text: String) = save {
        it.copy(staples = IngredientParser.merge(it.staples, IngredientParser.parse(text)))
    }

    fun removeStaple(staple: String) = save { it.copy(staples = it.staples - staple) }

    fun restoreDefaultStaples() = save { it.copy(staples = defaultStaples.forLanguage(it.language)) }

    fun addAvoided(text: String) = save {
        it.copy(avoid = IngredientParser.merge(it.avoid, IngredientParser.parse(text)))
    }

    fun removeAvoided(food: String) = save { it.copy(avoid = it.avoid - food) }

    fun setWifiOnly(wifiOnly: Boolean) = save { it.copy(wifiOnly = wifiOnly) }

    fun deleteToken() {
        viewModelScope.launch {
            guarded(SettingsMessage.SAVE_FAILED) {
                tokenStore.clear()
                show(SettingsMessage.TOKEN_DELETED)
            }
        }
    }

    fun messageShown() = local.update { it.copy(message = null) }

    private fun save(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            guarded(SettingsMessage.SAVE_FAILED) { settingsRepository.update(transform) }
        }
    }

    private suspend fun probe(modelId: String): NpuProbeResult {
        local.update { it.copy(testing = true) }
        try {
            return npuProbe.run(modelId)
        } finally {
            local.update { it.copy(testing = false) }
        }
    }

    /** Switching and deleting run one at a time. */
    private fun modelOperation(failure: SettingsMessage, block: suspend () -> Unit) {
        if (local.value.busy) return
        local.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                guarded(failure, block)
            } finally {
                local.update { it.copy(busy = false) }
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun guarded(failure: SettingsMessage, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            show(failure)
        }
    }

    private fun show(message: SettingsMessage) = local.update { it.copy(message = message) }

    companion object {

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                SettingsViewModel(
                    settingsRepository = container.settings,
                    modelRepository = container.models,
                    tokenStore = container.tokens,
                    engineManager = container.engineManager,
                    npuProbe = container.npuProbe,
                    device = container.device,
                    locales = AppCompatLocales,
                    defaultStaples = ResourceDefaultStaples(application)
                )
            }
        }
    }
}
