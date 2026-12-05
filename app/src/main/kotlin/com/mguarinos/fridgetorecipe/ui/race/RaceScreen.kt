package com.mguarinos.fridgetorecipe.ui.race

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.ui.common.BackTopBar
import com.mguarinos.fridgetorecipe.ui.common.RunInfoCard

@Composable
fun RaceScreen(vm: RaceViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val prompt = stringResource(R.string.race_prompt)
    Scaffold(topBar = { BackTopBar(stringResource(R.string.race_title), onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.race_explanation))
            Text(prompt, style = MaterialTheme.typography.bodySmall)
            val wide = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            Button(onClick = { vm.race(prompt) }, enabled = state.ready && !state.busy, modifier = wide) {
                Text(stringResource(R.string.race_start))
            }
            if (!state.ready) Text(stringResource(R.string.race_needs_both), color = MaterialTheme.colorScheme.error)
            val finished = state.lanes.all { it.stats != null }
            if (finished) {
                Verdict(state.lanes)
                OutlinedButton(onClick = vm::replay, enabled = state.replayMs == null, modifier = wide) {
                    Text(stringResource(R.string.race_replay))
                }
            }
            state.lanes.forEach { LaneCard(it, state.replayMs) }
        }
    }
}

/** Decode speeds as bars, and how many times faster the winner was. */
@Composable
private fun Verdict(lanes: List<Lane>) {
    val speeds = lanes.map { it.stats?.decodeTokensPerSecond ?: return }
    val best = speeds.max()
    lanes.zip(speeds).forEach { (lane, speed) ->
        val label = lane.stats?.backend?.name.orEmpty()
        Text("$label · ${"%.1f".format(speed)} tok/s", style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(progress = { (speed / best).toFloat() }, Modifier.fillMaxWidth().height(16.dp))
    }
    val (npu, cpu) = speeds
    Text(
        stringResource(R.string.race_verdict, "%.1f".format(npu / cpu)),
        style = MaterialTheme.typography.headlineSmall
    )
}

@Composable
private fun LaneCard(lane: Lane, replayMs: Long?) {
    val visible = if (replayMs == null) lane.moments else lane.moments.takeWhile { it.atMs <= replayMs }
    val elapsed = visible.lastOrNull()?.atMs ?: 0
    RunInfoCard(lane.modelId, lane.stats)
    if (lane.running || replayMs != null) {
        val live = if (elapsed > 0) visible.size * 1000.0 / elapsed else 0.0
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(stringResource(R.string.race_live, "%.1f".format(live), "%.1f".format(elapsed / 1000.0)))
    }
    if (lane.failed) Text(stringResource(R.string.race_failed), color = MaterialTheme.colorScheme.error)
    if (visible.isNotEmpty()) {
        Card(Modifier.fillMaxWidth()) {
            val scroll = rememberScrollState()
            LaunchedEffect(visible.size) { scroll.scrollTo(scroll.maxValue) }
            Text(
                visible.joinToString("") { it.text },
                Modifier.heightIn(max = 160.dp).verticalScroll(scroll).padding(12.dp),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
