package com.mguarinos.fridgetorecipe.ui.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.data.SavedRecipeRepository
import com.mguarinos.fridgetorecipe.domain.model.SavedRecipe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SavedListUiState(
    val loading: Boolean = true,
    val recipes: List<SavedRecipe> = emptyList(),
    /** The deletion currently offered for undo. */
    val undoable: SavedRecipe? = null,
    val failed: Boolean = false,
    /** Grows with every failed operation, so that a swiped row can be put back. */
    val failureCount: Int = 0
)

class SavedListViewModel(
    private val repository: SavedRecipeRepository,
    private val deleted: DeletedRecipes = DeletedRecipes.of(repository)
) : ViewModel() {
    private data class Failure(val visible: Boolean = false, val count: Int = 0)

    private val failure = MutableStateFlow(Failure())

    val state: StateFlow<SavedListUiState> =
        combine(repository.observeAll(), deleted.stack, failure) { recipes, stack, failure ->
            SavedListUiState(
                loading = false,
                recipes = recipes,
                undoable = stack.lastOrNull(),
                failed = failure.visible,
                failureCount = failure.count
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavedListUiState())

    fun delete(id: Long) {
        viewModelScope.launch {
            if (!attempt { repository.delete(id)?.let(deleted::add) }) reportFailure()
        }
    }

    fun undo(saved: SavedRecipe) {
        deleted.remove(saved.id)
        viewModelScope.launch {
            if (!attempt { repository.restore(saved) }) {
                deleted.add(saved)
                reportFailure()
            }
        }
    }

    fun dismissUndo(id: Long) = deleted.remove(id)

    fun failureShown() = failure.update { it.copy(visible = false) }

    private fun reportFailure() = failure.update { Failure(visible = true, count = it.count + 1) }

    override fun onCleared() = deleted.clear()

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SavedListViewModel(container.savedRecipes) }
        }
    }
}
