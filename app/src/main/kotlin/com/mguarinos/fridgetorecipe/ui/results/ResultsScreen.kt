package com.mguarinos.fridgetorecipe.ui.results

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.FailureReason
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RejectedIdea
import com.mguarinos.fridgetorecipe.domain.model.RejectionReason
import com.mguarinos.fridgetorecipe.ui.common.BackTopBar
import com.mguarinos.fridgetorecipe.ui.common.FooterNote
import com.mguarinos.fridgetorecipe.ui.common.RunInfoCard

object ResultsTags {
    const val DISCLAIMER = "results-disclaimer"
}

@Composable
fun ResultsScreen(vm: ResultsViewModel, onBack: () -> Unit, onAsk: (Recipe?) -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val saveError = stringResource(R.string.recipes_save_failed)
    LaunchedEffect(state.saveFailed) {
        if (state.saveFailed) {
            snackbar.showSnackbar(saveError)
            vm.saveFailureShown()
        }
    }
    var statsExpanded by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.title_results), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            FooterNote(stringResource(R.string.recipes_disclaimer), Modifier.testTag(ResultsTags.DISCLAIMER))
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val generating = state.phase is ResultsPhase.Generating
            // While writing, progress comes first; afterwards the facts of the run lead.
            if (!generating) RunInfoCard(state.modelId, state.stats.lastOrNull())
            when (val phase = state.phase) {
                is ResultsPhase.Generating -> Progress(phase, vm::cancel)
                is ResultsPhase.Success -> Recipes(phase, vm::save, vm::generate, onAsk)
                is ResultsPhase.Failure -> FailureView(
                    phase,
                    FailureActions(vm::generate, onBack, vm::allowMinutes, vm::allowExtras, vm::save, onAsk),
                    vm.maxMinutes
                )
            }
            if (generating) RunInfoCard(state.modelId, state.stats.lastOrNull())
            if (state.phase !is ResultsPhase.Generating) {
                StatisticsSection(state.stats, statsExpanded, onToggle = { statsExpanded = !statsExpanded })
            }
        }
    }
}

@Composable
private fun Progress(phase: ResultsPhase.Generating, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator()
        // A later call is a retry or the next recipe, depending on the strategy.
        val status = when {
            phase.loadingModel -> stringResource(R.string.recipes_loading_model)
            phase.call > 1 -> stringResource(R.string.recipes_writing_call, phase.call)
            else -> stringResource(R.string.recipes_writing)
        }
        // Only the status is announced; announcing the counters would never let TalkBack finish.
        Text(
            status,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        val seconds = phase.elapsedSeconds.toInt()
        Text(pluralStringResource(R.plurals.recipes_elapsed, seconds, seconds))
        OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.common_cancel))
        }
        RawOutput(phase.output, R.string.recipes_live_output, initiallyOpen = true)
    }
}

@Composable
private fun Recipes(
    phase: ResultsPhase.Success,
    onSave: (Int) -> Unit,
    onRegenerate: () -> Unit,
    onAsk: (Recipe?) -> Unit
) {
    if (phase.rejectedCount > 0) {
        Text(
            pluralStringResource(R.plurals.recipes_hidden, phase.rejectedCount, phase.rejectedCount),
            style = MaterialTheme.typography.bodyMedium
        )
    }
    if (phase.cards.isEmpty()) Text(stringResource(R.string.recipes_none))
    phase.cards.forEachIndexed { index, card ->
        RecipeCard(card, onSave = { onSave(index) }, onAsk = { onAsk(card.validated.recipe) })
    }
    Button(onClick = onRegenerate, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.recipes_regenerate))
    }
}

private class FailureActions(
    val retry: () -> Unit,
    val back: () -> Unit,
    val allowMinutes: (Int) -> Unit,
    val allowExtras: () -> Unit,
    val save: (Int) -> Unit,
    val ask: (Recipe?) -> Unit
)

