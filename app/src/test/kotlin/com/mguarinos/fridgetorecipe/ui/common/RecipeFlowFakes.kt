package com.mguarinos.fridgetorecipe.ui.common

import android.net.Uri
import com.mguarinos.fridgetorecipe.data.SavedRecipeRepository
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationResult
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.domain.model.SavedRecipe
import com.mguarinos.fridgetorecipe.domain.model.ValidatedRecipe
import com.mguarinos.fridgetorecipe.domain.usecase.GenerationEvent
import com.mguarinos.fridgetorecipe.domain.usecase.RecipeGenerator
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelStatus
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** Each collection waits for the events the test sends. */
class ScriptedRecipeGenerator : RecipeGenerator {
    val requests = mutableListOf<RecipeRequest>()
    var cancellations = 0
        private set
    private var events = Channel<GenerationEvent>(Channel.UNLIMITED)

    override fun generate(request: RecipeRequest, strategyOverride: GenerationStrategy?): Flow<GenerationEvent> = flow {
        requests += request
        val channel = Channel<GenerationEvent>(Channel.UNLIMITED)
        events = channel
        try {
            for (event in channel) {
                emit(event)
                if (event is GenerationEvent.Finished) break
            }
        } catch (e: CancellationException) {
            cancellations++
            throw e
        }
    }

    fun send(vararg sent: GenerationEvent) = sent.forEach { events.trySend(it) }

    /** Ends the flow without a [GenerationEvent.Finished]. */
    fun end(error: Throwable? = null) {
        events.close(error)
    }
}

class InMemorySettings(initial: AppSettings = AppSettings(AppLanguage.EN)) : SettingsRepository {
    override val settings = MutableStateFlow(initial)
    override suspend fun update(transform: (AppSettings) -> AppSettings) = settings.update(transform)
}

class InMemorySavedRecipes : SavedRecipeRepository {
    val rows = MutableStateFlow<List<SavedRecipe>>(emptyList())
    var failing = false

    override fun observeAll() = rows
    override suspend fun get(id: Long) = rows.value.firstOrNull { it.id == id }
    override suspend fun save(recipe: Recipe, request: RecipeRequest, modelId: String): Long {
        if (failing) throw IOException("disk full")
        val id = rows.value.size + 1L
        rows.update { it + SavedRecipe(id, recipe, request.language, modelId, request.ingredients, Instant.EPOCH) }
        return id
    }

    override suspend fun delete(id: Long): SavedRecipe? = get(id)?.also { row -> rows.update { it - row } }

    override suspend fun restore(saved: SavedRecipe) = rows.update { it + saved }
}

class FakeModels(installed: Boolean = true) : ModelRepository {
    private val statuses = ModelCatalog.all.associate {
        it.id to MutableStateFlow(if (installed) INSTALLED else ModelStatus.NotInstalled)
    }

    fun set(modelId: String, status: ModelStatus) {
        statuses.getValue(modelId).value = status
    }

    override fun status(modelId: String): StateFlow<ModelStatus> = statuses.getValue(modelId)
    override val importError = MutableStateFlow<ModelError?>(null)
    override fun startDownload(modelId: String) = Unit
    override fun cancelDownload(modelId: String) = Unit
    override fun startImport(uri: Uri) = Unit
    override fun installedFile(modelId: String): File? = (status(modelId).value as? ModelStatus.Installed)?.file
    override suspend fun delete(modelId: String) = Unit

    companion object {
        val INSTALLED: ModelStatus = ModelStatus.Installed(File("model.litertlm"))
    }
}

val sampleRequest = RecipeRequest(
    ingredients = listOf("eggs", "tomato"),
    maxMinutes = 30,
    servings = 2,
    avoid = emptyList(),
    staples = listOf("salt"),
    language = AppLanguage.EN
)

val sampleRecipe = Recipe(
    title = "Tomato omelette",
    used = listOf("eggs", "tomato", "truffle"),
    missing = listOf("chives"),
    steps = listOf("Beat the eggs.", "Cook with the tomato."),
    minutes = 10
)

fun sampleStats(chunks: Int = 7) = GenerationStats(
    modelId = ModelCatalog.GEMMA3_1B_CPU,
    backend = BackendKind.CPU,
    engineLoadMs = 1234,
    coldStart = true,
    decodeTokens = 120,
    decodeTokensPerSecond = 15.5,
    totalTimeMs = 8000,
    chunkCount = chunks
)

fun success(
    recipes: List<ValidatedRecipe> = listOf(ValidatedRecipe(sampleRecipe, listOf("truffle"))),
    rejected: Int = 0,
    attempts: Int = 1,
    stats: List<GenerationStats> = emptyList()
) = GenerationEvent.Finished(GenerationResult.Success(recipes, rejected, attempts, 9000, stats))
