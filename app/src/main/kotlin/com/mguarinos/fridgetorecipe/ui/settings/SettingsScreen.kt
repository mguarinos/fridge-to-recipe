package com.mguarinos.fridgetorecipe.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.ui.common.Selector
import com.mguarinos.fridgetorecipe.ui.licences.rememberSafeUriHandler
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    onOpenSetup: () -> Unit,
    onOpenLicences: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val locale = LocalConfiguration.current.locales[0]
    LaunchedEffect(locale) { vm.syncLanguage() }

    val message = state.message
    val messageText = message?.let { stringResource(messageText(it)) }.orEmpty()
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(messageText)
            vm.messageShown()
        }
    }

    var modelToDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmTokenDelete by rememberSaveable { mutableStateOf(false) }
    val actions =
        rememberModelActions(vm, onOpenSetup, snackbar, onDelete = { modelToDelete = it }, onDeleteToken = {
            confirmTokenDelete =
                true
        })

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.settings_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        if (state.loading) {
            CircularProgressIndicator(Modifier.padding(padding).padding(32.dp))
            return@Scaffold
        }
        CompositionLocalProvider(LocalUriHandler provides rememberSafeUriHandler()) {
            Column(
                Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModelSection(state, actions)
                LanguageSection(state.settings.language, vm::setLanguage)
                DefaultsSection(state, vm)
                DownloadsSection(state, vm::setWifiOnly)

                SectionHeader(stringResource(R.string.settings_section_more))
                LinkRow(stringResource(R.string.title_licences), onOpenLicences)
                LinkRow(stringResource(R.string.title_diagnostics), onOpenDiagnostics)
                LinkRow(stringResource(R.string.title_stats), onOpenStats)
                LinkRow(stringResource(R.string.title_about), onOpenAbout)
            }
        }
    }

    state.models.firstOrNull { it.spec.id == modelToDelete }?.let { row ->
        ConfirmDialog(
            title = stringResource(R.string.settings_delete_model_title),
            body = stringResource(R.string.settings_delete_model_body, stringResource(row.spec.displayNameRes)),
            confirm = stringResource(R.string.settings_delete),
            onConfirm = { vm.delete(row.spec.id) },
            onDismiss = { modelToDelete = null }
        )
    }
    if (confirmTokenDelete) {
        ConfirmDialog(
            title = stringResource(R.string.settings_token_delete),
            body = stringResource(R.string.settings_token_delete_body),
            confirm = stringResource(R.string.settings_delete),
            onConfirm = vm::deleteToken,
            onDismiss = { confirmTokenDelete = false }
        )
    }
}

/** Wires the model buttons to the view model, the file picker and the notification permission. */
@Composable
private fun rememberModelActions(
    vm: SettingsViewModel,
    onOpenSetup: () -> Unit,
    snackbar: SnackbarHostState,
    onDelete: (String) -> Unit,
    onDeleteToken: () -> Unit
): ModelActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noPicker = stringResource(R.string.settings_no_file_picker)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri)
    }
    var pendingDownload by rememberSaveable { mutableStateOf<String?>(null) }
    // The download starts whatever the answer: the permission only controls its notification.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingDownload?.let(vm::download)
        pendingDownload = null
    }
    return ModelActions(
        select = vm::select,
        download = { modelId ->
            scope.launch {
                if (vm.needsSetup(modelId)) {
                    onOpenSetup()
                } else if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    pendingDownload = modelId
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    vm.download(modelId)
                }
            }
        },
        cancel = vm::cancelDownload,
        delete = onDelete,
        deleteToken = onDeleteToken,
        runNpuTest = vm::runNpuTest,
        openSetup = onOpenSetup,
        importFile = {
            try {
                picker.launch(arrayOf("*/*"))
            } catch (e: ActivityNotFoundException) {
                scope.launch { snackbar.showSnackbar(noPicker) }
            }
        }
    )
}

@Composable
private fun LanguageSection(selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    SectionHeader(stringResource(R.string.settings_section_language))
    Selector(
        label = stringResource(R.string.settings_section_language),
        options = AppLanguage.entries,
        selected = selected,
        name = { stringResource(languageName(it)) },
        onSelect = onSelect,
        tag = "language-menu",
        modifier = Modifier.padding(horizontal = 16.dp),
        optionTag = { "language-${it.tag}" }
    )
    Text(
        stringResource(R.string.settings_language_note),
        Modifier.padding(horizontal = 16.dp),
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun DefaultsSection(state: SettingsUiState, vm: SettingsViewModel) {
    val settings = state.settings
    SectionHeader(stringResource(R.string.settings_section_defaults))
    ChipEditor(
        title = stringResource(R.string.settings_staples),
        hint = stringResource(R.string.settings_staples_hint),
        tag = "staples-field",
        chips = settings.staples,
        onAdd = vm::addStaples,
        onRemove = vm::removeStaple
    )
    TextButton(onClick = vm::restoreDefaultStaples, modifier = Modifier.padding(horizontal = 4.dp)) {
        Text(stringResource(R.string.settings_staples_restore))
    }
    ChipEditor(
        title = stringResource(R.string.settings_avoid),
        hint = stringResource(R.string.settings_avoid_hint),
        tag = "avoid-field",
        chips = settings.avoid,
        onAdd = vm::addAvoided,
        onRemove = vm::removeAvoided
    )
    Text(
        stringResource(R.string.settings_avoid_note),
        Modifier.padding(horizontal = 16.dp),
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun DownloadsSection(state: SettingsUiState, onWifiOnly: (Boolean) -> Unit) {
    SectionHeader(stringResource(R.string.settings_section_downloads))
    Row(
        Modifier.fillMaxWidth().testTag("wifi-only")
            .toggleable(value = state.settings.wifiOnly, role = Role.Switch, onValueChange = onWifiOnly)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.settings_wifi_only), Modifier.weight(1f))
        Switch(checked = state.settings.wifiOnly, onCheckedChange = null)
    }
}

@StringRes
private fun languageName(language: AppLanguage): Int = when (language) {
    AppLanguage.EN -> R.string.settings_language_en
    AppLanguage.FR -> R.string.settings_language_fr
    AppLanguage.ES -> R.string.settings_language_es
}

@StringRes
private fun messageText(message: SettingsMessage): Int = when (message) {
    SettingsMessage.SWITCH_FAILED -> R.string.settings_message_switch_failed
    SettingsMessage.DELETE_FAILED -> R.string.settings_message_delete_failed
    SettingsMessage.SAVE_FAILED -> R.string.settings_message_save_failed
    SettingsMessage.NPU_TEST_FAILED -> R.string.settings_message_npu_failed
    SettingsMessage.TOKEN_DELETED -> R.string.settings_message_token_deleted
}
