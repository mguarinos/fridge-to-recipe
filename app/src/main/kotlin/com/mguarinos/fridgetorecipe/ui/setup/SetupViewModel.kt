package com.mguarinos.fridgetorecipe.ui.setup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.llm.DeviceCapabilities
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.NpuProbe
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelRepositoryExtras
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.ModelStatus
import com.mguarinos.fridgetorecipe.model.TokenStore
import com.mguarinos.fridgetorecipe.model.token.normaliseToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ModelItem(
    val spec: ModelSpec,
    val status: ModelStatus,
    val active: Boolean,
    val hasPartialDownload: Boolean = false
) {
    val installed: Boolean get() = status is ModelStatus.Installed
}

enum class TokenProblem { INVALID, SAVE_FAILED }

data class NpuState(
    val running: Boolean = false,
    /** Null until a self-test result exists for the installed file. */
    val result: NpuProbeResult? = null,
    /** Model the app switched to because the self-test failed. */
    val switchedTo: ModelSpec? = null,
    /** Models offered when the self-test failed and the NPU model is still selected. */
    val fallbacks: List<ModelSpec> = emptyList()
)

data class SetupUiState(
    val loading: Boolean = true,
    val disclaimerAccepted: Boolean = false,
    val wifiOnly: Boolean = true,
    val hasToken: Boolean = false,
    val tokenProblem: TokenProblem? = null,
    val models: List<ModelItem> = emptyList(),
    val importRunning: Boolean = false,
    val importError: ModelError? = null,
    val npu: NpuState = NpuState(),
    val devImportAvailable: Boolean = false,
    val canContinue: Boolean = false
)

private data class Local(
    val tokenProblem: TokenProblem? = null,
    val probeStarted: Boolean = false,
    /** Result of a self-test run from this screen, used if the probe has not published it. */
    val probeResult: NpuProbeResult? = null,
    val switchedTo: ModelSpec? = null
)

private data class ImportState(val running: Boolean, val error: ModelError?)

