package com.mguarinos.fridgetorecipe.ui.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.model.ModelCatalog

/** The same prompt on every installed model, with each one's speed and answer. */
@Composable
internal fun ComparisonSection(state: DiagnosticsUiState, onCompare: () -> Unit) {
    FilledTonalButton(onClick = onCompare, enabled = state.canCompare, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.diag_compare))
    }
    if (state.installed.size < 2) {
        Text(stringResource(R.string.diag_compare_needs_two), style = MaterialTheme.typography.bodySmall)
    }
    state.comparison.forEach { row -> ComparisonCard(row) }
}

@Composable
private fun ComparisonCard(row: ComparisonRow) {
    var showAnswer by rememberSaveable(row.spec.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(row.spec.displayNameRes), style = MaterialTheme.typography.titleSmall)
            val stats = row.stats
            // A fallback must not pass for the model that was asked for.
            if (stats != null && stats.modelId != row.spec.id) {
                val used = ModelCatalog.all.firstOrNull { it.id == stats.modelId }
                Text(
                    stringResource(
                        R.string.diag_compare_fallback,
                        used?.let { stringResource(it.displayNameRes) } ?: stats.modelId
                    ),
                    color = MaterialTheme.colorScheme.error
                )
            }
            row.error?.let {
                val message = when (it) {
                    is DiagnosticsError.Known -> stringResource(it.messageRes)
                    is DiagnosticsError.Runtime -> stringResource(R.string.diag_error_runtime, it.message)
                }
                Text(message, color = MaterialTheme.colorScheme.error)
            }
            if (!row.done) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (stats != null) {
                val unknown = "–"
                Text(
                    stringResource(
                        R.string.diag_compare_speed,
                        stats.prefillTokensPerSecond?.let { "%.1f".format(it) } ?: unknown,
                        stats.decodeTokensPerSecond?.let { "%.1f".format(it) } ?: unknown
                    )
                )
                Text(
                    stringResource(
                        R.string.diag_compare_time,
                        stats.engineLoadMs?.let { "%.1f".format(it / 1000.0) } ?: unknown,
                        stats.timeToFirstChunkMs?.let { "%.1f".format(it / 1000.0) } ?: unknown,
                        "%.1f".format(stats.totalTimeMs / 1000.0)
                    )
                )
                Text(
                    stringResource(
                        R.string.diag_compare_memory,
                        stats.decodeTokens?.toString() ?: unknown,
                        stats.peakMemoryBytes?.let { (it / (1024 * 1024)).toString() } ?: unknown
                    )
                )
            }
            if (row.output.isNotEmpty()) {
                TextButton(onClick = { showAnswer = !showAnswer }) {
                    Text(stringResource(if (showAnswer) R.string.diag_compare_hide else R.string.diag_compare_show))
                }
                if (showAnswer) {
                    SelectionContainer {
                        Text(row.output, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}
