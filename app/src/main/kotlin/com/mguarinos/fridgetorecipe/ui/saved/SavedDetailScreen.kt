package com.mguarinos.fridgetorecipe.ui.saved

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.SavedRecipe

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedDetailScreen(vm: SavedDetailViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state == SavedDetailUiState.Deleted) {
        if (state == SavedDetailUiState.Deleted) onBack()
    }
    val loaded = state as? SavedDetailUiState.Loaded
    val failureMessage = stringResource(R.string.saved_error)
    LaunchedEffect(loaded?.deleteFailed) {
        if (loaded?.deleteFailed == true) {
            snackbar.showSnackbar(failureMessage)
            vm.failureShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_saved_detail)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.saved_back))
                    }
                },
                actions = {
                    if (loaded != null) {
                        IconButton(onClick = vm::delete, enabled = !loaded.deleting) {
                            Icon(Icons.Default.Delete, stringResource(R.string.saved_delete))
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                SavedDetailUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                SavedDetailUiState.NotFound ->
                    Text(stringResource(R.string.saved_not_found), Modifier.align(Alignment.Center).padding(32.dp))

                SavedDetailUiState.Deleted -> Unit

                is SavedDetailUiState.Loaded -> RecipeDetail(current.saved)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeDetail(saved: SavedRecipe) {
    val recipe = saved.recipe
    SelectionContainer {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(recipe.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Badge(stringResource(R.string.saved_minutes, recipe.minutes))
                Badge(stringResource(R.string.saved_language_badge, saved.language.nativeName))
                Badge(stringResource(R.string.saved_model_badge, modelName(saved.modelId)))
            }
            Text(
                stringResource(R.string.saved_on, formatDate(saved.createdAt)),
                style = MaterialTheme.typography.bodySmall
            )
            Section(R.string.saved_used, recipe.used.map { "• $it" })
            Section(R.string.saved_missing, recipe.missing.map { "• $it" })
            Section(R.string.saved_steps, recipe.steps.mapIndexed { index, step -> "${index + 1}. $step" })
            Section(R.string.saved_input, listOf(saved.inputIngredients.joinToString(", ")).filter { it.isNotEmpty() })
            Text(
                stringResource(R.string.saved_disclaimer),
                Modifier.fillMaxWidth().padding(top = 16.dp),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun Badge(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Section(titleRes: Int, lines: List<String>) {
    Text(
        stringResource(titleRes),
        Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium
    )
    if (lines.isEmpty()) {
        Text(stringResource(R.string.saved_none))
    } else {
        lines.forEach { Text(it) }
    }
}