private data class ProbeState(val running: Boolean, val result: NpuProbeResult?)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SetupViewModel(
    private val models: ModelRepository,
    private val extras: ModelRepositoryExtras,
    private val tokens: TokenStore,
    private val settings: SettingsRepository,
    private val engine: EngineManager,
    private val probe: NpuProbe,
    device: DeviceCapabilities
) : ViewModel() {
    private val specs: List<ModelSpec> = ModelCatalog.availableFor(device.profile())
    private val npuSpec = specs.firstOrNull { it.backend == BackendKind.NPU }
    private val local = MutableStateFlow(Local())

    private val statuses: Flow<List<Pair<ModelSpec, ModelStatus>>> =
        if (specs.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(specs.map { spec -> models.status(spec.id).map { spec to it } }) { it.toList() }
        }

    private val npuInstalled: Flow<Boolean> =
        npuSpec?.let { spec -> models.status(spec.id).map { it is ModelStatus.Installed }.distinctUntilChanged() }
            ?: flowOf(false)

    private val probeState: Flow<ProbeState> = combine(
        probe.running,
        npuInstalled.flatMapLatest { installed ->
            if (installed) probe.lastResult(requireNotNull(npuSpec).id) else flowOf(null)
        },
        local
    ) { running, stored, local ->
        ProbeState(running || (local.probeStarted && local.probeResult == null), stored ?: local.probeResult)
    }.distinctUntilChanged()

    private val importState = combine(extras.importRunning, models.importError, ::ImportState)

    val state: StateFlow<SetupUiState> = combine(
        combine(statuses, settings.settings, ::Pair),
        tokens.hasToken,
        importState,
        probeState,
        local
    ) { (statuses, settings), hasToken, import, probed, local ->
        buildState(statuses, settings, hasToken, import, probed, local)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SetupUiState())

    init {
        selectInstalledModel()
        testNpuAfterInstall()
        fallBackWhenNpuFails()
    }

    private fun buildState(
        statuses: List<Pair<ModelSpec, ModelStatus>>,
        settings: AppSettings,
        hasToken: Boolean,
        import: ImportState,
        probed: ProbeState,
        local: Local
    ): SetupUiState {
        val items = statuses.map { (spec, status) ->
            ModelItem(spec, status, spec.id == settings.activeModelId, extras.hasPartialDownload(spec.id))
        }
        val active = items.firstOrNull { it.active }
        val npuActive = active != null && active.spec.id == npuSpec?.id
        val npuFailed = probed.result is NpuProbeResult.Failed
        val fallbacks = if (npuActive && npuFailed) fallbackOrder() else emptyList()
        val npuBlocks = npuActive && (probed.running || npuFailed)
        return SetupUiState(
            loading = false,
            disclaimerAccepted = settings.disclaimerAccepted,
            wifiOnly = settings.wifiOnly,
            hasToken = hasToken,
            tokenProblem = local.tokenProblem,
            models = items,
            importRunning = import.running,
            importError = import.error,
            npu = NpuState(probed.running, probed.result, local.switchedTo, fallbacks),
            devImportAvailable = extras.devImportAvailable,
            canContinue = settings.disclaimerAccepted && active?.installed == true && !npuBlocks
        )
    }

    /** E2B on the CPU is the closest substitute for the NPU build, then the baseline model. */
    private fun fallbackOrder(): List<ModelSpec> = listOf(ModelCatalog.GEMMA4_E2B_CPU, ModelCatalog.GEMMA3_1B_CPU)
        .mapNotNull { id -> specs.firstOrNull { it.id == id } }

    /**
     * When what is installed changes, the selection should not stay on a missing model. A choice made
     * by the user is left alone, so that they can select a model first and then fetch it.
     */
    private fun selectInstalledModel() {
        viewModelScope.launch {
            statuses
                .map { all -> all.filter { it.second is ModelStatus.Installed }.map { it.first.id } }
                .distinctUntilChanged()
                .collect { installed ->
                    val activeId = settings.settings.first().activeModelId
                    if (models.installedFile(activeId) == null) installed.firstOrNull()?.let { engine.switchTo(it) }
                }
        }
    }

    private fun testNpuAfterInstall() {
        val spec = npuSpec ?: return
        viewModelScope.launch {
            npuInstalled.collect { installed ->
                if (!installed) {
                    local.update { it.copy(probeStarted = false, probeResult = null) }
                } else if (probe.lastResult(spec.id).first() == null && !probe.running.value) {
                    runSelfTest()
                }
            }
        }
    }

    private fun fallBackWhenNpuFails() {
        val spec = npuSpec ?: return
        viewModelScope.launch {
            combine(probeState, settings.settings.map { it.activeModelId }) { probed, activeId ->
                activeId == spec.id && !probed.running && probed.result is NpuProbeResult.Failed
            }.distinctUntilChanged().collect { failedWhileActive ->
                if (!failedWhileActive) return@collect
                val fallback = fallbackOrder().firstOrNull { models.installedFile(it.id) != null }
                    ?: return@collect
                engine.switchTo(fallback.id)
                local.update { it.copy(switchedTo = fallback) }
            }
        }
    }

    fun runSelfTest() {
        val spec = npuSpec ?: return
        val current = local.value
        if (current.probeStarted && current.probeResult == null) return
        local.update { it.copy(probeStarted = true, probeResult = null, switchedTo = null) }
        viewModelScope.launch {
            val result = try {
                probe.run(spec.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NpuProbeResult.Failed(e.message ?: e.javaClass.simpleName)
            }
            local.update { it.copy(probeResult = result) }
        }
    }

    fun acceptDisclaimer(accepted: Boolean) = updateSettings { it.copy(disclaimerAccepted = accepted) }

    /** Queued downloads keep their network constraint, so they are queued again. Partial files are kept. */
    fun setWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            settings.update { it.copy(wifiOnly = wifiOnly) }
            specs.filter { models.status(it.id).value is ModelStatus.Downloading }.forEach {
                models.cancelDownload(it.id)
                models.startDownload(it.id)
            }
        }
    }

    /** Clears [token] once it has been handled. */
    fun saveToken(token: CharArray) {
        val clean = normaliseToken(token)
        token.fill('\u0000')
        if (clean == null) {
            local.update { it.copy(tokenProblem = TokenProblem.INVALID) }
            return
        }
        viewModelScope.launch {
            val problem = try {
                tokens.save(clean)
                // Errors caused by the previous token (or by having none) no longer apply.
                clearTokenErrors()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TokenProblem.SAVE_FAILED
            } finally {
                clean.fill('\u0000')
            }
            local.update { it.copy(tokenProblem = problem) }
        }
    }

    private fun clearTokenErrors() {
        specs.filter { it.gated }.forEach { spec ->
            val error = (models.status(spec.id).value as? ModelStatus.Error)?.error
            if (error == ModelError.BAD_TOKEN || error == ModelError.LICENCE_NOT_ACCEPTED) {
                extras.dismissError(spec.id)
            }
        }
    }

    fun deleteToken() {
        viewModelScope.launch { tokens.clear() }
    }

    fun download(modelId: String) = models.startDownload(modelId)

    fun cancelDownload(modelId: String) = models.cancelDownload(modelId)

    fun importFile(uri: Uri) {
        extras.dismissError(null)
        models.startImport(uri)
    }

    fun cancelImport() = extras.cancelImport()

    fun scanDevImportFolder() = extras.scanDevImportFolder()

    fun dismissError(modelId: String?) = extras.dismissError(modelId)

    fun use(modelId: String) {
        local.update { it.copy(switchedTo = null) }
        viewModelScope.launch { engine.switchTo(modelId) }
    }

    fun delete(modelId: String) {
        viewModelScope.launch {
            // The engine may hold the file open.
            engine.unload()
            models.delete(modelId)
        }
    }

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settings.update(transform) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SetupViewModel(
                    models = container.models,
                    extras = container.models as? ModelRepositoryExtras ?: ModelRepositoryExtras.None,
                    tokens = container.tokens,
                    settings = container.settings,
                    engine = container.engineManager,
                    probe = container.npuProbe,
                    device = container.device
                )
            }
        }
    }
}
