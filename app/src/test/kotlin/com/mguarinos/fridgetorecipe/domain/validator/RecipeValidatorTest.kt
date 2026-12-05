package com.mguarinos.fridgetorecipe.domain.validator

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.RejectionReason
import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeValidatorTest {
    private fun request(
        language: AppLanguage = AppLanguage.EN,
        ingredients: List<String> = listOf("eggs", "tomato"),
        avoid: List<String> = emptyList(),
        staples: List<String> = listOf("salt", "oil")
    ) = RecipeRequest(ingredients, maxMinutes = 30, servings = 2, avoid, staples, language)

    private fun recipe(
        title: String = "Dish",
        used: List<String> = listOf("eggs"),
        missing: List<String> = emptyList(),
        steps: List<String> = listOf("Cook."),
        minutes: Int = 10
    ) = Recipe(title, used, missing, steps, minutes)

    private fun reasons(request: RecipeRequest, vararg recipes: Recipe) =
        RecipeValidator.validate(recipes.toList(), request).rejected.map { it.reason }

    @Test
    fun timeLimits() {
        assertEquals(emptyList<RejectionReason>(), reasons(request(), recipe(minutes = 30)))
        assertEquals(listOf(RejectionReason.TOO_LONG), reasons(request(), recipe(minutes = 31)))
        assertEquals(listOf(RejectionReason.NO_TIME), reasons(request(), recipe(minutes = 0)))
        assertEquals(listOf(RejectionReason.NO_TIME), reasons(request(), recipe(minutes = -1)))
    }

    @Test
    fun incompleteRecipes() {
        assertEquals(listOf(RejectionReason.INCOMPLETE), reasons(request(), recipe(title = " ")))
        assertEquals(listOf(RejectionReason.INCOMPLETE), reasons(request(), recipe(steps = emptyList())))
        assertEquals(listOf(RejectionReason.INCOMPLETE), reasons(request(), recipe(steps = listOf(" "))))
    }

    @Test
    fun avoidedFoodInAnyField() {
        val request = request(avoid = listOf("peanut"))
        val rejected = reasons(
            request,
            recipe(title = "Peanut noodles"),
            recipe(used = listOf("peanuts")),
            recipe(missing = listOf("groundnut oil")),
            recipe(steps = listOf("Top with PEANUTS."))
        )
        assertEquals(List(4) { RejectionReason.AVOIDED_FOOD }, rejected)
    }

    @Test
    fun avoidedFoodInFrench() {
        val request = request(AppLanguage.FR, avoid = listOf("œufs", "crème"))
        assertEquals(
            List(2) { RejectionReason.AVOIDED_FOOD },
            reasons(
                request,
                recipe(used = emptyList(), steps = listOf("Cassez un oeuf.")),
                recipe("Cremes", emptyList())
            )
        )
    }

    @Test
    fun avoidedFoodInSpanish() {
        val request = request(AppLanguage.ES, avoid = listOf("nuez", "camarones"))
        assertEquals(
            List(2) { RejectionReason.AVOIDED_FOOD },
            reasons(request, recipe(missing = listOf("nueces")), recipe(title = "Arroz con gambas"))
        )
    }

    @Test
    fun avoidingEggDoesNotHideEggplant() = assertEquals(
        emptyList<RejectionReason>(),
        reasons(request(avoid = listOf("egg")), recipe(used = listOf("eggplant")))
    )

    @Test
    fun flagsIngredientsTheUserDidNotGive() {
        val report = RecipeValidator.validate(
            listOf(recipe(used = listOf("2 eggs", "tomatoes", "salt", "olive oil", "oil", "parmesan"))),
            request()
        )
        assertEquals(listOf("olive oil", "parmesan"), report.accepted.single().unexpectedIngredients)
    }

    @Test
    fun flagsInFrenchAndSpanish() {
        val french = RecipeValidator.validate(
            listOf(recipe(used = listOf("des œufs", "lardons"))),
            request(AppLanguage.FR, ingredients = listOf("oeuf"))
        )
        assertEquals(listOf("lardons"), french.accepted.single().unexpectedIngredients)
        val spanish = RecipeValidator.validate(
            listOf(recipe(used = listOf("limones", "chorizo"))),
            request(AppLanguage.ES, ingredients = listOf("limón"))
        )
        assertEquals(listOf("chorizo"), spanish.accepted.single().unexpectedIngredients)
    }

    @Test
    fun dedupesByNormalisedTitleWithoutCountingRejections() {
        val report = RecipeValidator.validate(
            listOf(recipe("Crème Soup"), recipe("creme  soup!"), recipe("Other")),
            request()
        )
        assertEquals(listOf("Crème Soup", "Other"), report.accepted.map { it.recipe.title })
        assertEquals(0, report.rejected.size)
    }

    @Test
    fun keepsAtMostThreeIncludingEarlierOnes() {
        val first = RecipeValidator.validate(List(5) { recipe("Dish $it") }, request())
        assertEquals(RecipeValidator.MAX_RECIPES, first.accepted.size)
        val next = RecipeValidator.validate(listOf(recipe("Dish 0"), recipe("New")), request(), first.accepted.take(2))
        assertEquals(listOf("New"), next.accepted.map { it.recipe.title })
    }

    @Test
    fun anAvoidedFoodOutranksATimeProblem() {
        val request = RecipeRequest(listOf("eggs"), 10, 2, listOf("peanuts"), emptyList(), AppLanguage.EN)
        val recipe = Recipe(title = "Peanuts stew", steps = listOf("Cook."), minutes = 90)
        val rejection = RecipeValidator.validate(listOf(recipe), request).rejected.single()
        assertEquals(RejectionReason.AVOIDED_FOOD, rejection.reason)
        assertEquals("peanuts", rejection.avoidedFood)
    }
}
