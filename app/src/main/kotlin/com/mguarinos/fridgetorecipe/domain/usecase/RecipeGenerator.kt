package com.mguarinos.fridgetorecipe.domain.usecase

import com.mguarinos.fridgetorecipe.domain.model.GenerationResult
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import kotlinx.coroutines.flow.Flow

sealed interface GenerationEvent {
    data object LoadingModel : GenerationEvent
    data class AttemptStarted(val attempt: Int) : GenerationEvent

    /** [text] is what this chunk added to the model's raw answer. */
    data class Progress(val attempt: Int, val chunks: Int, val text: String = "") : GenerationEvent
    data class AttemptFinished(
        val attempt: Int,
        val rawOutput: String,
        val parsed: Boolean,
        val stats: GenerationStats?
    ) : GenerationEvent

    /** Always the last event, unless the collector cancels. */
    data class Finished(val result: GenerationResult) : GenerationEvent
}

interface RecipeGenerator {
    /** Cancelling the collector cancels generation. */
    fun generate(request: RecipeRequest, strategyOverride: GenerationStrategy? = null): Flow<GenerationEvent>
}
