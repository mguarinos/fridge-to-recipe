package com.mguarinos.fridgetorecipe.data

import android.content.Context
import com.mguarinos.fridgetorecipe.data.db.appDatabase
import com.mguarinos.fridgetorecipe.data.recipes.RoomSavedRecipeRepository
import com.mguarinos.fridgetorecipe.data.settings.AndroidLocaleDefaults
import com.mguarinos.fridgetorecipe.data.settings.DataStoreSettingsRepository
import com.mguarinos.fridgetorecipe.data.settings.settingsDataStore
import com.mguarinos.fridgetorecipe.data.stats.RoomRunStatsRepository

fun createSettingsRepository(context: Context): SettingsRepository =
    DataStoreSettingsRepository(settingsDataStore(context), AndroidLocaleDefaults(context))

fun createSavedRecipeRepository(context: Context): SavedRecipeRepository =
    RoomSavedRecipeRepository(appDatabase(context).savedRecipes())

fun createRunStatsRepository(context: Context): RunStatsRepository =
    RoomRunStatsRepository(appDatabase(context).runStats())
