package com.mguarinos.fridgetorecipe.ui.setup

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.ModelStatus
import com.mguarinos.fridgetorecipe.model.storage.requiredFreeBytes

private const val MODEL_PAGE_BASE = "https://huggingface.co/"
private const val NEW_TOKEN_PAGE = "https://huggingface.co/settings/tokens/new?tokenType=read"

/** Everything the screen can ask for; keeps [SetupContent] independent of the ViewModel. */
data class SetupActions(
    val acceptDisclaimer: (Boolean) -> Unit = {},
    val setWifiOnly: (Boolean) -> Unit = {},
    val saveToken: (CharArray) -> Unit = {},
    val deleteToken: () -> Unit = {},
    val download: (String) -> Unit = {},
    val cancelDownload: (String) -> Unit = {},
    val pickFile: () -> Unit = {},
    val cancelImport: () -> Unit = {},
    val scanDevFolder: () -> Unit = {},
    val dismissError: (String?) -> Unit = {},
    val use: (String) -> Unit = {},
    val delete: (String) -> Unit = {},
    val runSelfTest: () -> Unit = {},
    val openLink: (String) -> Unit = {},
    val done: () -> Unit = {},
    val openDiagnostics: () -> Unit = {}
)

// POST_NOTIFICATIONS is only touched after the API 33 check.
@SuppressLint("InlinedApi")
@Composable
fun SetupScreen(vm: SetupViewModel, onDone: () -> Unit, onOpenDiagnostics: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri)
    }
    // The transfer runs whatever the answer is; it only decides whether progress is visible.
    var pendingDownload by rememberSaveable { mutableStateOf<String?>(null) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingDownload?.let(vm::download)
        pendingDownload = null
    }
    val needsNotificationPermission = {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
    }
    SetupContent(
        state,
        SetupActions(
            acceptDisclaimer = vm::acceptDisclaimer,
            setWifiOnly = vm::setWifiOnly,
            saveToken = vm::saveToken,
            deleteToken = vm::deleteToken,
            download = { id ->
                if (needsNotificationPermission()) {
                    pendingDownload = id
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    vm.download(id)
                }
            },
            cancelDownload = vm::cancelDownload,
            pickFile = { picker.launch(arrayOf("*/*")) },
            cancelImport = vm::cancelImport,
            scanDevFolder = vm::scanDevImportFolder,
            dismissError = vm::dismissError,
            use = vm::use,
            delete = vm::delete,
            runSelfTest = vm::runSelfTest,
            openLink = { runCatching { uriHandler.openUri(it) } },
            done = onDone,
            openDiagnostics = onOpenDiagnostics
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupContent(state: SetupUiState, actions: SetupActions) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.title_setup)) }) },
        bottomBar = { if (!state.loading) ContinueBar(state, actions) }
    ) { padding ->
        if (state.loading) {
            LinearProgressIndicator(Modifier.padding(padding).fillMaxWidth())
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!state.disclaimerAccepted) {
                item { DisclaimerCard(false, actions.acceptDisclaimer) }
            }
            if (state.importRunning || state.importError != null) {
                item { ImportCard(state, actions) }
            }
            items(state.models, key = { it.spec.id }) { ModelCard(it, state, actions) }
            item { Footer(state, actions) }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun DisclaimerCard(accepted: Boolean, onChange: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(stringResource(R.string.setup_disclaimer_title))
            Text(stringResource(R.string.setup_disclaimer_body))
            Row(
                Modifier.fillMaxWidth().toggleable(accepted, role = Role.Checkbox, onValueChange = onChange),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(checked = accepted, onCheckedChange = null, Modifier.padding(vertical = 12.dp))
                Text(stringResource(R.string.setup_disclaimer_accept))
            }
        }
    }
}

