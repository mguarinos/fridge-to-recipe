package com.mguarinos.fridgetorecipe.ui.input

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.ingredients.IngredientParser
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.UnitSystem
import com.mguarinos.fridgetorecipe.ui.common.EditableChip
import com.mguarinos.fridgetorecipe.ui.common.SectionCard
import com.mguarinos.fridgetorecipe.ui.common.SectionTitle
import com.mguarinos.fridgetorecipe.ui.common.Selector
import com.mguarinos.fridgetorecipe.ui.common.Stepper

object InputTags {
    fun field(field: ChipField) = "field-${field.name}"
    const val GENERATE = "generate"
    const val EDIT_FIELD = "edit-field"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputScreen(
    vm: InputViewModel,
    onGenerate: (RecipeRequest) -> Unit,
    onOpenSaved: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenChat: () -> Unit = {},
    onOpenRace: () -> Unit = {}
) {
    val state by vm.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_input), Modifier.semantics { heading() }) },
                actions = {
                    IconButton(onClick = onOpenSaved) {
                        Icon(
                            Icons.AutoMirrored.Filled.List,
                            contentDescription = stringResource(R.string.recipes_open_saved)
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.recipes_open_settings))
                    }
                }
            )
        },
        bottomBar = {
            Button(
                onClick = { vm.buildRequest()?.let(onGenerate) },
                enabled = vm.canGenerate(state),
                modifier = Modifier
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp)
                    .testTag(InputTags.GENERATE)
            ) {
                Text(stringResource(R.string.recipes_generate))
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ModelIndicator(state, onOpenSetup)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onOpenChat, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.recipes_assistant), textAlign = TextAlign.Center)
                }
                FilledTonalButton(onClick = onOpenRace, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.recipes_race), textAlign = TextAlign.Center)
                }
            }
            SectionCard(Icons.Filled.Create, stringResource(R.string.recipes_ingredients)) {
                ChipSection(vm, state, ChipField.INGREDIENTS, null, R.string.recipes_add_ingredient)
            }
            SectionCard(Icons.Filled.DateRange, stringResource(R.string.recipes_time_and_servings)) {
                MinutesControl(state.minutes, state.loaded, vm::setMinutes)
                ServingsControl(state.servings, state.loaded, vm::setServings)
            }
            SectionCard(Icons.Filled.Star, stringResource(R.string.recipes_preferences)) {
                RecipeLanguage(state.language, state.loaded, vm::setRecipeLanguage)
                Units(state.units, state.loaded, vm::setUnits)
                ExtrasSwitch(state.allowExtras, state.loaded, vm::setAllowExtras)
            }
            SectionCard(Icons.Filled.Warning, stringResource(R.string.recipes_avoid)) {
                ChipSection(vm, state, ChipField.AVOID, null, R.string.recipes_add_avoid)
            }
            SectionCard(Icons.Filled.Home, stringResource(R.string.recipes_staples)) {
                ChipSection(vm, state, ChipField.STAPLES, null, R.string.recipes_add_staple)
            }
        }
    }
}

@Composable
private fun ModelIndicator(state: InputUiState, onOpenSetup: () -> Unit) {
    // Only worth the space when something needs doing.
    if (!state.loaded || state.modelReady) return
    val name = state.modelNameRes?.let { stringResource(it) } ?: stringResource(R.string.recipes_model_unknown)
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.recipes_model_active, name), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.recipes_model_not_ready),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
            TextButton(onClick = onOpenSetup, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.recipes_model_setup))
            }
        }
    }
}

@Composable
private fun RecipeLanguage(selected: AppLanguage, enabled: Boolean, onSelect: (AppLanguage) -> Unit) {
    Selector(
        label = stringResource(R.string.recipes_language),
        options = AppLanguage.entries,
        selected = selected,
        name = { languageName(it) },
        onSelect = onSelect,
        tag = "recipe-language",
        enabled = enabled
    )
}

/** Each language is written in itself, whatever the interface language. */
private fun languageName(language: AppLanguage) = when (language) {
    AppLanguage.EN -> "English"
    AppLanguage.FR -> "Français"
    AppLanguage.ES -> "Español"
}

