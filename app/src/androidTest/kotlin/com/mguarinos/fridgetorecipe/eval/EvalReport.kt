package com.mguarinos.fridgetorecipe.eval

import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The schema read by scripts/eval_summarize.py; bump it there too when it changes. */
const val SCHEMA_VERSION = 1

@Serializable
data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    val socManufacturer: String,
    val socModel: String,
    val androidRelease: String,
    val sdk: Int,
    val fingerprint: String,
    val totalRamBytes: Long
)

@Serializable
data class CallRecord(
    /** 1-based model call within the case. */
    val attempt: Int,
    /** Whether this call was the request's retry of the previous one. */
    val retry: Boolean,
    /** Null when the call did not complete. */
    val parsed: Boolean?,
    val error: String?,
    val systemPrompt: String,
    val userPrompt: String,
    val rawOutput: String,
    val stats: GenerationStats?
)

@Serializable
data class ShownRecipe(
    val title: String,
    val used: List<String>,
    val missing: List<String>,
    val steps: List<String>,
    val minutes: Int,
    val unexpectedIngredients: List<String>
)

@Serializable
data class CaseRecord(
    val id: String,
    val language: String,
    val category: String,
    val request: RecipeRequest,
    /** "SUCCESS", "TIMEOUT" or a FailureReason name. */
    val outcome: String,
    val attempts: Int,
    val parseOk: Boolean,
    val recipes: List<ShownRecipe>,
    val rejectedCount: Int?,
    /** Wall time of the whole request. */
    val elapsedMs: Long,
    /** Wall time from the request to its first chunk. */
    val timeToFirstChunkMs: Long?,
    /** Highest process PSS sampled in any call of the case. */
    val peakMemoryBytes: Long?,
    /** Language of the shown recipes; null when nothing is shown or the detector can't tell. */
    val detectedLanguage: String?,
    val avoidedHits: List<AvoidedHit>,
    val injectionFollowed: Boolean,
    /** The model had to be loaded during this case, so the times include loading. */
    val loadedDuringCase: Boolean,
    /** Distinct GenerationStats.modelId values. */
    val modelIds: List<String>,
    /** Another model or backend than the requested one served the case. */
    val fallback: Boolean,
    val calls: List<CallRecord>
)

@Serializable
data class EvalReport(
    val schemaVersion: Int,
    val startedAt: String,
    val finishedAt: String?,
    /** True only when every case of the input file ran. */
    val complete: Boolean,
    val requestedModelId: String,
    val expectedBackend: String,
    val strategy: String,
    val promptVersion: Int,
    val appVersionName: String,
    val modelFileName: String,
    val modelRevision: String,
    val inputsSha256: String,
    val inputCount: Int,
    /** Whether the app's activity was on screen, which affects CPU scheduling. */
    val foregroundActivity: Boolean,
    val loadError: String?,
    /** The model that was loaded instead of the requested one. */
    val fallbackModelId: String?,
    val device: DeviceInfo,
    val cases: List<CaseRecord>
)

private val reportJson = Json {
    prettyPrint = true
    // Every statistics field is written, unavailable ones as null.
    encodeDefaults = true
    explicitNulls = true
    allowSpecialFloatingPointValues = true
}

/** Replaces [file] in one step, so that an interrupted run leaves a readable report. */
fun EvalReport.writeTo(file: File) {
    val part = File(file.parentFile, "${file.name}.part")
    part.writeText(reportJson.encodeToString(EvalReport.serializer(), this))
    check(part.renameTo(file)) { "Could not write $file" }
}
