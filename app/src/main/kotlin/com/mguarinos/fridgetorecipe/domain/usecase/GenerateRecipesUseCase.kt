package com.mguarinos.fridgetorecipe.domain.usecase

import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.FailureReason
import com.mguarinos.fridgetorecipe.domain.model.GenerationResult
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.RejectedIdea
import com.mguarinos.fridgetorecipe.domain.model.RejectionReason
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.domain.model.ValidatedRecipe
import com.mguarinos.fridgetorecipe.domain.parser.RecipeParser
import com.mguarinos.fridgetorecipe.domain.prompt.Prompt
import com.mguarinos.fridgetorecipe.domain.prompt.PromptBuilder
import com.mguarinos.fridgetorecipe.domain.validator.RecipeValidator
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.llm.InsufficientMemoryException
import com.mguarinos.fridgetorecipe.llm.LlmEngine
import com.mguarinos.fridgetorecipe.llm.LlmEvent
import com.mguarinos.fridgetorecipe.llm.ModelNotReadyException
import com.mguarinos.fridgetorecipe.llm.SamplerParams
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * Builds the prompt, streams the answer, parses and validates it.
 *
 * An "attempt" is one model call, numbered from 1. Each request has a budget of one extra call,
 * spent when a call yields nothing new that can be shown (unreadable output or every recipe
 * rejected). So [GenerationStrategy.BATCH_OF_THREE] makes at most 2 calls and
 * [GenerationStrategy.ONE_PER_CALL] at most 4.
 *
 * A call that throws has no [GenerationEvent.AttemptFinished] and no statistics. It ends the
 * request, which still succeeds if earlier calls produced recipes.
 *
 * @param source recorded with each call's statistics; the evaluation harness passes its own.
 * @param clock monotonic milliseconds.
 */
