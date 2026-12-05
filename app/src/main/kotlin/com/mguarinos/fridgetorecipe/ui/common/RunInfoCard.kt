package com.mguarinos.fridgetorecipe.ui.common

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelSpec

private fun parameters(spec: ModelSpec) = if (spec.family == "gemma3") "1B" else "E2B (≈2B)"

/**
 * Which model is answering, where it runs and how fast. [stats] is null while the first call is
 * still running; the model's fixed facts are shown from the start.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RunInfoCard(modelId: String, stats: GenerationStats?, modifier: Modifier = Modifier) {
    val spec = ModelCatalog.all.firstOrNull { it.id == (stats?.modelId ?: modelId) } ?: return
    val backend = stats?.backend ?: spec.backend
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = if (backend == BackendKind.NPU) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        backend.name,
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Text(
                    stringResource(spec.displayNameRes),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall
                )
            }
            Text(
                stringResource(
                    R.string.common_model_facts,
                    parameters(spec),
                    Formatter.formatShortFileSize(LocalContext.current, spec.sizeBytes)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (stats == null) return@Column
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Metric(R.string.common_decode, stats.decodeTokensPerSecond?.let { "%.1f tok/s".format(it) })
                Metric(R.string.common_prefill, stats.prefillTokensPerSecond?.let { "%.0f tok/s".format(it) })
                Metric(R.string.common_first_text, stats.timeToFirstChunkMs?.let { "%.2f s".format(it / 1000.0) })
                Metric(R.string.common_total, "%.1f s".format(stats.totalTimeMs / 1000.0))
                Metric(R.string.common_tokens, "${stats.prefillTokens ?: "–"} → ${stats.decodeTokens ?: "–"}")
                Metric(R.string.common_memory, stats.peakMemoryBytes?.let { "${it / (1024 * 1024)} MiB" })
            }
            ContextBar(stats.contextTokens, stats.maxContextTokens)
        }
    }
}

@Composable
private fun Metric(label: Int, value: String?) {
    Column {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value ?: "–", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ContextBar(used: Int?, size: Int?) {
    Text(
        stringResource(R.string.common_context, used?.toString() ?: "–", size?.toString() ?: "–"),
        style = MaterialTheme.typography.labelMedium
    )
    if (used != null && size != null) {
        LinearProgressIndicator(progress = { (used.toFloat() / size).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
    }
}
