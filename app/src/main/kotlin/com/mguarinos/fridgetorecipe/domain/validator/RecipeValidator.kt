package com.mguarinos.fridgetorecipe.domain.validator

import com.mguarinos.fridgetorecipe.domain.ingredients.IngredientMatcher
import com.mguarinos.fridgetorecipe.domain.ingredients.IngredientParser
import com.mguarinos.fridgetorecipe.domain.ingredients.Normalizer
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.RejectionReason
import com.mguarinos.fridgetorecipe.domain.model.ValidatedRecipe

data class Rejection(val recipe: Recipe, val reason: RejectionReason, val avoidedFood: String? = null)

/** Duplicates and recipes beyond the limit are dropped without counting as rejected. */
data class ValidationReport(val accepted: List<ValidatedRecipe>, val rejected: List<Rejection>)

/**
 * Applies the user's limits to the model's recipes. The avoided-food check is a word filter,
 * **not an allergen guarantee**: it errs on the side of hiding ("egg-free" mentions "egg") and
 * cannot know hidden ingredients.
 */
object RecipeValidator {
    const val MAX_RECIPES = 3

    /** @param alreadyAccepted recipes from earlier calls; they count towards the limit and duplicates. */
    fun validate(
        recipes: List<Recipe>,
        request: RecipeRequest,
        alreadyAccepted: List<ValidatedRecipe> = emptyList()
    ): ValidationReport {
        val titles = alreadyAccepted.map { titleKey(it.recipe) }.toMutableSet()
        val accepted = mutableListOf<ValidatedRecipe>()
        val rejected = mutableListOf<Rejection>()
        for (recipe in recipes) {
            val reason = rejectionReason(recipe, request)
            if (reason != null) {
                val food = avoidedFood(recipe, request).takeIf { reason == RejectionReason.AVOIDED_FOOD }
                rejected += Rejection(recipe, reason, food)
            } else if (alreadyAccepted.size + accepted.size < MAX_RECIPES && titles.add(titleKey(recipe))) {
                val shown = withoutOwned(recipe, request)
                accepted += ValidatedRecipe(shown, unexpectedIngredients(shown, request))
            }
        }
        return ValidationReport(accepted, rejected)
    }

    private fun rejectionReason(recipe: Recipe, request: RecipeRequest): RejectionReason? = when {
        recipe.title.isBlank() || recipe.steps.none { it.isNotBlank() } -> RejectionReason.INCOMPLETE
        // Checked before time, so that a near miss never contains an avoided food.
        avoidedFood(recipe, request) != null -> RejectionReason.AVOIDED_FOOD
        recipe.minutes <= 0 -> RejectionReason.NO_TIME
        recipe.minutes > request.maxMinutes -> RejectionReason.TOO_LONG
        else -> null
    }

    /** Drops "missing" entries the user in fact has. */
    fun withoutOwned(recipe: Recipe, request: RecipeRequest): Recipe {
        val owned = request.ingredients + request.staples
        return recipe.copy(
            missing = recipe.missing.filterNot {
                IngredientMatcher.isCovered(it, owned, request.language)
            }
        )
    }

    private fun avoidedFood(recipe: Recipe, request: RecipeRequest): String? {
        val texts = listOf(recipe.title) + recipe.used + recipe.missing + recipe.steps
        return request.avoid
            .map { IngredientParser.clean(it) }
            .firstOrNull { food -> texts.any { IngredientMatcher.mentions(it, food, request.language) } }
    }

    private fun unexpectedIngredients(recipe: Recipe, request: RecipeRequest): List<String> {
        val allowed = request.ingredients + request.staples
        return recipe.used.filterNot { IngredientMatcher.isCovered(it, allowed, request.language) }
    }

    private fun titleKey(recipe: Recipe): String = Normalizer.words(recipe.title).joinToString(" ")
}