@Composable
private fun ImportCard(state: SetupUiState, actions: SetupActions) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.importRunning) {
                Text(stringResource(R.string.setup_import_running))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(onClick = actions.cancelImport) { Text(stringResource(R.string.setup_cancel_import)) }
            }
            state.importError?.let { error ->
                Heading(stringResource(R.string.setup_import_failed))
                ErrorText(errorMessage(error, null, state.hasToken))
                TextButton(onClick = { actions.dismissError(null) }) { Text(stringResource(R.string.setup_dismiss)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelCard(item: ModelItem, state: SetupUiState, actions: SetupActions) {
    val spec = item.spec
    val context = LocalContext.current
    val inUse = item.active && item.installed
    val border = if (item.active) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
    val colors = CardDefaults.cardColors(
        containerColor = if (inUse) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    )
    val npuFailed =
        spec.backend == BackendKind.NPU && (state.npu.switchedTo != null || state.npu.fallbacks.isNotEmpty())
    // Null until the user taps; a failed NPU test opens its card so the way out is visible.
    var chosen by rememberSaveable(spec.id) { mutableStateOf<Boolean?>(null) }
    val expanded = chosen ?: npuFailed
    Card(Modifier.fillMaxWidth(), colors = colors, border = border) {
        CardHeader(item, state, expanded) { chosen = !expanded }
        if (item.installed && !item.active) {
            Button(
                onClick = { actions.use(spec.id) },
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            ) { Text(stringResource(R.string.setup_use)) }
        }
        if (!expanded) return@Card
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(onClick = { actions.openLink(spec.licenceUrl) }) { Text(stringResource(R.string.setup_licence)) }
            when (val status = item.status) {
                ModelStatus.NotInstalled -> InstallSteps(spec, state, actions)
                is ModelStatus.Error -> {
                    ErrorText(errorMessage(status.error, spec, state.hasToken))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { actions.download(spec.id) },
                            enabled = !spec.gated || state.hasToken
                        ) { Text(stringResource(R.string.setup_retry)) }
                        TextButton(onClick = { actions.dismissError(spec.id) }) {
                            Text(stringResource(R.string.setup_dismiss))
                        }
                    }
                    InstallSteps(spec, state, actions)
                }
                is ModelStatus.Downloading -> {
                    Text(
                        stringResource(R.string.setup_download_waiting_hint),
                        style = MaterialTheme.typography.bodySmall
                    )
                    WifiSwitch(state.wifiOnly, actions.setWifiOnly)
                    OutlinedButton(onClick = { actions.cancelDownload(spec.id) }) {
                        Text(stringResource(R.string.setup_cancel_download))
                    }
                    DeleteButton(spec, actions)
                }
                is ModelStatus.Importing -> {
                    OutlinedButton(onClick = actions.cancelImport) {
                        Text(stringResource(R.string.setup_cancel_import))
                    }
                }
                ModelStatus.Verifying -> Unit
                is ModelStatus.Installed -> {
                    if (spec.backend == BackendKind.NPU) NpuSection(state.npu, actions)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeleteButton(spec, actions)
                    }
                }
            }
            if (spec.gated && state.hasToken && !item.showsSteps()) DeleteTokenButton(actions)
            if (item.hasPartialDownload &&
                (item.status is ModelStatus.NotInstalled || item.status is ModelStatus.Error)
            ) {
                DeleteButton(spec, actions, R.string.setup_delete_partial)
            }
            // A failed NPU self-test explains itself on its own card, with the way out.
            if (spec.backend == BackendKind.NPU && item.installed) NpuFallback(state.npu, actions)
        }
    }
}

