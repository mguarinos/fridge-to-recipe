package com.mguarinos.fridgetorecipe.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R

/** Chip with two separate 48 dp targets: the label edits, the cross removes. */
@Composable
fun EditableChip(text: String, onEdit: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable(
                        onClickLabel = stringResource(R.string.common_edit),
                        role = Role.Button,
                        onClick = onEdit
                    )
                    .heightIn(min = 48.dp)
                    .wrapContentHeight()
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
            )
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.common_remove_item, text),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Read-only label. A [warning] label is outlined in the error colour and carries an icon. */
@Composable
fun LabelChip(text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = if (warning) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (warning) colors.onErrorContainer else colors.onSecondaryContainer,
        border = if (warning) BorderStroke(1.dp, colors.error) else null
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (warning) {
                // The label text already states the warning.
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp).size(16.dp)
                )
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}
