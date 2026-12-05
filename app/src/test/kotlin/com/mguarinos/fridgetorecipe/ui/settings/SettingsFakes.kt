package com.mguarinos.fridgetorecipe.ui.settings

import android.net.Uri
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.llm.DeviceCapabilities
import com.mguarinos.fridgetorecipe.llm.DeviceProfile
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.llm.LlmEngine
import com.mguarinos.fridgetorecipe.llm.NpuProbe
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelStatus
import com.mguarinos.fridgetorecipe.model.TokenStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Everything the settings view model talks to, with a shared log to check the order of calls. */
class SettingsFakes(private val npuPhone: Boolean = true) {
    val log = mutableListOf<String>()

    val settings = FakeSettings()

    inner class FakeSettings : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings(staples = ENGLISH_STAPLES))
        override suspend fun update(transform: (AppSettings) -> AppSettings) = settings.update(transform)
    }
    val current: AppSettings get() = settings.settings.value

    val models = FakeModels()

    inner class FakeModels : ModelRepository {
        private val statuses = ModelCatalog.all.associate {
            it.id to MutableStateFlow<ModelStatus>(ModelStatus.NotInstalled)
        }
        var failDelete = false
        override fun status(modelId: String): MutableStateFlow<ModelStatus> = statuses.getValue(modelId)
        override val importError = MutableStateFlow<ModelError?>(null)
        override fun startDownload(modelId: String) {
            log += "download $modelId"
        }
        override fun cancelDownload(modelId: String) {
            log += "cancel $modelId"
        }
        override fun startImport(uri: Uri) {
            log += "import $uri"
        }
        override fun installedFile(modelId: String) = (status(modelId).value as? ModelStatus.Installed)?.file
        override suspend fun delete(modelId: String) {
            if (failDelete) throw IOException("busy")
            log += "delete $modelId"
            status(modelId).value = ModelStatus.NotInstalled
        }
    }

    fun install(vararg ids: String) = ids.forEach { models.status(it).value = ModelStatus.Installed(File(it)) }

    val tokens = FakeTokens()

    inner class FakeTokens : TokenStore {
        override val hasToken = MutableStateFlow(false)
        override suspend fun save(token: CharArray) {
            hasToken.value = true
        }
        override suspend fun read(): CharArray? = null
        override suspend fun clear() {
            log += "clear token"
            hasToken.value = false
        }
    }

    val engines = FakeEngines()

    inner class FakeEngines : EngineManager {
        override val state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override suspend fun ensureLoaded(): LlmEngine = error("Not used")
        override suspend fun switchTo(modelId: String) {
            log += "switch $modelId"
            settings.update { it.copy(activeModelId = modelId) }
        }
        override suspend fun unload() {
            log += "unload"
        }
    }

    val probe = FakeProbe()

    inner class FakeProbe : NpuProbe {
        override val running = MutableStateFlow(false)
        val stored = MutableStateFlow<NpuProbeResult?>(null)
        var next: NpuProbeResult = NpuProbeResult.Passed
        override fun lastResult(modelId: String) = stored.map { it }
        override suspend fun run(modelId: String): NpuProbeResult {
            log += "probe $modelId"
            stored.value = next
            return next
        }
    }

    val device = FakeDevice()

    inner class FakeDevice : DeviceCapabilities {
        override fun profile() = DeviceProfile("Google", "Tensor", "Google_Tensor_G5".takeIf { npuPhone }, 16L shl 30)
        override fun freeStorageBytes() = 10_000_000_000L
    }

    val locales = FakeLocales()

    inner class FakeLocales : AppLocales {
        var applied: AppLanguage? = null
        override fun current() = applied
        override fun apply(language: AppLanguage) {
            log += "apply ${language.tag}"
            applied = language
        }
    }

    val staples = DefaultStaples {
        when (it) {
            AppLanguage.EN -> ENGLISH_STAPLES
            AppLanguage.FR -> FRENCH_STAPLES
            AppLanguage.ES -> listOf("sal")
        }
    }

    fun viewModel(dispatcher: CoroutineDispatcher) = SettingsViewModel(
        settingsRepository = settings,
        modelRepository = models,
        tokenStore = tokens,
        engineManager = engines,
        npuProbe = probe,
        device = device,
        locales = locales,
        defaultStaples = staples,
        ioDispatcher = dispatcher
    )

    companion object {
        val ENGLISH_STAPLES = listOf("salt", "water")
        val FRENCH_STAPLES = listOf("sel", "eau")
    }
}