@Composable
private fun Units(selected: UnitSystem, enabled: Boolean, onSelect: (UnitSystem) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        UnitSystem.entries.forEachIndexed { index, units ->
            val label = when (units) {
                UnitSystem.METRIC -> R.string.recipes_units_metric
                UnitSystem.IMPERIAL -> R.string.recipes_units_imperial
            }
            SegmentedButton(
                selected = units == selected,
                onClick = { onSelect(units) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index, UnitSystem.entries.size)
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun ExtrasSwitch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.recipes_extras), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.recipes_extras_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun ChipSection(
    vm: InputViewModel,
    state: InputUiState,
    field: ChipField,
    @StringRes title: Int?,
    @StringRes label: Int
) {
    val chips = state.chips(field)
    val draft = vm.draft(field)
    val full = chips.size >= IngredientParser.MAX_CHIPS
    val titleText = stringResource(
        title ?: when (field) {
            ChipField.INGREDIENTS -> R.string.recipes_ingredients
            ChipField.AVOID -> R.string.recipes_avoid
            ChipField.STAPLES -> R.string.recipes_staples
        }
    )
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) SectionTitle(titleText)
        if (chips.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                chips.forEachIndexed { index, chip ->
                    EditableChip(chip, onEdit = { editing = index }, onRemove = { vm.removeChip(field, index) })
                }
            }
        }
        OutlinedTextField(
            value = draft,
            onValueChange = { vm.onDraftChange(field, it) },
            enabled = state.loaded,
            singleLine = true,
            label = { Text(stringResource(label)) },
            supportingText = if (full) {
                { Text(stringResource(R.string.recipes_chip_limit, IngredientParser.MAX_CHIPS)) }
            } else {
                null
            },
            isError = full && draft.isNotBlank(),
            trailingIcon = {
                IconButton(onClick = { vm.commitDraft(field) }, enabled = draft.isNotBlank() && !full) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.recipes_add_to, titleText))
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.commitDraft(field) }),
            modifier = Modifier.fillMaxWidth().testTag(InputTags.field(field))
        )
    }

    editing?.let { index ->
        chips.getOrNull(index)?.let { original ->
            EditChipDialog(
                original = original,
                onDismiss = { editing = null },
                onConfirm = {
                    vm.replaceChip(field, index, it)
                    editing = null
                }
            )
        }
    }
}

@Composable
private fun EditChipDialog(original: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable(original) { mutableStateOf(original) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.recipes_edit_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.recipes_edit_label)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onConfirm(text) }),
                modifier = Modifier.testTag(InputTags.EDIT_FIELD)
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text(stringResource(R.string.common_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MinutesControl(minutes: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val range = InputViewModel.MINUTES
    val step = InputViewModel.MINUTES_STEP
    val title = stringResource(R.string.recipes_time_limit)
    Column {
        Stepper(
            valueText = pluralStringResource(R.plurals.recipes_minutes, minutes, minutes),
            decreaseDescription = stringResource(R.string.recipes_less_time),
            increaseDescription = stringResource(R.string.recipes_more_time),
            canDecrease = enabled && minutes > range.first,
            canIncrease = enabled && minutes < range.last,
            // Snap to multiples of the step, also from a default such as 32.
            onDecrease = { onChange((minutes - 1) / step * step) },
            onIncrease = { onChange((minutes / step + 1) * step) }
        )
        val sliderState = rememberSliderState(
            value = minutes.toFloat(),
            trackRange = range.first.toFloat()..range.last.toFloat()
        )
        SideEffect { sliderState.value = minutes.toFloat() }
    }
}

@Composable
private fun ServingsControl(servings: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val range = InputViewModel.SERVINGS
    Column {
        Stepper(
            valueText = pluralStringResource(R.plurals.recipes_servings, servings, servings),
            decreaseDescription = stringResource(R.string.recipes_fewer_servings),
            increaseDescription = stringResource(R.string.recipes_more_servings),
            canDecrease = enabled && servings > range.first,
            canIncrease = enabled && servings < range.last,
            onDecrease = { onChange(servings - 1) },
            onIncrease = { onChange(servings + 1) }
        )
    }
}
