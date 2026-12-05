package com.mguarinos.fridgetorecipe.ui.saved

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.SavedRecipe

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedListScreen(vm: SavedListViewModel, onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    val undoable = state.undoable
    val undoLabel = stringResource(R.string.saved_undo)
    val deletedMessage = undoable?.let { stringResource(R.string.saved_deleted, it.recipe.title) }.orEmpty()
    LaunchedEffect(undoable?.id) {
        if (undoable == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = deletedMessage,
            actionLabel = undoLabel,
            withDismissAction = true,
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) vm.undo(undoable) else vm.dismissUndo(undoable.id)
    }
    val failureMessage = stringResource(R.string.saved_error)
    LaunchedEffect(state.failed) {
        if (state.failed) {
            snackbar.showSnackbar(failureMessage)
            vm.failureShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_saved)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.saved_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        when {
            state.loading -> Centered(padding) { CircularProgressIndicator() }

            state.recipes.isEmpty() -> Centered(padding) {
                Column(
                    Modifier.padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(stringResource(R.string.saved_empty_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.saved_empty_body), textAlign = TextAlign.Center)
                }
            }

            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                items(state.recipes, key = { it.id }) { saved ->
                    SwipeableRow(saved, state.failureCount, onOpen = onOpen, onDelete = vm::delete)
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun Centered(padding: PaddingValues, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun SwipeableRow(saved: SavedRecipe, resetKey: Int, onOpen: (Long) -> Unit, onDelete: (Long) -> Unit) {
    key(resetKey) {
        val swipe = rememberSwipeToDismissBoxState()
        // A restored row can get its saved "dismissed" position back; put it where it belongs.
        LaunchedEffect(Unit) {
            if (swipe.currentValue != SwipeToDismissBoxValue.Settled) swipe.snapTo(SwipeToDismissBoxValue.Settled)
        }
        SwipeToDismissBox(
            state = swipe,
            modifier = Modifier.testTag("saved-row-${saved.id}"),
            onDismiss = { onDelete(saved.id) },
            backgroundContent = {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(24.dp),
                    contentAlignment = if (swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                        Alignment.CenterStart
                    } else {
                        Alignment.CenterEnd
                    }
                ) {
                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        ) {
            ListItem(
                modifier = Modifier.fillMaxWidth().clickable { onOpen(saved.id) },
                headlineContent = { Text(saved.recipe.title) },
                supportingContent = {
                    Text(
                        listOf(
                            stringResource(R.string.saved_minutes, saved.recipe.minutes),
                            saved.language.nativeName,
                            formatDate(saved.createdAt)
                        ).joinToString(" · ")
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onDelete(saved.id) }) {
                        Icon(Icons.Default.Delete, stringResource(R.string.saved_delete_named, saved.recipe.title))
                    }
                }
            )
        }
    }
}
