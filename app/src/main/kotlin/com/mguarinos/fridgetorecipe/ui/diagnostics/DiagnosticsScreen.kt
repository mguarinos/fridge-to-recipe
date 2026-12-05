package com.mguarinos.fridgetorecipe.ui.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import kotlinx.coroutines.launch

@Composable
fun DiagnosticsScreen(vm: DiagnosticsViewModel, onOpenStats: () -> Unit, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.diag_report_copied)
    val reportLabel = stringResource(R.string.title_diagnostics)
    val fallbackPrompt = stringResource(R.string.diag_default_prompt)
    val errorText = state.error?.let { errorText(it) }

    Scaffold(
        topBar = { DiagnosticsTopBar(R.string.title_diagnostics, onBack) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(onClick = onOpenStats, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.title_stats))
            }
            ModelPicker(state, vm::select)
            OutlinedTextField(
                value = state.prompt,
                onValueChange = vm::setPrompt,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.diag_prompt_label)) },
                placeholder = { Text(fallbackPrompt) },
                minLines = 2,
                maxLines = 8
            )
            RunControls(state, onRun = { vm.run(fallbackPrompt) }, onCancel = vm::cancel)
            errorText?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            ComparisonSection(state, onCompare = { vm.compare(fallbackPrompt) })

            SectionTitle(stringResource(R.string.diag_output_title))
            if (state.output.isEmpty()) {
                Text(stringResource(R.string.diag_output_empty))
            } else {
                SelectionContainer { Text(state.output, fontFamily = FontFamily.Monospace) }
            }

            SectionTitle(stringResource(R.string.diag_metrics_title))
            MetricRow(R.string.diag_engine, engineText(state.engine))
            val stats = state.stats
            if (stats == null) {
                Text(stringResource(R.string.diag_metrics_empty))
            } else {
                GenerationStatsRows(stats)
            }

            NpuSection(state, vm::runSelfTest)

            SectionTitle(stringResource(R.string.diag_device_title))
            MetricRow(R.string.diag_device_soc, "${state.device.socManufacturer} ${state.device.socModel}")
            MetricRow(
                R.string.diag_device_npu,
                state.device.npuVariant ?: stringResource(R.string.diag_device_npu_none)
            )
            MetricRow(R.string.diag_device_ram, megabytes(state.device.totalRamBytes))

            OutlinedButton(
                onClick = {
                    copyToClipboard(context, reportLabel, diagnosticsReport(state, errorText))
                    scope.launch { snackbar.showSnackbar(copied) }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.diag_copy_report)) }
        }
    }
}

@Composable
private fun RunControls(state: DiagnosticsUiState, onRun: () -> Unit, onCancel: () -> Unit) {
    val running = state.phase != DiagnosticsPhase.IDLE
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onRun, enabled = state.canRun) { Text(stringResource(R.string.diag_run)) }
        if (running) {
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.diag_cancel)) }
        }
    }
    if (running) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            if (state.phase == DiagnosticsPhase.LOADING) {
                stringResource(R.string.diag_loading)
            } else {
                stringResource(R.string.diag_generating, state.chunks)
            }
        )
    }
}

@Composable
private fun ModelPicker(state: DiagnosticsUiState, onSelect: (String) -> Unit) {
    SectionTitle(stringResource(R.string.diag_model_title))
    if (state.installed.isEmpty()) {
        Text(stringResource(R.string.diag_no_models))
        return
    }
    Column(Modifier.selectableGroup()) {
        state.installed.forEach { spec ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = spec.id == state.selectedId,
                        enabled = state.phase == DiagnosticsPhase.IDLE,
                        role = Role.RadioButton,
                        onClick = { onSelect(spec.id) }
                    ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = spec.id == state.selectedId, onClick = null)
                Column {
                    Text(stringResource(spec.displayNameRes))
                    Text(
                        stringResource(R.string.diag_model_backend, backendName(spec.backend)),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun NpuSection(state: DiagnosticsUiState, onRun: (String) -> Unit) {
    SectionTitle(stringResource(R.string.diag_npu_title))
    if (state.npu.isEmpty()) {
        Text(stringResource(R.string.diag_npu_no_model))
        return
    }
    state.npu.forEach { row ->
        Text(modelName(row.spec.id))
        Text(
            when (val result = row.result) {
                null -> stringResource(R.string.diag_npu_not_run)
                NpuProbeResult.NotApplicable -> stringResource(R.string.diag_npu_not_applicable)
                NpuProbeResult.Passed -> stringResource(R.string.diag_npu_passed)
                is NpuProbeResult.Failed -> stringResource(R.string.diag_npu_failed, result.message)
            }
        )
        OutlinedButton(
            onClick = { onRun(row.spec.id) },
            enabled = !state.selfTestRunning &&
                state.phase == DiagnosticsPhase.IDLE &&
                row.result != NpuProbeResult.NotApplicable
        ) { Text(stringResource(R.string.diag_npu_run)) }
    }
    if (state.selfTestRunning) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(stringResource(R.string.diag_npu_running))
    }
}

@Composable
private fun errorText(error: DiagnosticsError): String = when (error) {
    is DiagnosticsError.Known -> stringResource(error.messageRes)
    is DiagnosticsError.Runtime -> stringResource(R.string.diag_error_runtime, error.message)
}

@Composable
private fun engineText(engine: EngineState): String = when (engine) {
    EngineState.Unloaded -> stringResource(R.string.diag_engine_unloaded)
    is EngineState.Loading -> stringResource(R.string.diag_engine_loading, engine.modelId)
    is EngineState.Ready -> stringResource(R.string.diag_engine_ready, engine.modelId, backendName(engine.backend))
    is EngineState.Failed -> stringResource(R.string.diag_engine_failed, engine.modelId)
}
