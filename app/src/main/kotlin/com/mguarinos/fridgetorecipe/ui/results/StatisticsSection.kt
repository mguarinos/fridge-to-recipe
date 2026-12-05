package com.mguarinos.fridgetorecipe.ui.results

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.model.ModelCatalog

object StatsTags {
    const val HEADER = "stats-header"
    fun row(call: Int, label: Int) = "stat-$call-$label"
}

/** Collapsible list of every statistic of every model call. */
@Composable
fun StatisticsSection(
    stats: List<GenerationStats>,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val expandedState = stringResource(if (expanded) R.string.recipes_expanded else R.string.recipes_collapsed)
    OutlinedCard(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .testTag(StatsTags.HEADER)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = expandedState }
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.recipes_statistics),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null
            )
        }
        if (expanded) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (stats.isEmpty()) Text(stringResource(R.string.recipes_stats_empty))
                stats.forEachIndexed { index, call ->
                    if (index > 0) HorizontalDivider()
                    CallStatistics(index + 1, call)
                }
            }
        }
    }
}

@Composable
private fun CallStatistics(number: Int, stats: GenerationStats) {
    val locale = LocalConfiguration.current.locales[0]
    // The id identifies the exact model; the name is added when the catalog knows it.
    val name = ModelCatalog.all.firstOrNull { it.id == stats.modelId }?.let { stringResource(it.displayNameRes) }
    val model = StatValue.Plain(
        if (name == null) stats.modelId else stringResource(R.string.recipes_model_with_id, name, stats.modelId)
    )
    Text(
        stringResource(R.string.recipes_stats_call, number),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() }
    )
    statRows(stats, model, locale).forEach { row ->
        Row(
            Modifier
                .fillMaxWidth()
                .testTag(StatsTags.row(number, row.label))
                .semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(row.label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                statText(row.value),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun statText(value: StatValue): String = when (value) {
    StatValue.Unavailable -> stringResource(R.string.recipes_unavailable)
    is StatValue.Plain -> value.text
    is StatValue.Resource -> stringResource(value.id)
    is StatValue.Measure -> stringResource(value.pattern, value.number)
}
