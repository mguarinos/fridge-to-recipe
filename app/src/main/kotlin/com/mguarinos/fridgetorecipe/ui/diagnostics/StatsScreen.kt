package com.mguarinos.fridgetorecipe.ui.diagnostics

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.RunRecord
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

@Composable
fun StatsScreen(vm: StatsViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = { DiagnosticsTopBar(R.string.title_stats, onBack) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        val message = Modifier.padding(padding).padding(16.dp)
        when {
            state.loading -> CircularProgressIndicator(message)

            state.runs.isEmpty() -> Text(stringResource(R.string.diag_stats_empty), message)

            else -> LazyColumn(
                Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "actions") { StatsActions(vm::export, snackbar, onClear = { confirmClear = true }) }
                item(key = "averages") { SectionTitle(stringResource(R.string.diag_stats_averages)) }
                items(state.summaries, key = { "summary-${it.modelId}-${it.backend}" }) { SummaryCard(it) }
                item(key = "history") { SectionTitle(stringResource(R.string.diag_stats_history)) }
                items(state.runs, key = { "run-${it.id}" }) { RunCard(it) }
            }
        }
    }

    if (confirmClear) {
        ClearDialog(
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                vm.clear()
            }
        )
    }
}

@Composable
private fun StatsActions(export: () -> CsvExport, snackbar: SnackbarHostState, onClear: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.title_stats)
    val copied = stringResource(R.string.diag_stats_copied)
    val copiedTruncated = stringResource(R.string.diag_stats_copied_truncated, StatsViewModel.MAX_EXPORT_ROWS)
    val sharedTruncated = stringResource(R.string.diag_stats_shared_truncated, StatsViewModel.MAX_EXPORT_ROWS)
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val csv = export()
                copyToClipboard(context, title, csv.text)
                scope.launch { snackbar.showSnackbar(if (csv.truncated) copiedTruncated else copied) }
            }) { Text(stringResource(R.string.diag_stats_copy)) }
            OutlinedButton(onClick = {
                val csv = export()
                shareText(context, title, csv.text)
                if (csv.truncated) scope.launch { snackbar.showSnackbar(sharedTruncated) }
            }) { Text(stringResource(R.string.diag_stats_share)) }
        }
        TextButton(onClick = onClear) { Text(stringResource(R.string.diag_stats_clear)) }
    }
}

@Composable
private fun ClearDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.diag_stats_clear_title)) },
        text = { Text(stringResource(R.string.diag_stats_clear_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.diag_stats_clear_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.diag_cancel)) } }
    )
}

@Composable
private fun SummaryCard(summary: RunSummary) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.diag_stats_group, modelName(summary.modelId), backendName(summary.backend)),
                style = MaterialTheme.typography.titleSmall
            )
            Text(stringResource(R.string.diag_stats_run_count, summary.runs))
            MetricRow(R.string.diag_metric_load, milliseconds(summary.engineLoadMs))
            MetricRow(R.string.diag_metric_first_chunk, milliseconds(summary.timeToFirstChunkMs))
            MetricRow(R.string.diag_metric_native_ttft, seconds(summary.nativeTimeToFirstTokenSeconds))
            MetricRow(R.string.diag_metric_total, milliseconds(summary.totalTimeMs))
            MetricRow(R.string.diag_metric_prefill_speed, perSecond(summary.prefillTokensPerSecond))
            MetricRow(R.string.diag_metric_decode_speed, perSecond(summary.decodeTokensPerSecond))
            MetricRow(R.string.diag_metric_chunks_per_second, perSecond(summary.chunksPerSecond))
            MetricRow(R.string.diag_metric_peak_memory, megabytes(summary.peakMemoryBytes))
        }
    }
}

@Composable
private fun RunCard(run: RunRecord) {
    var expanded by rememberSaveable(run.id) { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val time = remember(run.createdAt, locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
            .format(run.createdAt)
    }
    val source = stringResource(
        when (run.source) {
            RunSource.RECIPES -> R.string.diag_source_recipes
            RunSource.DIAGNOSTICS -> R.string.diag_source_diagnostics
            RunSource.EVALUATION -> R.string.diag_source_evaluation
            RunSource.CHAT -> R.string.diag_source_chat
        }
    )
    Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.diag_stats_group, time, source), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(
                    R.string.diag_stats_group,
                    modelName(run.stats.modelId),
                    backendName(run.stats.backend)
                )
            )
            if (expanded) {
                GenerationStatsRows(run.stats)
            } else {
                MetricRow(R.string.diag_metric_total, milliseconds(run.stats.totalTimeMs))
            }
            Text(
                stringResource(if (expanded) R.string.diag_stats_hide else R.string.diag_stats_show),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun shareText(context: Context, subject: String, text: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, subject))
}
