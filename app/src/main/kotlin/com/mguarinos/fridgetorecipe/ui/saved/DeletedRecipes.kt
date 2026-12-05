package com.mguarinos.fridgetorecipe.ui.saved

import com.mguarinos.fridgetorecipe.data.SavedRecipeRepository
import com.mguarinos.fridgetorecipe.domain.model.SavedRecipe
import java.util.WeakHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Deleted recipes that can still be undone, newest last. Shared by the list and detail screens
 * so that a recipe deleted from its detail screen can be restored from the list.
 */
class DeletedRecipes {
    private val mutableStack = MutableStateFlow<List<SavedRecipe>>(emptyList())
    val stack: StateFlow<List<SavedRecipe>> = mutableStack.asStateFlow()

    fun add(saved: SavedRecipe) = mutableStack.update { list -> list.filterNot { it.id == saved.id } + saved }

    fun remove(id: Long) = mutableStack.update { list -> list.filterNot { it.id == id } }

    fun clear() {
        mutableStack.value = emptyList()
    }

    companion object {
        private val instances = WeakHashMap<SavedRecipeRepository, DeletedRecipes>()

        @Synchronized
        fun of(repository: SavedRecipeRepository): DeletedRecipes = instances.getOrPut(repository) { DeletedRecipes() }
    }
}

/** Runs a storage operation; returns false if it failed. Cancellation is never swallowed. */
@Suppress("TooGenericExceptionCaught")
internal suspend fun attempt(block: suspend () -> Unit): Boolean = try {
    block()
    true
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    false
}
