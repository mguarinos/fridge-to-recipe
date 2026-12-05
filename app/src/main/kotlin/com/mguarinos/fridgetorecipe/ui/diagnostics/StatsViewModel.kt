package com.mguarinos.fridgetorecipe.ui.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.domain.model.RunRecord
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class StatsUiState(
    val loading: Boolean = true,
    val runs: List<RunRecord> = emptyList(),
    val summaries: List<RunSummary> = emptyList()
)

data class CsvExport(val text: String, val truncated: Boolean)

class StatsViewModel internal constructor(private val repository: RunStatsRepository) : ViewModel() {
    val state: StateFlow<StatsUiState> = repository.observeAll()
        .map { StatsUiState(loading = false, runs = it, summaries = summarise(it)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), StatsUiState())

    /** Newest runs first, capped so that the text still fits in a clipboard or share intent. */
    fun export(): CsvExport {
        val all = state.value.runs
        return CsvExport(runsToCsv(all.take(MAX_EXPORT_ROWS)), all.size > MAX_EXPORT_ROWS)
    }

    fun clear() {
        viewModelScope.launch { repository.clear() }
    }

    companion object {
        internal const val MAX_EXPORT_ROWS = 1_000
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { StatsViewModel(container.runStats) }
        }
    }
}
