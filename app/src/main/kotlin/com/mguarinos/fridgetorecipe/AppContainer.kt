package com.mguarinos.fridgetorecipe

import android.content.Context
import com.mguarinos.fridgetorecipe.data.createRunStatsRepository
import com.mguarinos.fridgetorecipe.data.createSavedRecipeRepository
import com.mguarinos.fridgetorecipe.data.createSettingsRepository
import com.mguarinos.fridgetorecipe.domain.usecase.createRecipeGenerator
import com.mguarinos.fridgetorecipe.llm.EngineManager
import com.mguarinos.fridgetorecipe.llm.ModelSessions
import com.mguarinos.fridgetorecipe.llm.createDeviceCapabilities
import com.mguarinos.fridgetorecipe.llm.createEngineManager
import com.mguarinos.fridgetorecipe.llm.createNpuProbe
import com.mguarinos.fridgetorecipe.model.createModelRepository
import com.mguarinos.fridgetorecipe.model.createTokenStore

/** Manual dependency injection: everything is built lazily and lives as long as the process. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val settings by lazy { createSettingsRepository(appContext) }
    val savedRecipes by lazy { createSavedRecipeRepository(appContext) }
    val runStats by lazy { createRunStatsRepository(appContext) }
    val tokens by lazy { createTokenStore(appContext) }
    val models by lazy { createModelRepository(appContext, settings, tokens) }
    val device by lazy { createDeviceCapabilities(appContext) }
    private val engines by lazy { createEngineManager(appContext, settings, models, device) }
    val engineManager: EngineManager get() = engines

    /** The same engine, for screens that pick a model themselves. */
    internal val modelSessions: ModelSessions get() = engines
    val npuProbe by lazy { createNpuProbe(appContext, engines, models) }
    val recipeGenerator by lazy { createRecipeGenerator(engineManager, settings, runStats) }
}
