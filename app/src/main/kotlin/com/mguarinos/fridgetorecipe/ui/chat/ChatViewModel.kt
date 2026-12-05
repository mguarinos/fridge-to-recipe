package com.mguarinos.fridgetorecipe.ui.chat

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mguarinos.fridgetorecipe.AppContainer
import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.ingredients.IngredientMatcher
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import com.mguarinos.fridgetorecipe.llm.ChatTurn
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.LlmEvent
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [avoidedFood] is set on an answer that mentions a food the user avoids. */
data class ChatMessage(val fromUser: Boolean, val text: String, val avoidedFood: String? = null)

data class ChatUiState(
    val recipeTitle: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val busy: Boolean = false,
    val failed: Boolean = false,
    val modelId: String = "",
    val stats: GenerationStats? = null
)

/**
 * A conversation with the local model. Each turn is a fresh model call that carries the recipe and
 * the recent exchanges, so the oldest ones drop out before the context window fills up.
 *
 * [searchAvoid] holds the foods excluded for the search that led here, on top of the saved ones.
 */
class ChatViewModel(
    private val recipe: Recipe?,
    private val engines: EngineManager,
    private val settings: SettingsRepository,
    private val runStats: RunStatsRepository,
    private val searchAvoid: List<String> = emptyList()
) : ViewModel() {
    private val mutableState = MutableStateFlow(ChatUiState(recipeTitle = recipe?.title))
    val state: StateFlow<ChatUiState> = mutableState.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            val active = settings.settings.first().activeModelId
            mutableState.update { it.copy(modelId = active) }
        }
    }

    fun send(text: String) {
        val question = text.trim().take(MAX_QUESTION)
        if (question.isEmpty() || state.value.busy) return
        mutableState.update {
            it.copy(
                messages = it.messages + ChatMessage(true, question) + ChatMessage(false, ""),
                busy = true,
                failed = false
            )
        }
        job = viewModelScope.launch {
            var avoid = searchAvoid
            var language = AppLanguage.EN
            try {
                val current = settings.settings.first()
                avoid = (current.avoid + searchAvoid).distinct()
                language = current.recipeLanguage ?: current.language
                // Without the question just asked and the empty answer being written.
                val history = history(state.value.messages.dropLast(2))
                engines.ensureLoaded()
                    .generate(systemPrompt(language, avoid), question, history = history)
                    .collect { event ->
                        when (event) {
                            is LlmEvent.Chunk -> updateAnswer { it.copy(text = it.text + event.text) }
                            is LlmEvent.Completed -> {
                                mutableState.update { it.copy(stats = event.stats) }
                                runStats.add(event.stats, RunSource.CHAT)
                            }
                        }
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                fail(error)
            } catch (error: OutOfMemoryError) {
                fail(error)
            } finally {
                // Also checks an answer that was stopped or cut short.
                updateAnswer { it.copy(avoidedFood = mentioned(it.text, avoid, language)) }
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    private fun fail(error: Throwable) {
        Log.w(TAG, "Chat answer failed", error)
        mutableState.update { it.copy(failed = true) }
    }

    private fun updateAnswer(change: (ChatMessage) -> ChatMessage) = mutableState.update {
        it.copy(messages = it.messages.dropLast(1) + change(it.messages.last()))
    }

    private fun mentioned(text: String, avoid: List<String>, language: AppLanguage): String? =
        avoid.firstOrNull { IngredientMatcher.mentions(text, it, language) }

    internal fun systemPrompt(language: AppLanguage, avoid: List<String>): String = listOfNotNull(
        "You are a friendly cooking assistant. Answer in ${language.promptName}, briefly and practically, " +
            "in plain text without Markdown.",
        "Never suggest these foods: ${avoid.joinToString(", ")}.".takeIf { avoid.isNotEmpty() },
        recipe?.let {
            "The user is asking about this recipe.\nTitle: ${it.title}\n" +
                "Ingredients: ${(it.used + it.missing).joinToString(", ")}\n" +
                "Steps: ${it.steps.joinToString(" ")}"
        }
    ).joinToString("\n")

    /** The newest answered exchanges that fit the budget, oldest first. */
    internal fun history(messages: List<ChatMessage>): List<ChatTurn> {
        val exchanges = messages.chunked(2).filter { it.size == 2 && it[1].text.isNotBlank() }
        val kept = ArrayDeque<ChatTurn>()
        var length = 0
        for ((question, answer) in exchanges.asReversed()) {
            length += question.text.length + answer.text.length
            if (length > HISTORY_BUDGET) break
            kept.addFirst(ChatTurn(false, answer.text))
            kept.addFirst(ChatTurn(true, question.text))
        }
        return kept.toList()
    }

    companion object {
        private const val TAG = "Chat"
        private const val MAX_QUESTION = 500
        private const val HISTORY_BUDGET = 4_000

        fun factory(container: AppContainer, recipe: Recipe?, avoid: List<String>): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    ChatViewModel(recipe, container.engineManager, container.settings, container.runStats, avoid)
                }
            }
    }
}
