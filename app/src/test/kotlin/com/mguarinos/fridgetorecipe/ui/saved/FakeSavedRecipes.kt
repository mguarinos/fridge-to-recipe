package com.mguarinos.fridgetorecipe.ui.saved

import com.mguarinos.fridgetorecipe.data.SavedRecipeRepository
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.SavedRecipe
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

fun savedRecipe(id: Long, title: String) = SavedRecipe(
    id = id,
    recipe = Recipe(title, listOf("eggs"), listOf("chives"), listOf("Beat the eggs."), 10),
    language = AppLanguage.FR,
    modelId = "gemma3-1b-cpu",
    inputIngredients = listOf("eggs", "tomato"),
    createdAt = Instant.ofEpochSecond(1_700_000_000 + id)
)

class FakeSavedRecipeRepository(vararg initial: SavedRecipe) : SavedRecipeRepository {
    val rows = MutableStateFlow(initial.toList().sortedByDescending { it.createdAt })
    var failing = false

    override fun observeAll() = rows

    override suspend fun get(id: Long) = rows.value.firstOrNull { it.id == id }

    override suspend fun save(recipe: Recipe, request: RecipeRequest, modelId: String): Long = error("Not used")

    override suspend fun delete(id: Long): SavedRecipe? {
        if (failing) throw IOException("disk")
        return get(id)?.also { rows.update { list -> list.filterNot { it.id == id } } }
    }

    override suspend fun restore(saved: SavedRecipe) {
        if (failing) throw IOException("disk")
        rows.update { list -> (list + saved).sortedByDescending { it.createdAt } }
    }
}
