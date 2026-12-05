package com.mguarinos.fridgetorecipe.domain.usecase

import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.model.ModelCatalog

/** The strategy used when the user has not chosen one. Revisit with the evaluation results. */
fun defaultStrategyFor(modelId: String): GenerationStrategy = when (modelId) {
    ModelCatalog.GEMMA3_1B_CPU,
    ModelCatalog.GEMMA4_E2B_NPU_G5,
    ModelCatalog.GEMMA4_E2B_CPU -> GenerationStrategy.BATCH_OF_THREE
    // Unknown models get the strategy that is easiest on a small model.
    else -> GenerationStrategy.ONE_PER_CALL
}
