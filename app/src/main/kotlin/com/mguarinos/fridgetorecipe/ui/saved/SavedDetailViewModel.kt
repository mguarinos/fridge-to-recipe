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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SavedDetailUiState {
    data object Loading : SavedDetailUiState

    data class Loaded(val saved: SavedRecipe, val deleting: Boolean = false, val deleteFailed: Boolean = false) :
        SavedDetailUiState

    data object NotFound : SavedDetailUiState

    /** The screen closes itself; the list offers the undo. */
    data object Deleted : SavedDetailUiState
}

class SavedDetailViewModel(
    private val repository: SavedRecipeRepository,
    private val id: Long,
    private val deleted: DeletedRecipes = DeletedRecipes.of(repository)
) : ViewModel() {
    private val mutableState = MutableStateFlow<SavedDetailUiState>(SavedDetailUiState.Loading)
    val state: StateFlow<SavedDetailUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            var saved: SavedRecipe? = null
            attempt { saved = repository.get(id) }
            mutableState.value = saved?.let { SavedDetailUiState.Loaded(it) } ?: SavedDetailUiState.NotFound
        }
    }

    fun delete() {
        val loaded = mutableState.value as? SavedDetailUiState.Loaded ?: return
        if (loaded.deleting) return
        mutableState.value = loaded.copy(deleting = true, deleteFailed = false)
        viewModelScope.launch {
            val ok = attempt { repository.delete(id)?.let(deleted::add) }
            mutableState.value =
                if (ok) SavedDetailUiState.Deleted else loaded.copy(deleting = false, deleteFailed = true)
        }
    }

    fun failureShown() {
        val loaded = mutableState.value as? SavedDetailUiState.Loaded ?: return
        mutableState.value = loaded.copy(deleteFailed = false)
    }

    companion object {
        fun factory(container: AppContainer, id: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { SavedDetailViewModel(container.savedRecipes, id) }
        }
    }
}
