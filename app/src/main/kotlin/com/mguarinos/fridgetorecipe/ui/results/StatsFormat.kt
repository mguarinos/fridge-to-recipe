package com.mguarinos.fridgetorecipe.ui.results

import androidx.annotation.StringRes
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import java.text.NumberFormat
import java.util.Locale

/** A statistic's value, independent of resources so that it can be unit tested. */
sealed interface StatValue {
    /** The runtime or device did not report it. Never replaced by an estimate. */
    data object Unavailable : StatValue
    data class Plain(val text: String) : StatValue
    data class Resource(@StringRes val id: Int) : StatValue

    /** [number] inserted into a unit pattern such as "%1$s ms". */
    data class Measure(@StringRes val pattern: Int, val number: String) : StatValue
}

data class StatRow(@StringRes val label: Int, val value: StatValue)

private const val BYTES_PER_MIB = 1024.0 * 1024.0

/** Every field of [GenerationStats], in display order. */
fun statRows(stats: GenerationStats, modelName: StatValue, locale: Locale): List<StatRow> {
    val integer = NumberFormat.getIntegerInstance(locale)

    fun decimal(value: Double, digits: Int): String {
        val format = NumberFormat.getNumberInstance(locale)
        format.minimumFractionDigits = digits
        format.maximumFractionDigits = digits
        return format.format(value)
    }

    fun count(value: Int?) = value?.let { StatValue.Plain(integer.format(it)) } ?: StatValue.Unavailable

    fun millis(value: Long?) =
        value?.let { StatValue.Measure(R.string.recipes_unit_ms, integer.format(it)) } ?: StatValue.Unavailable

    fun measure(@StringRes pattern: Int, value: Double?, digits: Int) =
        value?.let { StatValue.Measure(pattern, decimal(it, digits)) } ?: StatValue.Unavailable

    val backend = when (stats.backend) {
        BackendKind.CPU -> R.string.recipes_backend_cpu
        BackendKind.NPU -> R.string.recipes_backend_npu
    }
    val start = if (stats.coldStart) R.string.recipes_start_cold else R.string.recipes_start_warm

    return listOf(
        StatRow(R.string.recipes_stat_model, modelName),
        StatRow(R.string.recipes_stat_backend, StatValue.Resource(backend)),
        StatRow(R.string.recipes_stat_start, StatValue.Resource(start)),
        StatRow(R.string.recipes_stat_load, millis(stats.engineLoadMs)),
        StatRow(R.string.recipes_stat_native_init, measure(R.string.recipes_unit_s, stats.nativeInitSeconds, 2)),
        StatRow(R.string.recipes_stat_prefill_tokens, count(stats.prefillTokens)),
        StatRow(
            R.string.recipes_stat_prefill_speed,
            measure(R.string.recipes_unit_tokens_per_s, stats.prefillTokensPerSecond, 1)
        ),
        StatRow(R.string.recipes_stat_decode_tokens, count(stats.decodeTokens)),
        StatRow(
            R.string.recipes_stat_decode_speed,
            measure(R.string.recipes_unit_tokens_per_s, stats.decodeTokensPerSecond, 1)
        ),
        StatRow(
            R.string.recipes_stat_native_ttft,
            measure(R.string.recipes_unit_s, stats.nativeTimeToFirstTokenSeconds, 2)
        ),
        StatRow(R.string.recipes_stat_wall_ttft, millis(stats.timeToFirstChunkMs)),
        StatRow(R.string.recipes_stat_total, millis(stats.totalTimeMs)),
        StatRow(R.string.recipes_stat_chunks, count(stats.chunkCount)),
        StatRow(R.string.recipes_stat_chars, count(stats.outputChars)),
        StatRow(R.string.recipes_stat_context, count(stats.contextTokens)),
        StatRow(
            R.string.recipes_stat_memory,
            measure(R.string.recipes_unit_mib, stats.peakMemoryBytes?.let { it / BYTES_PER_MIB }, 0)
        ),
        StatRow(R.string.recipes_stat_thermal_start, thermal(stats.thermalStatusStart)),
        StatRow(R.string.recipes_stat_thermal_end, thermal(stats.thermalStatusEnd)),
        StatRow(
            R.string.recipes_stat_battery,
            measure(R.string.recipes_unit_celsius, stats.batteryTemperatureCelsius, 1)
        )
    )
}

/** Indexed by the PowerManager.THERMAL_STATUS_* values. */
private val thermalNames = listOf(
    R.string.recipes_thermal_none,
    R.string.recipes_thermal_light,
    R.string.recipes_thermal_moderate,
    R.string.recipes_thermal_severe,
    R.string.recipes_thermal_critical,
    R.string.recipes_thermal_emergency,
    R.string.recipes_thermal_shutdown
)

private fun thermal(status: Int?): StatValue = when (status) {
    null -> StatValue.Unavailable
    in thermalNames.indices -> StatValue.Resource(thermalNames[status])
    else -> StatValue.Plain(status.toString())
}