/** The always visible part of a model card: name, state and any running progress. */
@Composable
private fun CardHeader(item: ModelItem, state: SetupUiState, expanded: Boolean, onToggle: () -> Unit) {
    val spec = item.spec
    val context = LocalContext.current
    val stateText = stringResource(if (expanded) R.string.setup_expanded else R.string.setup_collapsed)
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = stateText }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Heading(stringResource(spec.displayNameRes))
                Text(
                    Formatter.formatShortFileSize(context, spec.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null
            )
        }
        when (val status = item.status) {
            ModelStatus.NotInstalled -> StatusText(
                if (item.active) R.string.setup_status_selected else R.string.setup_status_not_installed
            )
            is ModelStatus.Error -> ErrorText(stringResource(R.string.setup_status_failed))
            is ModelStatus.Downloading -> Progress(R.string.setup_status_downloading, status.bytes, status.total)
            is ModelStatus.Importing -> Progress(R.string.setup_status_importing, status.bytes, status.total)
            ModelStatus.Verifying -> {
                StatusText(R.string.setup_status_verifying)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            is ModelStatus.Installed -> {
                StatusText(if (item.active) R.string.setup_status_in_use else R.string.setup_status_installed)
                if (spec.backend == BackendKind.NPU && state.npu.running) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun StatusText(res: Int) {
    Text(stringResource(res), style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun ErrorText(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun Progress(template: Int, bytes: Long, total: Long) {
    val context = LocalContext.current
    Text(
        stringResource(
            template,
            Formatter.formatShortFileSize(context, bytes),
            Formatter.formatShortFileSize(context, total)
        )
    )
    if (total > 0) {
        LinearProgressIndicator(progress = { (bytes.toFloat() / total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun InstallSteps(spec: ModelSpec, state: SetupUiState, actions: SetupActions) {
    if (spec.gated) {
        Step(1) {
            OutlinedButton(onClick = { actions.openLink(MODEL_PAGE_BASE + spec.hfRepo) }) {
                Text(stringResource(R.string.setup_step_licence_button))
            }
        }
        Step(2) {
            OutlinedButton(onClick = { actions.openLink(NEW_TOKEN_PAGE) }) {
                Text(stringResource(R.string.setup_step_token_button))
            }
        }
        Step(3) { TokenField(state, actions) }
    }
    WifiSwitch(state.wifiOnly, actions.setWifiOnly)
    val canDownload = !spec.gated || state.hasToken
    Button(onClick = { actions.download(spec.id) }, Modifier.fillMaxWidth(), enabled = canDownload) {
        Text(stringResource(R.string.setup_download))
    }
    TextButton(onClick = actions.pickFile, Modifier.fillMaxWidth(), enabled = !state.importRunning) {
        Text(stringResource(R.string.setup_import))
    }
    Text(
        spec.fileName,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** A numbered circle in front of one thing to do. */
@Composable
private fun Step(number: Int, content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(Modifier.padding(top = 10.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Text(number.toString(), style = MaterialTheme.typography.labelLarge)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun TokenField(state: SetupUiState, actions: SetupActions) {
    // Deliberately not saveable: the token must not end up in the saved instance state.
    var draft by remember { mutableStateOf("") }
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.setup_token_label)) },
        supportingText = {
            Text(stringResource(if (state.hasToken) R.string.setup_token_saved else R.string.setup_token_privacy))
        },
        singleLine = true,
        isError = state.tokenProblem != null,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
    )
    state.tokenProblem?.let {
        val res = when (it) {
            TokenProblem.INVALID -> R.string.setup_token_invalid
            TokenProblem.SAVE_FAILED -> R.string.setup_token_save_failed
        }
        ErrorText(stringResource(res))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                actions.saveToken(draft.toCharArray())
                draft = ""
            },
            enabled = draft.isNotBlank()
        ) { Text(stringResource(R.string.setup_token_save)) }
        if (state.hasToken) DeleteTokenButton(actions)
    }
}

@Composable
private fun DeleteTokenButton(actions: SetupActions) {
    TextButton(onClick = actions.deleteToken) { Text(stringResource(R.string.setup_token_delete)) }
}

@Composable
private fun WifiSwitch(wifiOnly: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(wifiOnly, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(R.string.setup_wifi_only), Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = wifiOnly, onCheckedChange = null, Modifier.padding(vertical = 8.dp))
    }
}

/** Removes the model, including any partial download. */
@Composable
private fun DeleteButton(spec: ModelSpec, actions: SetupActions, label: Int = R.string.setup_delete) {
    var confirming by rememberSaveable(spec.id) { mutableStateOf(false) }
    TextButton(onClick = { confirming = true }) { Text(stringResource(label)) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(label)) },
            text = { Text(stringResource(R.string.setup_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        actions.delete(spec.id)
                    }
                ) { Text(stringResource(R.string.setup_confirm_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.setup_cancel)) }
            }
        )
    }
}

@Composable
private fun NpuSection(npu: NpuState, actions: SetupActions) {
    if (npu.running) {
        Text(stringResource(R.string.setup_npu_running))
        LinearProgressIndicator(Modifier.fillMaxWidth())
        return
    }
    when (val result = npu.result) {
        NpuProbeResult.Passed -> Text(stringResource(R.string.setup_npu_passed))
        is NpuProbeResult.Failed -> {
            ErrorText(stringResource(R.string.setup_npu_failed))
            Text(
                stringResource(R.string.setup_npu_failed_detail, result.message),
                style = MaterialTheme.typography.bodySmall
            )
        }
        NpuProbeResult.NotApplicable, null -> Text(stringResource(R.string.setup_npu_pending))
    }
    TextButton(onClick = actions.runSelfTest) { Text(stringResource(R.string.setup_npu_run)) }
}

@Composable
private fun NpuFallback(npu: NpuState, actions: SetupActions) {
    if (npu.running) return
    npu.switchedTo?.let { Text(stringResource(R.string.setup_npu_switched, stringResource(it.displayNameRes))) }
    npu.fallbacks.forEach { spec ->
        OutlinedButton(onClick = { actions.use(spec.id) }) {
            Text(stringResource(R.string.setup_npu_fallback, stringResource(spec.displayNameRes)))
        }
    }
}

@Composable
private fun errorMessage(error: ModelError, spec: ModelSpec?, hasToken: Boolean): String = when (error) {
    ModelError.LICENCE_NOT_ACCEPTED -> stringResource(R.string.setup_error_licence)
    ModelError.BAD_TOKEN ->
        stringResource(if (hasToken) R.string.setup_error_bad_token else R.string.setup_error_no_token)
    ModelError.NO_SPACE -> if (spec != null) {
        val needed = Formatter.formatShortFileSize(LocalContext.current, requiredFreeBytes(spec))
        stringResource(R.string.setup_error_no_space, needed)
    } else {
        stringResource(R.string.setup_error_no_space_generic)
    }
    ModelError.HASH_MISMATCH -> stringResource(R.string.setup_error_hash)
    ModelError.SIZE_MISMATCH -> stringResource(R.string.setup_error_size)
    ModelError.NETWORK -> stringResource(R.string.setup_error_network)
    ModelError.WRONG_FILE -> stringResource(R.string.setup_error_wrong_file)
    ModelError.UNSUPPORTED_DEVICE -> stringResource(R.string.setup_error_unsupported)
    ModelError.UNKNOWN -> stringResource(R.string.setup_error_unknown)
}

@Composable
private fun Footer(state: SetupUiState, actions: SetupActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.devImportAvailable) {
            TextButton(onClick = actions.scanDevFolder) { Text(stringResource(R.string.setup_dev_import)) }
        }
        TextButton(onClick = actions.openDiagnostics) { Text(stringResource(R.string.setup_diagnostics)) }
    }
}

@Composable
private fun ContinueBar(state: SetupUiState, actions: SetupActions) {
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!state.canContinue) {
            val hint = if (state.disclaimerAccepted) {
                R.string.setup_continue_hint_model
            } else {
                R.string.setup_continue_hint_notice
            }
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = actions.done, Modifier.fillMaxWidth(), enabled = state.canContinue) {
            Text(stringResource(R.string.setup_continue))
        }
    }
}

private fun ModelItem.showsSteps() = status is ModelStatus.NotInstalled || status is ModelStatus.Error
