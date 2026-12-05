package com.mguarinos.fridgetorecipe.ui.settings

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.data.SettingsRepository
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import java.util.Locale
import kotlinx.coroutines.flow.first

/** The per-app interface language. Calls must be made on the main thread. */
interface AppLocales {
    /** Null while the app follows the system language or uses an unsupported one. */
    fun current(): AppLanguage?
    fun apply(language: AppLanguage)
}

object AppCompatLocales : AppLocales {
    override fun current(): AppLanguage? {
        val language = AppCompatDelegate.getApplicationLocales()[0]?.language ?: return null
        return AppLanguage.entries.firstOrNull { it.tag == language }
    }

    override fun apply(language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
    }
}

/** The staples suggested to a user of a given language. */
fun interface DefaultStaples {
    fun forLanguage(language: AppLanguage): List<String>
}

class ResourceDefaultStaples(private val context: Context) : DefaultStaples {
    override fun forLanguage(language: AppLanguage): List<String> {
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(language.tag))
        return context.createConfigurationContext(configuration)
            .resources.getStringArray(R.array.default_staples).toList()
    }
}

/** Stores the language. Staples the user never changed are translated along with it. */
suspend fun SettingsRepository.storeLanguage(language: AppLanguage, defaults: DefaultStaples) {
    val previous = settings.first().language
    val oldDefaults = defaults.forLanguage(previous).map(String::lowercase).toSet()
    val newDefaults = defaults.forLanguage(language)
    update {
        val untouched = it.staples.map(String::lowercase).toSet() == oldDefaults
        it.copy(language = language, staples = if (untouched) newDefaults else it.staples)
    }
}

/**
 * Writes a language picked in the system's per-app language settings back to the repository,
 * so that recipes are written in the language of the interface.
 */
suspend fun SettingsRepository.syncLanguage(locales: AppLocales, defaults: DefaultStaples) {
    val applied = locales.current() ?: return
    if (settings.first().language != applied) storeLanguage(applied, defaults)
}
