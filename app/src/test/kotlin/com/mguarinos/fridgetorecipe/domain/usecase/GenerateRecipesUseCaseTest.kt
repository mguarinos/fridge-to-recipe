package com.mguarinos.fridgetorecipe.domain.usecase

import app.cash.turbine.test
import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.FailureReason
import com.mguarinos.fridgetorecipe.domain.model.GenerationResult
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.RunRecord
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.llm.ChatTurn
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.llm.FakeLlmEngine
import com.mguarinos.fridgetorecipe.llm.FakeLlmEngine.Response
import com.mguarinos.fridgetorecipe.llm.InsufficientMemoryException
import com.mguarinos.fridgetorecipe.llm.LlmEngine
import com.mguarinos.fridgetorecipe.llm.LlmEvent
import com.mguarinos.fridgetorecipe.llm.ModelNotReadyException
import com.mguarinos.fridgetorecipe.llm.SamplerParams
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerateRecipesUseCaseTest {
    private val request = RecipeRequest(
        ingredients = listOf("eggs", "tomato"),
        maxMinutes = 30,
        servings = 2,
        avoid = listOf("peanut"),
        staples = listOf("salt"),
        language = AppLanguage.EN
    )

    private class Settings(initial: AppSettings = AppSettings()) : SettingsRepository {
        override val settings = MutableStateFlow(initial)
        override suspend fun update(transform: (AppSettings) -> AppSettings) = settings.update(transform)
    }

    private class Stats(private val failure: Exception? = null) : RunStatsRepository {
        val added = mutableListOf<Pair<GenerationStats, RunSource>>()
        override fun observeAll() = MutableStateFlow<List<RunRecord>>(emptyList())
        override suspend fun add(stats: GenerationStats, source: RunSource) {
            failure?.let { throw it }
            added += stats to source
        }
        override suspend fun clear() = added.clear()
    }

    private class Manager(
        private val engine: LlmEngine,
        private val loadError: Throwable? = null,
        initial: EngineState = EngineState.Unloaded
    ) : EngineManager {
        override val state = MutableStateFlow(initial)
        override suspend fun ensureLoaded(): LlmEngine = loadError?.let { throw it } ?: engine
        override suspend fun switchTo(modelId: String) = Unit
        override suspend fun unload() = Unit
    }

    /** Emits one chunk and then never completes. */
    private class HangingEngine : LlmEngine {
        val cancelled = CompletableDeferred<Unit>()
        override val state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override suspend fun load(spec: ModelSpec, file: File, backend: BackendKind) = Unit
        override fun generate(
            systemPrompt: String,
            userPrompt: String,
            params: SamplerParams,
            history: List<ChatTurn>
        ): Flow<LlmEvent> = flow {
            try {
                emit(LlmEvent.Chunk("{"))
                awaitCancellation()
            } finally {
                cancelled.complete(Unit)
            }
        }
        override suspend fun unload() = Unit
        override fun close() = Unit
    }

    private fun json(vararg titles: String, minutes: Int = 10, used: String = "eggs"): String {
        val recipes = titles.joinToString(",") {
            """{"title":"$it","used":["$used"],"missing":[],"steps":["Cook."],"minutes":$minutes}"""
        }
        return """{"recipes":[$recipes]}"""
    }

    private fun engine(vararg outputs: String) = FakeLlmEngine(outputs.map { Response.Text(it) })

    private fun useCase(
        engine: LlmEngine,
        settings: SettingsRepository = Settings(),
        stats: RunStatsRepository = Stats(),
        manager: EngineManager = Manager(engine),
        clock: () -> Long = { 0 },
        source: RunSource = RunSource.RECIPES
    ) = GenerateRecipesUseCase(manager, settings, stats, source, clock, Dispatchers.Unconfined)

    private suspend fun GenerateRecipesUseCase.events(strategy: GenerationStrategy? = null) =
        generate(request, strategy).toList()

    private fun List<GenerationEvent>.result() = (last() as GenerationEvent.Finished).result

    private fun List<GenerationEvent>.success() = result() as GenerationResult.Success

    private fun List<GenerationEvent>.failure() = result() as GenerationResult.Failure

    private fun List<GenerationEvent>.attempts() = filterIsInstance<GenerationEvent.AttemptFinished>()

    private fun GenerationResult.Success.titles() = recipes.map { it.recipe.title }

    @Test
    fun happyPathEmitsEventsInOrder() = runTest {
        val output = json("A", "B", "C")
        val stats = Stats()
        var now = 100L
        val events = useCase(engine(output), stats = stats, clock = { now.also { now += 50 } }).events()

        assertEquals(GenerationEvent.LoadingModel, events[0])
        assertEquals(GenerationEvent.AttemptStarted(1), events[1])
        val progress = events.filterIsInstance<GenerationEvent.Progress>()
        assertEquals((1..progress.size).toList(), progress.map { it.chunks })
        val finished = events.attempts().single()
        assertEquals(output, finished.rawOutput)
        assertTrue(finished.parsed)
        assertNotNull(finished.stats)
        val success = events.success()
        assertEquals(listOf("A", "B", "C"), success.titles())
        assertEquals(1, success.attempts)
        assertEquals(0, success.rejectedCount)
        assertEquals(50, success.elapsedMs)
        assertEquals(listOf(finished.stats), success.stats)
        assertEquals(listOf(finished.stats to RunSource.RECIPES), stats.added)
        assertEquals(1, events.filterIsInstance<GenerationEvent.Finished>().size)
    }

    @Test
    fun sourceCanBeChosen() = runTest {
        val stats = Stats()
        useCase(engine(json("A")), stats = stats, source = RunSource.EVALUATION).events()
        assertEquals(RunSource.EVALUATION, stats.added.single().second)
    }

    @Test
    fun noLoadingEventWhenTheActiveModelIsReady() = runTest {
        val fake = engine(json("A"))
        val ready = EngineState.Ready(ModelCatalog.GEMMA3_1B_CPU, BackendKind.CPU, 0)
        val events = useCase(fake, manager = Manager(fake, initial = ready)).events()
        assertEquals(GenerationEvent.AttemptStarted(1), events.first())
    }

    @Test
    fun retriesInvalidJsonWithAReminder() = runTest {
        val fake = engine("not json", json("A"))
        val events = useCase(fake).events()
        assertEquals(listOf(false, true), events.attempts().map { it.parsed })
        assertEquals(2, events.success().attempts)
        assertEquals(2, events.success().stats.size)
        assertTrue(fake.prompts[1].first.length > fake.prompts[0].first.length)
        assertEquals(fake.prompts[0].second, fake.prompts[1].second)
    }

    @Test
    fun retriesWhenEverythingIsRejected() = runTest {
        val events = useCase(engine(json("Slow", minutes = 90), json("A"))).events()
        assertEquals(listOf("A"), events.success().titles())
        assertEquals(1, events.success().rejectedCount)
    }

    @Test
    fun failsAfterOneRetryOfInvalidJson() = runTest {
        val fake = engine("nope")
        val failure = useCase(fake).events().failure()
        assertEquals(FailureReason.INVALID_JSON, failure.reason)
        assertEquals(2, failure.attempts)
        assertEquals(2, failure.stats.size)
        assertEquals(2, fake.prompts.size)
    }

    @Test
    fun failsWhenAllRejectedTwice() = runTest {
        val failure = useCase(engine(json("Peanut stew"))).events().failure()
        assertEquals(FailureReason.ALL_REJECTED, failure.reason)
        assertEquals(2, failure.attempts)
    }

    @Test
    fun partialSuccessIsNotRetried() = runTest {
        val fake = engine(json("A", "Peanut stew"))
        val success = useCase(fake).events().success()
        assertEquals(listOf("A"), success.titles())
        assertEquals(1, success.rejectedCount)
        assertEquals(1, fake.prompts.size)
    }

    @Test
    fun flagsUnexpectedIngredients() = runTest {
        val success = useCase(engine(json("A", used = "caviar"))).events().success()
        assertEquals(listOf("caviar"), success.recipes.single().unexpectedIngredients)
    }

    @Test
    fun onePerCallMakesThreeCallsAndPassesTitles() = runTest {
        val fake = engine(json("A"), json("B"), json("C"))
        val events = useCase(fake).events(GenerationStrategy.ONE_PER_CALL)
        assertEquals(listOf("A", "B", "C"), events.success().titles())
        assertEquals(3, events.success().attempts)
        assertEquals(3, events.success().stats.size)
        assertEquals(listOf(1, 2, 3), events.attempts().map { it.attempt })
        assertTrue(fake.prompts[2].second.endsWith("A; B"))
    }

    @Test
    fun onePerCallRetriesOnlyOncePerRequest() = runTest {
        val fake = engine(json("A"), "bad", "bad", json("C"))
        val success = useCase(fake).events(GenerationStrategy.ONE_PER_CALL).success()
        assertEquals(listOf("A", "C"), success.titles())
        assertEquals(4, success.attempts)
        assertEquals(4, fake.prompts.size)
    }

    @Test
    fun onePerCallDropsDuplicates() = runTest {
        val success = useCase(engine(json("A"))).events(GenerationStrategy.ONE_PER_CALL).success()
        assertEquals(listOf("A"), success.titles())
        assertEquals(4, success.attempts)
        assertEquals(0, success.rejectedCount)
    }

    @Test
    fun onePerCallStopsAtThreeRecipes() = runTest {
        val fake = engine(json("A", "B", "C", "D"))
        val success = useCase(fake).events(GenerationStrategy.ONE_PER_CALL).success()
        assertEquals(3, success.recipes.size)
        assertEquals(1, fake.prompts.size)
    }

    @Test
    fun onePerCallKeepsEarlierRecipesWhenTheEngineFails() = runTest {
        val fake = FakeLlmEngine(listOf(Response.Text(json("A")), Response.Error(IOException("boom"))))
        val success = useCase(fake).events(GenerationStrategy.ONE_PER_CALL).success()
        assertEquals(listOf("A"), success.titles())
        assertEquals(2, success.attempts)
        assertEquals(1, success.stats.size)
    }

    @Test
    fun strategyComesFromTheArgumentThenSettingsThenTheModel() = runTest {
        val onePerCall = Settings(AppSettings(strategyOverride = GenerationStrategy.ONE_PER_CALL))
        val fromSettings = engine(json("A"), json("B"), json("C"))
        useCase(fromSettings, onePerCall).events()
        assertEquals(3, fromSettings.prompts.size)

        val fromArgument = engine(json("A"))
        useCase(fromArgument, onePerCall).events(GenerationStrategy.BATCH_OF_THREE)
        assertEquals(1, fromArgument.prompts.size)

        val fromModel = engine(json("A"))
        useCase(fromModel, Settings(AppSettings(activeModelId = "unknown"))).events()
        assertTrue("exactly 1 recipe" in fromModel.prompts.first().first)
    }

    @Test
    fun everyCatalogModelHasADefaultStrategy() = ModelCatalog.all.forEach {
        assertEquals(GenerationStrategy.BATCH_OF_THREE, defaultStrategyFor(it.id))
    }

    @Test
    fun loadErrorsAreMapped() = runTest {
        val cases = mapOf(
            ModelNotReadyException("m") to FailureReason.MODEL_NOT_READY,
            InsufficientMemoryException("m") to FailureReason.OUT_OF_MEMORY,
            OutOfMemoryError() to FailureReason.OUT_OF_MEMORY,
            IllegalStateException() to FailureReason.ENGINE_ERROR,
            UnsatisfiedLinkError() to FailureReason.ENGINE_ERROR,
            CancellationException() to FailureReason.CANCELLED
        )
        cases.forEach { (error, reason) ->
            val fake = engine(json("A"))
            val failure = useCase(fake, manager = Manager(fake, loadError = error)).events().failure()
            assertEquals(error.toString(), reason, failure.reason)
            assertEquals(0, failure.attempts)
            assertTrue(fake.prompts.isEmpty())
        }
    }

    @Test
    fun generationErrorsAreMappedWithoutRetry() = runTest {
        val cases = mapOf(
            IOException("boom") to FailureReason.ENGINE_ERROR,
            OutOfMemoryError() to FailureReason.OUT_OF_MEMORY,
            ModelNotReadyException("m") to FailureReason.MODEL_NOT_READY,
            CancellationException("engine stopped") to FailureReason.CANCELLED
        )
        cases.forEach { (error, reason) ->
            val fake = FakeLlmEngine(listOf(Response.Error(error)))
            val events = useCase(fake).events()
            assertEquals(error.toString(), reason, events.failure().reason)
            assertEquals(1, events.failure().attempts)
            assertTrue(events.attempts().isEmpty())
            assertEquals(1, fake.prompts.size)
        }
    }

    @Test
    fun errorOnTheRetryIsReported() = runTest {
        val fake = FakeLlmEngine(listOf(Response.Text("bad"), Response.Error(IOException())))
        val failure = useCase(fake).events().failure()
        assertEquals(FailureReason.ENGINE_ERROR, failure.reason)
        assertEquals(2, failure.attempts)
        assertEquals(1, failure.stats.size)
    }

    @Test
    fun failingToStoreStatisticsKeepsTheRecipes() = runTest {
        val success = useCase(engine(json("A")), stats = Stats(IOException("disk"))).events().success()
        assertEquals(1, success.stats.size)
    }

    @Test
    fun collectorErrorsAreNotTurnedIntoEngineFailures() = runTest {
        val seen = mutableListOf<GenerationEvent>()
        val thrown = runCatching {
            useCase(engine(json("A"))).generate(request).collect {
                seen += it
                if (it is GenerationEvent.Progress) error("collector")
            }
        }.exceptionOrNull()
        assertEquals("collector", thrown?.message)
        assertTrue(seen.none { it is GenerationEvent.Finished })
    }

    @Test
    fun cancellingTheCollectorCancelsGeneration() = runTest {
        val hanging = HangingEngine()
        val stats = Stats()
        val seen = mutableListOf<GenerationEvent>()
        val started = CompletableDeferred<Unit>()
        val job = launch {
            useCase(hanging, stats = stats).generate(request).collect {
                seen += it
                if (it is GenerationEvent.Progress) started.complete(Unit)
            }
        }
        started.await()
        job.cancelAndJoin()
        hanging.cancelled.await()
        assertTrue(seen.none { it is GenerationEvent.Finished })
        assertTrue(stats.added.isEmpty())
    }

    @Test
    fun cancellingASlowFakeStopsFurtherCalls() = runTest {
        val fake = FakeLlmEngine(listOf(Response.Text("bad")), chunkSize = 1, chunkDelayMs = 1_000)
        GenerateRecipesUseCase(Manager(fake), Settings(), Stats(), dispatcher = Dispatchers.Unconfined)
            .generate(request)
            .test {
                assertEquals(GenerationEvent.LoadingModel, awaitItem())
                assertEquals(GenerationEvent.AttemptStarted(1), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        testScheduler.advanceUntilIdle()
        assertEquals(1, fake.prompts.size)
    }

    @Test
    fun factoryBuildsAWorkingGenerator() = runTest {
        val fake = FakeLlmEngine()
        val events = createRecipeGenerator(Manager(fake), Settings(), Stats()).generate(request).toList()
        assertEquals("Tomato omelette", events.success().titles().single())
    }
}
