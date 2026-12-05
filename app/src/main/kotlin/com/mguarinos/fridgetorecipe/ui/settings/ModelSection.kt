package com.mguarinos.fridgetorecipe.ui.settings

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelStatus

internal class ModelActions(
    val select: (String) -> Unit,
    val download: (String) -> Unit,
    val cancel: (String) -> Unit,
    val delete: (String) -> Unit,
    val deleteToken: () -> Unit,
    val runNpuTest: (String) -> Unit,
    val openSetup: () -> Unit,
    val importFile: () -> Unit
)

@Composable
internal fun ModelSection(state: SettingsUiState, actions: ModelActions) {
    SectionHeader(stringResource(R.string.settings_section_model))
    state.models.forEach { row -> ModelCard(row, state, actions) }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.settings_storage, size(state.storageUsedBytes), size(state.storageFreeBytes)),
            style = MaterialTheme.typography.bodyMedium
        )
        state.importError?.let {
            Text(stringResource(errorText(it)), color = MaterialTheme.colorScheme.error)
        }
    }
    LinkRow(stringResource(R.string.settings_import), actions.importFile)
    LinkRow(stringResource(R.string.settings_open_setup), actions.openSetup)
}

@Composable
private fun ModelCard(row: ModelRow, state: SettingsUiState, actions: ModelActions) {
    val spec = row.spec
    val inUse = row.active && row.installed
    val canSelect = row.installed && row.supported && !row.npuFailed && !state.busy
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("model-${spec.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (inUse) colors.primaryContainer else colors.surfaceContainerLow
        ),
        border = if (inUse) BorderStroke(2.dp, colors.primary) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (inUse) InUseBadge()
            Text(stringResource(spec.displayNameRes), style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(
                    stringResource(
                        if (spec.backend == BackendKind.NPU) {
                            R.string.settings_backend_npu
                        } else {
                            R.string.settings_backend_cpu
                        }
                    ),
                    stringResource(R.string.settings_experimental).takeIf { spec.experimental },
                    size(spec.sizeBytes)
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium
            )
            if (!row.installed) StatusLine(row.status)
            if (!row.supported) Text(stringResource(R.string.settings_unsupported))
            if (row.active && !row.installed) {
                Text(stringResource(R.string.settings_active_missing), color = colors.error)
            }
            if (row.isNpu && row.supported) NpuStatus(row, state, actions)
            if (row.installed && !row.active) {
                Button(
                    onClick = { actions.select(spec.id) },
                    enabled = canSelect,
                    modifier = Modifier.fillMaxWidth().testTag("use-${spec.id}")
                ) { Text(stringResource(R.string.settings_use)) }
            }
            ModelButtons(row, state, actions)
        }
    }
}

@Composable
private fun InUseBadge() {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primary) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(16.dp))
            Text(stringResource(R.string.settings_active), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelButtons(row: ModelRow, state: SettingsUiState, actions: ModelActions) {
    val id = row.spec.id
    val uriHandler = LocalUriHandler.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val status = row.status) {
            is ModelStatus.Installed -> {
                TextButton(
                    onClick = { actions.delete(id) },
                    enabled = !state.busy && !(row.isNpu && state.npuTestRunning),
                    modifier = Modifier.testTag("delete-$id")
                ) { Text(stringResource(R.string.settings_delete)) }
            }

            is ModelStatus.Downloading -> TextButton(
                onClick = { actions.cancel(id) },
                modifier = Modifier.testTag("cancel-$id")
            ) { Text(stringResource(R.string.settings_cancel_download)) }

            is ModelStatus.Importing, ModelStatus.Verifying -> Unit

            ModelStatus.NotInstalled, is ModelStatus.Error -> {
                Button(onClick = { actions.download(id) }, modifier = Modifier.testTag("download-$id")) {
                    Text(stringResource(R.string.settings_download))
                }
                if (status is ModelStatus.Error && status.error.needsSetup) {
                    TextButton(onClick = actions.openSetup) { Text(stringResource(R.string.settings_fix_in_setup)) }
                }
            }
        }
        // The token only matters to the gated model, so it is managed on that model's card.
        if (row.spec.gated && state.hasToken) {
            TextButton(onClick = actions.deleteToken, modifier = Modifier.testTag("delete-token")) {
                Text(stringResource(R.string.settings_token_delete))
            }
        }
        TextButton(onClick = { uriHandler.openUri(row.spec.licenceUrl) }) {
            Text(stringResource(R.string.settings_model_licence))
        }
    }
}

