package com.mguarinos.fridgetorecipe.llm

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.PowerManager

/** Device readings taken around a model call. Each returns null when the device doesn't report it. */
internal interface SystemMonitor {
    fun processPssBytes(): Long?
    fun thermalStatus(): Int?
    fun batteryTemperatureCelsius(): Double?
    fun availableMemoryBytes(): Long
}

internal class AndroidSystemMonitor(private val context: Context) : SystemMonitor {
    override fun processPssBytes(): Long? =
        runCatching { Debug.getPss() }.getOrNull()?.takeIf { it > 0 }?.let { it * BYTES_PER_KIB }

    override fun thermalStatus(): Int? =
        runCatching { context.getSystemService(PowerManager::class.java)?.currentThermalStatus }.getOrNull()

    override fun batteryTemperatureCelsius(): Double? {
        // ACTION_BATTERY_CHANGED is sticky, so a null receiver just reads the last value.
        val battery: Intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return null
        if (!battery.hasExtra(BatteryManager.EXTRA_TEMPERATURE)) return null
        return battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0).takeIf { it > 0 }?.let { it / 10.0 }
    }

    override fun availableMemoryBytes(): Long {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        return info.availMem
    }

    private companion object {
        const val BYTES_PER_KIB = 1024L
    }
}
