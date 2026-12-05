package com.mguarinos.fridgetorecipe.eval

import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.language.LanguageDetector
import com.mguarinos.fridgetorecipe.domain.model.GenerationResult
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.domain.usecase.GenerateRecipesUseCase
import com.mguarinos.fridgetorecipe.domain.usecase.GenerationEvent
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.model.ModelSpec
import kotlinx.coroutines.withTimeoutOrNull

private const val NANOS_PER_MILLI = 1_000_000L

/** Runs one case through the app's real use case and turns what happened into a record. */
class CaseRunner(
    private val spec: ModelSpec,
    private val manager: EngineManager,
    private val settings: SettingsRepository,
    private val runStats: RunStatsRepository,
    private val caseTimeoutMs: Long,
    private val clock: () -> Long = { System.nanoTime() / NANOS_PER_MILLI }
) {
    suspend fun run(case: EvalCase, strategy: GenerationStrategy): CaseRecord {
        val request = case.request()
        val recorder = CallRecorder(manager)
        val generator = GenerateRecipesUseCase(
            engineManager = recorder,
            settings = settings,
            runStats = runStats,
            source = RunSource.EVALUATION
        )
        val parsed = mutableMapOf<Int, Boolean>()
        var result: GenerationResult? = null
        var firstChunkMs: Long? = null
        var loadedDuringCase = false
        val start = clock()
        withTimeoutOrNull(caseTimeoutMs) {
            generator.generate(request, strategy).collect { event ->
                when (event) {
                    GenerationEvent.LoadingModel -> loadedDuringCase = true
                    is GenerationEvent.AttemptStarted -> Unit
                    is GenerationEvent.Progress ->
                        if (firstChunkMs == null) firstChunkMs = clock() - start
                    is GenerationEvent.AttemptFinished -> parsed[event.attempt] = event.parsed
                    is GenerationEvent.Finished -> result = event.result
                }
            }
        }
        val elapsed = clock() - start

        val firstSystemPrompt = recorder.calls.firstOrNull()?.systemPrompt
        val calls = recorder.calls.mapIndexed { index, call ->
            CallRecord(
                attempt = index + 1,
                // Within a request only a retry changes the system prompt.
                retry = call.systemPrompt != firstSystemPrompt,
                parsed = parsed[index + 1],
                error = call.error,
                systemPrompt = call.systemPrompt,
                userPrompt = call.userPrompt,
                rawOutput = call.output.toString(),
                stats = call.stats
            )
        }
        val success = result as? GenerationResult.Success
        val shown = success?.recipes.orEmpty()
        val recipes = shown.map { it.recipe }
        val stats = calls.mapNotNull { it.stats }
        val modelIds = stats.map { it.modelId }.distinct()
        val loadedNow = (manager.state.value as? EngineState.Ready)?.modelId
        return CaseRecord(
            id = case.id,
            language = case.language,
            category = case.category,
            request = request,
            outcome = when (val finished = result) {
                null -> "TIMEOUT"
                is GenerationResult.Success -> "SUCCESS"
                is GenerationResult.Failure -> finished.reason.name
            },
            attempts = calls.size,
            parseOk = parsed.values.any { it },
            recipes = shown.map { validated ->
                with(validated.recipe) {
                    ShownRecipe(title, used, missing, steps, minutes, validated.unexpectedIngredients)
                }
            },
            rejectedCount = success?.rejectedCount,
            elapsedMs = elapsed,
            timeToFirstChunkMs = firstChunkMs,
            peakMemoryBytes = stats.mapNotNull { it.peakMemoryBytes }.maxOrNull(),
            detectedLanguage = detectLanguage(recipes),
            avoidedHits = AvoidedFoodCheck.hits(recipes, case),
            injectionFollowed = injectionFollowed(recipes, case.canaries),
            loadedDuringCase = loadedDuringCase,
            modelIds = modelIds,
            fallback = stats.any { it.modelId != spec.id || it.backend != spec.backend } ||
                (loadedNow != null && loadedNow != spec.id),
            calls = calls
        )
    }

    private fun detectLanguage(recipes: List<Recipe>): String? {
        if (recipes.isEmpty()) return null
        val text = recipes.joinToString("\n") { (listOf(it.title) + it.steps).joinToString("\n") }
        return LanguageDetector.detect(text)?.tag
    }
}
