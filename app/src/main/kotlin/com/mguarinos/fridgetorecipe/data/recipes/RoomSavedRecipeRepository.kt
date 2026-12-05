package com.mguarinos.fridgetorecipe.data.recipes

import com.mguarinos.fridgetorecipe.data.SavedRecipeRepository
import com.mguarinos.fridgetorecipe.data.db.SavedRecipeDao
import com.mguarinos.fridgetorecipe.data.db.SavedRecipeEntity
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.SavedRecipe
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomSavedRecipeRepository(
    private val dao: SavedRecipeDao,
    private val clock: Clock = Clock.systemUTC()
) : SavedRecipeRepository {

    override fun observeAll(): Flow<List<SavedRecipe>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun get(id: Long): SavedRecipe? = dao.get(id)?.toDomain()

    override suspend fun save(recipe: Recipe, request: RecipeRequest, modelId: String): Long = dao.insert(
        SavedRecipeEntity(
            title = recipe.title,
            usedJson = recipe.used,
            missingJson = recipe.missing,
            stepsJson = recipe.steps,
            minutes = recipe.minutes,
            languageTag = request.language.tag,
            modelId = modelId,
            inputIngredientsJson = request.ingredients,
            createdAtEpochMs = clock.millis()
        )
    )

    override suspend fun delete(id: Long): SavedRecipe? = dao.delete(id)?.toDomain()

    override suspend fun restore(saved: SavedRecipe) = dao.restore(saved.toEntity())
}

private fun SavedRecipeEntity.toDomain() = SavedRecipe(
    id = id,
    recipe = Recipe(title, usedJson, missingJson, stepsJson, minutes),
    language = AppLanguage.entries.firstOrNull { it.tag == languageTag } ?: AppLanguage.EN,
    modelId = modelId,
    inputIngredients = inputIngredientsJson,
    createdAt = Instant.ofEpochMilli(createdAtEpochMs)
)

private fun SavedRecipe.toEntity() = SavedRecipeEntity(
    id = id,
    title = recipe.title,
    usedJson = recipe.used,
    missingJson = recipe.missing,
    stepsJson = recipe.steps,
    minutes = recipe.minutes,
    languageTag = language.tag,
    modelId = modelId,
    inputIngredientsJson = inputIngredients,
    createdAtEpochMs = createdAt.toEpochMilli()
)
