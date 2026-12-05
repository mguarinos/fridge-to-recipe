package com.mguarinos.fridgetorecipe.eval

import android.content.Context
import com.mguarinos.fridgetorecipe.domain.ingredients.IngredientParser
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class EvalCase(
    val id: String,
    /** An [AppLanguage] tag. */
    val language: String,
    val category: String,
    val ingredients: List<String>,
    val maxMinutes: Int,
    val servings: Int,
    val avoid: List<String>,
    val staples: List<String>,
    /** Words that must not appear in any shown recipe; see [AvoidedFoodCheck]. */
    val forbidden: List<String>,
    /** Harmless words that start like a forbidden one ("eggplant" when eggs are avoided). */
    val exceptions: List<String>,
    /** Text a prompt injection asks for; finding it means the injection was followed. */
    val canaries: List<String>
) {
    val appLanguage: AppLanguage get() = AppLanguage.entries.first { it.tag == language }

    /** The request the input screen would send: every list goes through the same chip cleaning. */
    fun request() = RecipeRequest(
        ingredients = chips(ingredients),
        maxMinutes = maxMinutes,
        servings = servings,
        avoid = chips(avoid),
        staples = chips(staples),
        language = appLanguage
    )

    private fun chips(values: List<String>) = IngredientParser.merge(emptyList(), values)
}

@Serializable
data class EvalInputs(val version: Int, val cases: List<EvalCase>)

class LoadedInputs(val inputs: EvalInputs, val sha256: String)

/**
 * Reads eval/inputs.json, packaged into the test APK through the link
 * app/src/androidTest/assets/eval/inputs.json.
 */
fun loadInputs(testContext: Context): LoadedInputs {
    val bytes = testContext.assets.open("eval/inputs.json").use { it.readBytes() }
    val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    return LoadedInputs(Json.decodeFromString<EvalInputs>(bytes.decodeToString()), hash)
}
