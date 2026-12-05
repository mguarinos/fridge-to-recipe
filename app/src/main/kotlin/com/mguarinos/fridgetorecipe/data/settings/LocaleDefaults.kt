package com.mguarinos.fridgetorecipe.data.settings

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import java.util.Locale
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** What the settings take from the Android environment while the user has not chosen otherwise. */
internal interface LocaleDefaults {
    /** The device language, now and after every configuration change. */
    val deviceLanguage: Flow<AppLanguage>

    fun staples(language: AppLanguage): List<String>
}

internal class AndroidLocaleDefaults(context: Context) : LocaleDefaults {
    private val appContext = context.applicationContext

    override val deviceLanguage: Flow<AppLanguage> = callbackFlow {
        val callbacks = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                trySend(languageOf(newConfig))
            }

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        }
        appContext.registerComponentCallbacks(callbacks)
        trySend(languageOf(appContext.resources.configuration))
        awaitClose { appContext.unregisterComponentCallbacks(callbacks) }
    }.conflate().distinctUntilChanged()

    // The app ships as APKs holding every language, so no split has to be downloaded first.
    @SuppressLint("AppBundleLocaleChanges")
    override fun staples(language: AppLanguage): List<String> {
        val configuration = Configuration(appContext.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(language.tag))
        return appContext.createConfigurationContext(configuration)
            .resources.getStringArray(R.array.default_staples).toList()
    }

    /** The first preferred locale the app supports, as Android resolves interface strings; else English. */
    private fun languageOf(configuration: Configuration): AppLanguage {
        val locales = configuration.locales
        return (0 until locales.size()).firstNotNullOfOrNull { index ->
            AppLanguage.entries.firstOrNull { it.tag == locales[index].language }
        } ?: AppLanguage.EN
    }
}
