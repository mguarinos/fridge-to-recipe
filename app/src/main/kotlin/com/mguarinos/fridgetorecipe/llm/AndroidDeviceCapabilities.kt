package com.mguarinos.fridgetorecipe.llm

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log

/** A chip for which a chip-specific NPU model build exists. */
internal data class NpuChip(val socManufacturer: String, val socModel: String, val variant: String)

/** Only Tensor G5 is in scope for v1; add rows here for further chips. */
internal val SUPPORTED_NPU_CHIPS = listOf(NpuChip("Google", "Tensor G5", "Google_Tensor_G5"))

internal fun npuVariantFor(socManufacturer: String, socModel: String): String? = SUPPORTED_NPU_CHIPS
    .firstOrNull {
        it.socManufacturer.equals(socManufacturer.trim(), ignoreCase = true) &&
            it.socModel.equals(socModel.trim(), ignoreCase = true)
    }
    ?.variant

internal class AndroidDeviceCapabilities(private val context: Context) : DeviceCapabilities {
    private val cached by lazy {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val manufacturer = Build.SOC_MANUFACTURER
        val model = Build.SOC_MODEL
        DeviceProfile(manufacturer, model, npuVariantFor(manufacturer, model), memory.totalMem).also {
            Log.i(TAG, "SoC manufacturer='$manufacturer' model='$model' npu=${it.npuVariant} ram=${it.totalRamBytes}")
        }
    }

    override fun profile(): DeviceProfile = cached

    // Space the system could free from other apps' caches is not counted, which errs on the safe side.
    @SuppressLint("UsableSpace")
    override fun freeStorageBytes(): Long = context.filesDir.usableSpace

    private companion object {
        const val TAG = "DeviceCapabilities"
    }
}
