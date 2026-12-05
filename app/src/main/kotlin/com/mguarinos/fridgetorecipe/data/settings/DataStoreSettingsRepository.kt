package com.mguarinos.fridgetorecipe.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import com.mguarinos.fridgetorecipe.domain.model.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

private object Keys {
    val language = stringPreferencesKey("language")
    val staples = stringPreferencesKey("staples")
    val avoid = stringPreferencesKey("avoid")
    val defaultMinutes = intPreferencesKey("default_minutes")
    val defaultServings = intPreferencesKey("default_servings")
    val wifiOnly = booleanPreferencesKey("wifi_only")
    val disclaimerAccepted = booleanPreferencesKey("disclaimer_accepted")
    val activeModelId = stringPreferencesKey("active_model_id")
    val strategyOverride = stringPreferencesKey("strategy_override")
    val allowExtras = booleanPreferencesKey("allow_extras")
    val recipeLanguage = stringPreferencesKey("recipe_language")
    val units = stringPreferencesKey("units")
}

/**
 * Only values the user changed are stored. An absent language follows the device, and absent staples
 * follow the localised defaults of the current language. Applying the language to the interface
 * (AppCompatDelegate) is the job of the settings UI.
 */
internal class DataStoreSettingsRepository(
    private val store: DataStore<Preferences>,
    private val defaults: LocaleDefaults
) : SettingsRepository {

    override val settings: Flow<AppSettings> =
        combine(store.data, defaults.deviceLanguage, ::read).distinctUntilChanged()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        val deviceLanguage = defaults.deviceLanguage.first()
        store.edit { preferences ->
            val old = read(preferences, deviceLanguage)
            preferences.write(old, transform(old))
        }
    }

    private fun read(preferences: Preferences, deviceLanguage: AppLanguage): AppSettings {
        val base = AppSettings()
        val language = preferences[Keys.language]
            ?.let { tag -> AppLanguage.entries.firstOrNull { it.tag == tag } }
            ?: deviceLanguage
        return AppSettings(
            language = language,
            staples = preferences[Keys.staples]?.let(::decodeList) ?: defaults.staples(language),
            avoid = preferences[Keys.avoid]?.let(::decodeList) ?: base.avoid,
            defaultMinutes = preferences[Keys.defaultMinutes] ?: base.defaultMinutes,
            defaultServings = preferences[Keys.defaultServings] ?: base.defaultServings,
            wifiOnly = preferences[Keys.wifiOnly] ?: base.wifiOnly,
            disclaimerAccepted = preferences[Keys.disclaimerAccepted] ?: base.disclaimerAccepted,
            activeModelId = preferences[Keys.activeModelId] ?: base.activeModelId,
            allowExtras = preferences[Keys.allowExtras] ?: base.allowExtras,
            units = UnitSystem.entries.firstOrNull { it.name == preferences[Keys.units] } ?: base.units,
            recipeLanguage = preferences[Keys.recipeLanguage]
                ?.let { tag -> AppLanguage.entries.firstOrNull { it.tag == tag } },
            strategyOverride = preferences[Keys.strategyOverride]
                ?.let { name -> GenerationStrategy.entries.firstOrNull { it.name == name } }
        )
    }

    private fun MutablePreferences.write(old: AppSettings, new: AppSettings) {
        if (new.language != old.language) this[Keys.language] = new.language.tag
        if (new.staples != old.staples) {
            // Going back to exactly the defaults makes the staples follow the language again.
            if (new.staples == defaults.staples(new.language)) {
                remove(Keys.staples)
            } else {
                this[Keys.staples] = Json.encodeToString(new.staples)
            }
        }
        if (new.avoid != old.avoid) this[Keys.avoid] = Json.encodeToString(new.avoid)
        if (new.defaultMinutes != old.defaultMinutes) this[Keys.defaultMinutes] = new.defaultMinutes
        if (new.defaultServings != old.defaultServings) this[Keys.defaultServings] = new.defaultServings
        if (new.wifiOnly != old.wifiOnly) this[Keys.wifiOnly] = new.wifiOnly
        if (new.disclaimerAccepted != old.disclaimerAccepted) {
            this[Keys.disclaimerAccepted] = new.disclaimerAccepted
        }
        if (new.activeModelId != old.activeModelId) this[Keys.activeModelId] = new.activeModelId
        if (new.units != old.units) this[Keys.units] = new.units.name
        if (new.allowExtras != old.allowExtras) this[Keys.allowExtras] = new.allowExtras
        if (new.recipeLanguage != old.recipeLanguage) {
            val chosen = new.recipeLanguage
            if (chosen == null) remove(Keys.recipeLanguage) else this[Keys.recipeLanguage] = chosen.tag
        }
        if (new.strategyOverride != old.strategyOverride) {
            val strategy = new.strategyOverride
            if (strategy == null) remove(Keys.strategyOverride) else this[Keys.strategyOverride] = strategy.name
        }
    }

    private fun decodeList(value: String): List<String> = Json.decodeFromString(value)
}
