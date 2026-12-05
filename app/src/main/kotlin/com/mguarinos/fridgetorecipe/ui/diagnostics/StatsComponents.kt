package com.mguarinos.fridgetorecipe.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.model.ModelCatalog

private const val BYTES_PER_MIB = 1024.0 * 1024.0

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiagnosticsTopBar(@StringRes title: Int, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(title)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.diag_back))
            }
        }
    )
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

/** A labelled value; null is shown as unavailable and never estimated. */
@Composable
internal fun MetricRow(@StringRes label: Int, value: String?) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(
            value ?: stringResource(R.string.diag_unavailable),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
internal fun modelName(modelId: String): String =
    ModelCatalog.all.firstOrNull { it.id == modelId }?.let { stringResource(it.displayNameRes) } ?: modelId

@Composable
internal fun backendName(backend: BackendKind): String = stringResource(
    when (backend) {
        BackendKind.CPU -> R.string.diag_backend_cpu
        BackendKind.NPU -> R.string.diag_backend_npu
    }
)

@Composable
internal fun milliseconds(value: Number?): String? =
    value?.let { stringResource(R.string.diag_value_ms, it.toDouble()) }

@Composable
internal fun seconds(value: Double?): String? = value?.let { stringResource(R.string.diag_value_seconds, it) }

@Composable
internal fun perSecond(value: Double?): String? = value?.let { stringResource(R.string.diag_value_per_second, it) }

@Composable
internal fun megabytes(bytes: Number?): String? =
    bytes?.let { stringResource(R.string.diag_value_megabytes, it.toDouble() / BYTES_PER_MIB) }

@Composable
private fun celsius(value: Double?): String? = value?.let { stringResource(R.string.diag_value_celsius, it) }

@Composable
private fun count(value: Int?): String? = value?.let { stringResource(R.string.diag_value_count, it) }

private val THERMAL_NAMES = listOf(
    R.string.diag_thermal_none,
    R.string.diag_thermal_light,
    R.string.diag_thermal_moderate,
    R.string.diag_thermal_severe,
    R.string.diag_thermal_critical,
    R.string.diag_thermal_emergency,
    R.string.diag_thermal_shutdown
)

@Composable
private fun thermal(status: Int?): String? {
    if (status == null) return null
    val name = THERMAL_NAMES.getOrNull(status) ?: return count(status)
    return stringResource(name)
}

@Composable
internal fun GenerationStatsRows(stats: GenerationStats) {
    MetricRow(R.string.diag_metric_model, stats.modelId)
    MetricRow(R.string.diag_metric_backend, backendName(stats.backend))
    MetricRow(
        R.string.diag_metric_start,
        stringResource(if (stats.coldStart) R.string.diag_start_cold else R.string.diag_start_warm)
    )
    MetricRow(R.string.diag_metric_load, milliseconds(stats.engineLoadMs))
    MetricRow(R.string.diag_metric_native_init, seconds(stats.nativeInitSeconds))
    MetricRow(R.string.diag_metric_first_chunk, milliseconds(stats.timeToFirstChunkMs))
    MetricRow(R.string.diag_metric_native_ttft, seconds(stats.nativeTimeToFirstTokenSeconds))
    MetricRow(R.string.diag_metric_total, milliseconds(stats.totalTimeMs))
    MetricRow(R.string.diag_metric_chunks, count(stats.chunkCount))
    MetricRow(R.string.diag_metric_chunks_per_second, perSecond(chunksPerSecond(stats)))
    MetricRow(R.string.diag_metric_characters, count(stats.outputChars))
    MetricRow(R.string.diag_metric_prefill_tokens, count(stats.prefillTokens))
    MetricRow(R.string.diag_metric_prefill_speed, perSecond(stats.prefillTokensPerSecond))
    MetricRow(R.string.diag_metric_decode_tokens, count(stats.decodeTokens))
    MetricRow(R.string.diag_metric_decode_speed, perSecond(stats.decodeTokensPerSecond))
    MetricRow(R.string.diag_metric_context_tokens, count(stats.contextTokens))
    MetricRow(R.string.diag_metric_peak_memory, megabytes(stats.peakMemoryBytes))
    MetricRow(R.string.diag_metric_thermal_start, thermal(stats.thermalStatusStart))
    MetricRow(R.string.diag_metric_thermal_end, thermal(stats.thermalStatusEnd))
    MetricRow(R.string.diag_metric_battery, celsius(stats.batteryTemperatureCelsius))
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
}
