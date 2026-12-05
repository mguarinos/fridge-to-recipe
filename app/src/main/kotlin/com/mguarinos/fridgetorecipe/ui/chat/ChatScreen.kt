package com.mguarinos.fridgetorecipe.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.ui.common.BackTopBar
import com.mguarinos.fridgetorecipe.ui.common.FooterNote
import com.mguarinos.fridgetorecipe.ui.common.RunInfoCard

@Composable
fun ChatScreen(vm: ChatViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var draft by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.text?.length) {
        if (state.messages.isNotEmpty()) list.scrollToItem(list.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
    }
    val send = { text: String ->
        vm.send(text)
        draft = ""
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = { BackTopBar(state.recipeTitle ?: stringResource(R.string.chat_title), onBack) },
        bottomBar = {
            Column(Modifier.navigationBarsPadding()) {
                Suggestions(enabled = !state.busy, onPick = send)
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.chat_hint)) },
                        maxLines = 3,
                        shape = MaterialTheme.shapes.large
                    )
                    if (state.busy) {
                        FilledIconButton(onClick = vm::stop) {
                            Icon(Icons.Filled.Close, stringResource(R.string.chat_stop))
                        }
                    } else {
                        FilledIconButton(onClick = { send(draft) }, enabled = draft.isNotBlank()) {
                            Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.chat_send))
                        }
                    }
                }
                FooterNote(stringResource(R.string.recipes_disclaimer))
            }
        }
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { RunInfoCard(state.modelId, state.stats) }
            if (state.messages.isEmpty()) item { Text(stringResource(R.string.chat_empty)) }
            items(state.messages.size) { index -> Bubble(state.messages[index]) }
            if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (state.failed) {
                item { Text(stringResource(R.string.chat_failed), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

private val EMPHASIS = Regex("""\*\*|__""")
private val HEADING = Regex("""(?m)^#{1,6}\s+""")
private val BULLET = Regex("""(?m)^(\s*)[*-]\s+""")

/** Models often answer in Markdown, which the bubbles don't render. */
internal fun plainText(answer: String): String = answer.replace(EMPHASIS, "")
    .replace(HEADING, "")
    .replace(BULLET, "$1• ")
    .trim()

@Composable
private fun Bubble(message: ChatMessage) {
    if (message.text.isEmpty()) return
    Box(
        Modifier.fillMaxWidth(),
        contentAlignment = if (message.fromUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            Modifier.widthIn(max = 320.dp),
            shape = MaterialTheme.shapes.medium,
            color = if (message.fromUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectionContainer { Text(if (message.fromUser) message.text else plainText(message.text)) }
                message.avoidedFood?.let {
                    Text(
                        stringResource(R.string.chat_avoided_warning, it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun Suggestions(enabled: Boolean, onPick: (String) -> Unit) {
    val suggestions = listOf(
        R.string.chat_vegetarian,
        R.string.chat_no_oven,
        R.string.chat_substitute,
        R.string.chat_faster
    ).map { stringResource(it) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(suggestions) { AssistChip(onClick = { onPick(it) }, enabled = enabled, label = { Text(it) }) }
    }
}
