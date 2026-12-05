package com.mguarinos.fridgetorecipe.data

import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.RunRecord
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.domain.model.SavedRecipe
import kotlinx.coroutines.flow.Flow

interface SavedRecipeRepository {
    /** Newest first. */
    fun observeAll(): Flow<List<SavedRecipe>>
    suspend fun get(id: Long): SavedRecipe?
    suspend fun save(recipe: Recipe, request: RecipeRequest, modelId: String): Long

    /** Returns the deleted row so that [restore] can undo with the same id. */
    suspend fun delete(id: Long): SavedRecipe?
    suspend fun restore(saved: SavedRecipe)
}

/** On-device history of performance statistics. Never contains ingredients or model output. */
interface RunStatsRepository {
    /** Newest first. */
    fun observeAll(): Flow<List<RunRecord>>
    suspend fun add(stats: GenerationStats, source: RunSource)
    suspend fun clear()
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}
