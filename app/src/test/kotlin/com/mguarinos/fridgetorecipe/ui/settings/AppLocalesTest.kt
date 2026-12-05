package com.mguarinos.fridgetorecipe.ui.settings

import android.content.ComponentName
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.App
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** An empty activity, so that these tests do not start the whole app. */
class LocaleTestActivity : AppCompatActivity() {
    var title: String = ""
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.title_settings)
    }
}

@RunWith(AndroidJUnit4::class)
class AppLocalesTest {
    private val context = ApplicationProvider.getApplicationContext<App>()

    @Before
    fun registerActivity() {
        shadowOf(context.packageManager)
            .addActivityIfNotPresent(ComponentName(context, LocaleTestActivity::class.java))
    }

    @After
    fun followTheSystemAgain() {
        ActivityScenario.launch(LocaleTestActivity::class.java).use { scenario ->
            scenario.onActivity { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
        }
    }

    /** Below API 33 AppCompat does the switching itself, including recreating the activity. */
    @Test
    @Config(sdk = [32])
    fun switchingLanguageRecreatesTheActivityInTheNewLocale() {
        ActivityScenario.launch(LocaleTestActivity::class.java).use { scenario ->
            lateinit var before: LocaleTestActivity
            scenario.onActivity {
                before = it
                assertEquals("Settings", it.title)
                AppCompatLocales.apply(AppLanguage.FR)
            }
            shadowOf(android.os.Looper.getMainLooper()).idle()

            scenario.onActivity {
                assertNotSame(before, it)
                assertEquals("Réglages", it.title)
                assertEquals(AppLanguage.FR, AppCompatLocales.current())
            }
        }
    }

    /** From API 33 the system recreates activities, so only the request can be checked here. */
    @Test
    fun switchingLanguageSetsThePerAppLocale() {
        ActivityScenario.launch(LocaleTestActivity::class.java).use { scenario ->
            scenario.onActivity {
                AppCompatLocales.apply(AppLanguage.ES)
                assertEquals(AppLanguage.ES, AppCompatLocales.current())
            }
        }
    }

    @Test
    fun defaultStaplesFollowTheRequestedLanguage() {
        val staples = ResourceDefaultStaples(context)

        assertEquals(listOf("salt", "pepper", "oil", "water"), staples.forLanguage(AppLanguage.EN))
        assertEquals(listOf("sel", "poivre", "huile", "eau"), staples.forLanguage(AppLanguage.FR))
        assertEquals(listOf("sal", "pimienta", "aceite", "agua"), staples.forLanguage(AppLanguage.ES))
    }
}
