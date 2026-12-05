package com.mguarinos.fridgetorecipe.ui.results

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.ValidatedRecipe
import com.mguarinos.fridgetorecipe.ui.common.LabelChip

/** The used ingredients with their warning flag, including flagged names that match no used entry. */
internal fun usedIngredients(validated: ValidatedRecipe): List<Pair<String, Boolean>> {
    fun key(text: String) = text.trim().lowercase()
    val unexpected = validated.unexpectedIngredients.map(::key).toSet()
    val used = validated.recipe.used.map { it to (key(it) in unexpected) }
    val shown = validated.recipe.used.map(::key).toSet()
    return used + validated.unexpectedIngredients.filterNot { key(it) in shown }.map { it to true }
}

/** Starts collapsed to its title and time; the details and actions open with a tap on the header. */
@Composable
fun RecipeCard(card: RecipeCardState, onSave: () -> Unit, onAsk: () -> Unit, modifier: Modifier = Modifier) {
    val recipe = card.validated.recipe
    var expanded by rememberSaveable(recipe.title) { mutableStateOf(false) }
    Card(modifier.fillMaxWidth()) {
        Header(recipe, expanded, onToggle = { expanded = !expanded })
        if (!expanded) return@Card
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val used = usedIngredients(card.validated)
            if (used.isNotEmpty()) {
                Heading(stringResource(R.string.recipes_used))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    used.forEach { (name, flagged) ->
                        LabelChip(
                            text = if (flagged) stringResource(R.string.recipes_not_in_list, name) else name,
                            warning = flagged
                        )
                    }
                }
            }

            ToBuy(recipe.missing)

            Heading(stringResource(R.string.recipes_steps))
            recipe.steps.forEachIndexed { index, step ->
                Row(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(
                        stringResource(R.string.recipes_step_number, index + 1),
                        modifier = Modifier.widthIn(min = 32.dp).padding(end = 4.dp)
                    )
                    Text(step)
                }
            }

            AskButton(recipe.title, onAsk)
            SaveButton(recipe.title, card.saveState, onSave)
        }
    }
}

@Composable
private fun Header(recipe: Recipe, expanded: Boolean, onToggle: () -> Unit) {
    val action = stringResource(if (expanded) R.string.recipes_collapse else R.string.recipes_expand)
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = action, onClick = onToggle).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(recipe.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            if (recipe.minutes > 0) {
                Text(pluralStringResource(R.plurals.recipes_minutes, recipe.minutes, recipe.minutes))
            }
        }
        Icon(
            if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null
        )
    }
}

@Composable
private fun AskButton(title: String, onAsk: () -> Unit) {
    val description = stringResource(R.string.recipes_ask_description, title)
    FilledTonalButton(
        onClick = onAsk,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = description }
    ) {
        Text(stringResource(R.string.recipes_ask))
    }
}

/** Ingredients the user doesn't have, set apart from the ones they do. */
@Composable
private fun ToBuy(missing: List<String>) {
    if (missing.isEmpty()) {
        Text(stringResource(R.string.recipes_missing_none), style = MaterialTheme.typography.bodyMedium)
        return
    }
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Filled.ShoppingCart, contentDescription = null)
            Column {
                Heading(stringResource(R.string.recipes_missing))
                Text(missing.joinToString(", "))
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun SaveButton(title: String, state: SaveState, onSave: () -> Unit) {
    val modifier = Modifier.heightIn(min = 48.dp)
    if (state == SaveState.SAVED) {
        val description = stringResource(R.string.recipes_saved_description, title)
        Button(
            onClick = {},
            enabled = false,
            colors = ButtonDefaults.buttonColors(
                disabledContainerColor = MaterialTheme.colorScheme.primary,
                disabledContentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = modifier.semantics { contentDescription = description }
        ) {
            SaveLabel(filled = true, text = stringResource(R.string.recipes_saved))
        }
    } else {
        val description = stringResource(R.string.recipes_save_description, title)
        OutlinedButton(
            onClick = onSave,
            enabled = state == SaveState.NOT_SAVED,
            modifier = modifier.semantics { contentDescription = description }
        ) {
            SaveLabel(filled = false, text = stringResource(R.string.recipes_save))
        }
    }
}

@Composable
private fun SaveLabel(filled: Boolean, text: String) {
    Icon(
        if (filled) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
        contentDescription = null,
        modifier = Modifier.padding(end = 8.dp).size(18.dp)
    )
    Text(text)
}
