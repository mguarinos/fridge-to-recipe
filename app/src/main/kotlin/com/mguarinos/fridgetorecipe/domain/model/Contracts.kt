package com.mguarinos.fridgetorecipe.domain.model

import java.time.Instant
import kotlinx.serialization.Serializable

@Serializable
enum class AppLanguage(val tag: String, val promptName: String) {
    EN("en", "English"),
    FR("fr", "French"),
    ES("es", "Spanish")
}

@Serializable
data class RecipeRequest(
    val ingredients: List<String>,
    val maxMinutes: Int,
    val servings: Int,
    val avoid: List<String>,
    val staples: List<String>,
    val language: AppLanguage,
    /** Lets recipes add a few ingredients the user would have to buy. */
    val allowExtras: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC
)

@Serializable
data class Recipe(
    val title: String,
    val used: List<String> = emptyList(),
    val missing: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val minutes: Int = 0
)

@Serializable
data class RecipeEnvelope(val recipes: List<Recipe>)

enum class UnitSystem { METRIC, IMPERIAL }

enum class RejectionReason { INCOMPLETE, NO_TIME, TOO_LONG, AVOIDED_FOOD }

/**
 * An idea that broke a limit. [recipe] is only kept for near misses (time problems), never for
 * ideas that mention an avoided food.
 */
data class RejectedIdea(val reason: RejectionReason, val recipe: Recipe? = null, val avoidedFood: String? = null)

data class ValidatedRecipe(val recipe: Recipe, val unexpectedIngredients: List<String>)

sealed interface GenerationResult {
    /** One entry per model call that completed, in call order. */
    val stats: List<GenerationStats>

    data class Success(
        val recipes: List<ValidatedRecipe>,
        val rejectedCount: Int,
        val attempts: Int,
        val elapsedMs: Long,
        override val stats: List<GenerationStats> = emptyList()
    ) : GenerationResult

    data class Failure(
        val reason: FailureReason,
        val attempts: Int,
        override val stats: List<GenerationStats> = emptyList(),
        val rejected: List<RejectedIdea> = emptyList()
    ) : GenerationResult
}

enum class FailureReason { INVALID_JSON, ALL_REJECTED, MODEL_NOT_READY, ENGINE_ERROR, CANCELLED, OUT_OF_MEMORY }

enum class GenerationStrategy { BATCH_OF_THREE, ONE_PER_CALL }

enum class BackendKind { CPU, NPU }

/**
 * Performance statistics for one model call. A field is null when the runtime or device
 * does not report it; never substitute an estimate for a missing native value.
 */
@Serializable
data class GenerationStats(
    val modelId: String,
    val backend: BackendKind,
    /** Wall time to load the engine that served this call. */
    val engineLoadMs: Long? = null,
    /** True for the first call after the engine was loaded. */
    val coldStart: Boolean = false,
    /** Native engine initialisation time reported by the runtime. */
    val nativeInitSeconds: Double? = null,
    val prefillTokens: Int? = null,
    val prefillTokensPerSecond: Double? = null,
    val decodeTokens: Int? = null,
    val decodeTokensPerSecond: Double? = null,
    /** Native time to first token reported by the runtime. */
    val nativeTimeToFirstTokenSeconds: Double? = null,
    /** Wall time from request to the first chunk. */
    val timeToFirstChunkMs: Long? = null,
    val totalTimeMs: Long = 0,
    val chunkCount: Int = 0,
    val outputChars: Int = 0,
    /** The model's context window, as the model file declares it. */
    val maxContextTokens: Int? = null,
    /** Tokens held by the conversation after the call. */
    val contextTokens: Int? = null,
    /** Highest process PSS sampled during the call. */
    val peakMemoryBytes: Long? = null,
    /** PowerManager thermal status (0 = none) before and after the call. */
    val thermalStatusStart: Int? = null,
    val thermalStatusEnd: Int? = null,
    val batteryTemperatureCelsius: Double? = null
)

data class SavedRecipe(
    val id: Long,
    val recipe: Recipe,
    val language: AppLanguage,
    val modelId: String,
    val inputIngredients: List<String>,
    val createdAt: Instant
)

data class AppSettings(
    val language: AppLanguage = AppLanguage.EN,
    val staples: List<String> = emptyList(),
    val avoid: List<String> = emptyList(),
    val defaultMinutes: Int = 30,
    val defaultServings: Int = 2,
    val wifiOnly: Boolean = true,
    val disclaimerAccepted: Boolean = false,
    val activeModelId: String = "gemma3-1b-cpu",
    val strategyOverride: GenerationStrategy? = null,
    val allowExtras: Boolean = false,
    /** Null: recipes use the interface language. */
    val recipeLanguage: AppLanguage? = null,
    val units: UnitSystem = UnitSystem.METRIC
)

enum class RunSource { RECIPES, DIAGNOSTICS, EVALUATION, CHAT }

data class RunRecord(val id: Long, val createdAt: Instant, val source: RunSource, val stats: GenerationStats)