class GenerateRecipesUseCase(
    private val engineManager: EngineManager,
    private val settings: SettingsRepository,
    private val runStats: RunStatsRepository,
    private val source: RunSource = RunSource.RECIPES,
    private val clock: () -> Long = { System.nanoTime() / NANOS_PER_MILLI },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) : RecipeGenerator {

    /** State of one request across its model calls. */
    private class Session {
        val accepted = mutableListOf<ValidatedRecipe>()
        val titles = mutableListOf<String>()
        val stats = mutableListOf<GenerationStats>()
        var rejected = 0
        val ideas = mutableListOf<RejectedIdea>()
        var attempts = 0
    }

    private class Call(val output: String, val stats: GenerationStats?, val error: Throwable?)

    override fun generate(request: RecipeRequest, strategyOverride: GenerationStrategy?): Flow<GenerationEvent> = flow {
        val result = run(request, strategyOverride)
        emit(GenerationEvent.Finished(result))
    }.flowOn(dispatcher)

    private suspend fun FlowCollector<GenerationEvent>.run(
        request: RecipeRequest,
        strategyOverride: GenerationStrategy?
    ): GenerationResult {
        val startedAt = clock()
        val current = settings.settings.first()
        val strategy = strategyOverride ?: current.strategyOverride ?: defaultStrategyFor(current.activeModelId)

        val ready = engineManager.state.value as? EngineState.Ready
        if (ready?.modelId != current.activeModelId) emit(GenerationEvent.LoadingModel)
        val engine = try {
            engineManager.ensureLoaded()
        } catch (error: Throwable) {
            // Rethrows when it is the collector that cancelled.
            currentCoroutineContext().ensureActive()
            return GenerationResult.Failure(failureReason(error), attempts = 0)
        }

        val session = Session()
        val slots = when (strategy) {
            GenerationStrategy.BATCH_OF_THREE -> 1
            GenerationStrategy.ONE_PER_CALL -> RecipeValidator.MAX_RECIPES
        }
        var slot = 0
        var retriesLeft = RETRY_BUDGET
        var retry = false
        var error: Throwable? = null
        while (error == null && slot < slots && session.accepted.size < RecipeValidator.MAX_RECIPES) {
            val before = session.accepted.size
            val prompt = PromptBuilder.build(request, strategy, session.titles, retry)
            error = attempt(engine, prompt, request, session)
            retry = session.accepted.size == before && retriesLeft > 0
            if (retry) retriesLeft-- else slot++
        }

        if (session.accepted.isNotEmpty()) {
            return GenerationResult.Success(
                recipes = session.accepted.toList(),
                rejectedCount = session.rejected,
                attempts = session.attempts,
                elapsedMs = clock() - startedAt,
                stats = session.stats.toList()
            )
        }
        val reason = when {
            error != null -> failureReason(error)
            session.rejected > 0 -> FailureReason.ALL_REJECTED
            else -> FailureReason.INVALID_JSON
        }
        val ideas = session.ideas.distinctBy { it.recipe?.title ?: (it.reason to it.avoidedFood) }
        return GenerationResult.Failure(reason, session.attempts, session.stats.toList(), ideas)
    }

    /** One model call. Returns the engine's error, if any. */
    private suspend fun FlowCollector<GenerationEvent>.attempt(
        engine: LlmEngine,
        prompt: Prompt,
        request: RecipeRequest,
        session: Session
    ): Throwable? {
        val number = ++session.attempts
        emit(GenerationEvent.AttemptStarted(number))
        val call = call(engine, prompt, number)
        call.stats?.let {
            session.stats += it
            record(it)
        }
        if (call.error != null) return call.error

        val recipes = RecipeParser.parse(call.output)
        if (recipes != null) {
            val report = RecipeValidator.validate(recipes, request, session.accepted)
            session.accepted += report.accepted
            session.rejected += report.rejected.size
            session.ideas += report.rejected.map { rejection ->
                val nearMiss = rejection.reason == RejectionReason.TOO_LONG ||
                    rejection.reason == RejectionReason.NO_TIME
                RejectedIdea(
                    rejection.reason,
                    RecipeValidator.withoutOwned(rejection.recipe, request).takeIf { nearMiss },
                    rejection.avoidedFood
                )
            }
            session.titles += recipes.map { it.title }
        }
        emit(GenerationEvent.AttemptFinished(number, call.output, recipes != null, call.stats))
        return null
    }

    private suspend fun FlowCollector<GenerationEvent>.call(engine: LlmEngine, prompt: Prompt, number: Int): Call {
        val output = StringBuilder()
        var chunks = 0
        var stats: GenerationStats? = null
        var error: Throwable? = null
        try {
            val params = SamplerParams(jsonSchema = PromptBuilder.JSON_SCHEMA)
            engine.generate(prompt.system, prompt.user, params)
                // Only catches the engine's errors, never the collector's or its cancellation.
                .catch { error = it }
                .collect { event ->
                    when (event) {
                        is LlmEvent.Chunk -> {
                            output.append(event.text)
                            emit(GenerationEvent.Progress(number, ++chunks, event.text))
                        }
                        is LlmEvent.Completed -> stats = event.stats
                    }
                }
        } catch (thrown: CancellationException) {
            // The engine gave up on its own, unless the collector cancelled.
            currentCoroutineContext().ensureActive()
            error = thrown
        }
        currentCoroutineContext().ensureActive()
        return Call(output.toString(), stats, error)
    }

    /** Statistics are secondary: failing to store them must not lose the recipes. */
    private suspend fun record(stats: GenerationStats) {
        try {
            runStats.add(stats, source)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
        }
    }

    private fun failureReason(error: Throwable): FailureReason = when (error) {
        is ModelNotReadyException -> FailureReason.MODEL_NOT_READY
        is InsufficientMemoryException, is OutOfMemoryError -> FailureReason.OUT_OF_MEMORY
        is CancellationException -> FailureReason.CANCELLED
        is Exception, is LinkageError -> FailureReason.ENGINE_ERROR
        else -> throw error
    }

    private companion object {
        const val RETRY_BUDGET = 1
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