@Composable
private fun FailureView(phase: ResultsPhase.Failure, actions: FailureActions, maxMinutes: Int) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            if (phase.reason == FailureReason.ALL_REJECTED) Icons.Filled.Info else Icons.Filled.Warning,
            contentDescription = null,
            Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            stringResource(failureMessage(phase.reason)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        RejectionSummary(phase.rejected, maxMinutes)
        val wide = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        phase.suggestedMinutes?.let { minutes ->
            Button(onClick = { actions.allowMinutes(minutes) }, modifier = wide) {
                Text(pluralStringResource(R.plurals.recipes_allow_minutes, minutes, minutes))
            }
        }
        if (phase.canAllowExtras) {
            FilledTonalButton(onClick = actions.allowExtras, modifier = wide) {
                Text(stringResource(R.string.recipes_allow_extras))
            }
        }
        OutlinedButton(onClick = actions.retry, modifier = wide) {
            Text(stringResource(R.string.recipes_retry))
        }
        TextButton(onClick = actions.back, modifier = wide) {
            Text(stringResource(R.string.recipes_change_ingredients))
        }
        RawOutput(phase.rawOutput, R.string.recipes_raw_output, initiallyOpen = false)
    }
    if (phase.nearMisses.isNotEmpty()) {
        Text(
            stringResource(R.string.recipes_near_misses),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        phase.nearMisses.forEachIndexed { index, card ->
            val minutes = card.validated.recipe.minutes
            Text(
                if (minutes > 0) {
                    stringResource(R.string.recipes_over_time, minutes, maxMinutes)
                } else {
                    stringResource(R.string.recipes_time_unknown)
                },
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelLarge
            )
            RecipeCard(card, onSave = { actions.save(index) }, onAsk = { actions.ask(card.validated.recipe) })
        }
    }
}

/** The model's own words, unfiltered. Collapsible; shows the latest lines. */
@Composable
private fun RawOutput(text: String, title: Int, initiallyOpen: Boolean) {
    if (text.isEmpty()) return
    var open by rememberSaveable(title) { mutableStateOf(initiallyOpen) }
    Card(Modifier.fillMaxWidth()) {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(
                if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null
            )
            Text(stringResource(title), Modifier.padding(start = 8.dp))
        }
        if (open) {
            val scroll = rememberScrollState()
            LaunchedEffect(text.length) { scroll.scrollTo(scroll.maxValue) }
            SelectionContainer {
                Text(
                    text,
                    Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(scroll).padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

/** Says why ideas were hidden, one line per cause. */
@Composable
private fun RejectionSummary(rejected: List<RejectedIdea>, maxMinutes: Int) {
    val counts = rejected.groupingBy { it.reason }.eachCount()
    counts[RejectionReason.TOO_LONG]?.let { Text(pluralStringResource(R.plurals.recipes_why_long, it, it, maxMinutes)) }
    counts[RejectionReason.NO_TIME]?.let { Text(pluralStringResource(R.plurals.recipes_why_no_time, it, it)) }
    counts[RejectionReason.INCOMPLETE]?.let { Text(pluralStringResource(R.plurals.recipes_why_incomplete, it, it)) }
    rejected.mapNotNull { it.avoidedFood }.distinct().forEach {
        Text(stringResource(R.string.recipes_why_avoided, it))
    }
}

@StringRes
internal fun failureMessage(reason: FailureReason): Int = when (reason) {
    FailureReason.INVALID_JSON -> R.string.recipes_error_invalid
    FailureReason.ALL_REJECTED -> R.string.recipes_error_rejected
    FailureReason.MODEL_NOT_READY -> R.string.recipes_error_not_ready
    FailureReason.ENGINE_ERROR -> R.string.recipes_error_engine
    FailureReason.CANCELLED -> R.string.recipes_error_cancelled
    FailureReason.OUT_OF_MEMORY -> R.string.recipes_error_memory
}
