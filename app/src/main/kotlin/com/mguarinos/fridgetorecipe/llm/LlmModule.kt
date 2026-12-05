package com.mguarinos.fridgetorecipe.llm

import android.content.Context
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.model.ModelRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

fun createDeviceCapabilities(context: Context): DeviceCapabilities =
    AndroidDeviceCapabilities(context.applicationContext)

internal fun createEngineManager(
    context: Context,
    settings: SettingsRepository,
    models: ModelRepository,
    device: DeviceCapabilities
): DefaultEngineManager {
    val app = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val monitor = AndroidSystemMonitor(app)
    val runtime = LiteRtRuntime(app.applicationInfo.nativeLibraryDir.orEmpty(), File(app.cacheDir, "litertlm"))
    val engine = LiteRtLmEngine(runtime, monitor)
    val selfTest = NpuSelfTest(
        store = DataStoreNpuResultStore(app),
        keyOf = { npuResultKey(it) },
        newEngine = { LiteRtLmEngine(runtime, monitor) },
        messages = ResourceNpuMessages(app),
        scope = scope
    )
    return DefaultEngineManager(
        engine = engine,
        isEngineBusy = { engine.isBusy },
        settings = settings,
        models = models,
        device = device,
        availableMemoryBytes = monitor::availableMemoryBytes,
        selfTest = selfTest,
        scope = scope
    ).also(app::registerComponentCallbacks)
}

/** The probe shares the manager's engine. */
internal fun createNpuProbe(context: Context, manager: DefaultEngineManager, models: ModelRepository): NpuProbe {
    val app = context.applicationContext
    return DefaultNpuProbe(
        manager = manager,
        models = models,
        messages = object : NpuRequestMessages {
            override fun notInstalled() = app.getString(R.string.diag_error_not_installed)
            override fun notEnoughMemory() = app.getString(R.string.diag_error_memory)
        }
    )
}
