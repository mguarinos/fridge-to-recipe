package com.mguarinos.fridgetorecipe.domain.usecase

import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.llm.EngineManager

fun createRecipeGenerator(
    engineManager: EngineManager,
    settings: SettingsRepository,
    runStats: RunStatsRepository
): RecipeGenerator = GenerateRecipesUseCase(engineManager, settings, runStats)