@Composable
private fun StatusLine(status: ModelStatus) {
    when (status) {
        ModelStatus.NotInstalled -> Text(stringResource(R.string.settings_not_installed))

        is ModelStatus.Installed -> Text(stringResource(R.string.settings_installed))

        is ModelStatus.Downloading -> Progress(R.string.settings_downloading, status.bytes, status.total)

        is ModelStatus.Importing -> Progress(R.string.settings_importing, status.bytes, status.total)

        ModelStatus.Verifying -> {
            Text(stringResource(R.string.settings_verifying))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        is ModelStatus.Error -> Text(stringResource(errorText(status.error)), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun Progress(@StringRes label: Int, bytes: Long, total: Long) {
    Text(stringResource(label, size(bytes), size(total)))
    if (total > 0) {
        LinearProgressIndicator(progress = { bytes.toFloat() / total }, modifier = Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun NpuStatus(row: ModelRow, state: SettingsUiState, actions: ModelActions) {
    val result = row.npuResult
    val failed = result is NpuProbeResult.Failed && !state.npuTestRunning
    Text(
        when {
            state.npuTestRunning -> stringResource(R.string.settings_npu_running)
            result == NpuProbeResult.Passed -> stringResource(R.string.settings_npu_passed)
            result is NpuProbeResult.Failed -> stringResource(R.string.settings_npu_failed, result.message)
            result == NpuProbeResult.NotApplicable -> stringResource(R.string.settings_npu_not_applicable)
            else -> stringResource(R.string.settings_npu_untested)
        },
        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    )
    if (state.npuTestRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (row.installed) {
        TextButton(
            onClick = { actions.runNpuTest(row.spec.id) },
            enabled = !state.npuTestRunning && !state.busy,
            modifier = Modifier.testTag("npu-test")
        ) {
            Text(stringResource(if (result == null) R.string.settings_npu_run else R.string.settings_npu_rerun))
        }
    }
    if (row.npuFailed) NpuFallback(state, actions)
}

/** Offers the CPU models when the NPU cannot be used. */
@Composable
private fun NpuFallback(state: SettingsUiState, actions: ModelActions) {
    Text(stringResource(R.string.settings_npu_fallback))
    state.models
        .filter { it.spec.id == ModelCatalog.GEMMA4_E2B_CPU || it.spec.id == ModelCatalog.GEMMA3_1B_CPU }
        .filter { !it.active }
        .forEach { other ->
            val name = stringResource(other.spec.displayNameRes)
            val downloadable = other.status == ModelStatus.NotInstalled || other.status is ModelStatus.Error
            TextButton(
                onClick = { if (other.installed) actions.select(other.spec.id) else actions.download(other.spec.id) },
                enabled = !state.busy && (other.installed || downloadable),
                modifier = Modifier.testTag("fallback-${other.spec.id}")
            ) {
                Text(
                    stringResource(
                        if (other.installed) R.string.settings_use_model else R.string.settings_download_model,
                        name
                    )
                )
            }
        }
}

private val ModelError.needsSetup: Boolean
    get() = this == ModelError.BAD_TOKEN || this == ModelError.LICENCE_NOT_ACCEPTED

@Composable
private fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@StringRes
internal fun errorText(error: ModelError): Int = when (error) {
    ModelError.LICENCE_NOT_ACCEPTED -> R.string.settings_error_licence
    ModelError.BAD_TOKEN -> R.string.settings_error_token
    ModelError.NO_SPACE -> R.string.settings_error_space
    ModelError.HASH_MISMATCH -> R.string.settings_error_hash
    ModelError.SIZE_MISMATCH -> R.string.settings_error_size
    ModelError.NETWORK -> R.string.settings_error_network
    ModelError.WRONG_FILE -> R.string.settings_error_wrong_file
    ModelError.UNSUPPORTED_DEVICE -> R.string.settings_error_unsupported
    ModelError.UNKNOWN -> R.string.settings_error_unknown
}
