package com.mguarinos.fridgetorecipe.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.mguarinos.fridgetorecipe.data.settings.AndroidLocaleDefaults
import com.mguarinos.fridgetorecipe.data.settings.DataStoreSettingsRepository
import com.mguarinos.fridgetorecipe.data.settings.buildSettingsDataStore
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.GenerationStrategy
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private val ENGLISH_STAPLES = listOf("salt", "pepper", "oil", "water")
private val FRENCH_STAPLES = listOf("sel", "poivre", "huile", "eau")
private val SPANISH_STAPLES = listOf("sal", "pimienta", "aceite", "agua")

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-rUS")
class SettingsRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var job: Job = SupervisorJob()

    private fun repository(): SettingsRepository {
        val file = File(folder.root, "settings.preferences_pb")
        return DataStoreSettingsRepository(
            buildSettingsDataStore(file, CoroutineScope(Dispatchers.IO + job)),
            AndroidLocaleDefaults(context)
        )
    }

    /** Releases the file as a process death would, so that a new instance may open it. */
    private suspend fun restart(): SettingsRepository {
        job.cancelAndJoin()
        job = SupervisorJob()
        return repository()
    }

    @After
    fun close() = job.cancel()

    private suspend fun SettingsRepository.current() = settings.first()

    @Test
    fun defaultsOnAnEnglishDevice() = runBlocking {
        assertEquals(AppSettings(language = AppLanguage.EN, staples = ENGLISH_STAPLES), repository().current())
    }

    @Test
    @Config(qualifiers = "fr-rCA")
    fun defaultsFollowAFrenchDevice() = runBlocking {
        val settings = repository().current()

        assertEquals(AppLanguage.FR, settings.language)
        assertEquals(FRENCH_STAPLES, settings.staples)
    }

    @Test
    @Config(qualifiers = "es-rMX")
    fun defaultsFollowASpanishDevice() = runBlocking {
        val settings = repository().current()

        assertEquals(AppLanguage.ES, settings.language)
        assertEquals(SPANISH_STAPLES, settings.staples)
    }

    @Test
    @Config(qualifiers = "de-rDE")
    fun unsupportedDeviceLanguageFallsBackToEnglish() = runBlocking {
        val settings = repository().current()

        assertEquals(AppLanguage.EN, settings.language)
        assertEquals(ENGLISH_STAPLES, settings.staples)
    }

    @Test
    fun runningCollectorsFollowADeviceLanguageChange() = runBlocking {
        repository().settings.test {
            assertEquals(AppLanguage.EN, awaitItem().language)

            RuntimeEnvironment.setQualifiers("fr-rFR")
            context.onConfigurationChanged(context.resources.configuration)

            val changed = awaitItem()
            assertEquals(AppLanguage.FR, changed.language)
            assertEquals(FRENCH_STAPLES, changed.staples)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun everyFieldIsPersistedAcrossARestart() = runBlocking {
        val changed = AppSettings(
            language = AppLanguage.ES,
            staples = listOf("ajo", "sal, fina"),
            avoid = listOf("nueces"),
            defaultMinutes = 45,
            defaultServings = 4,
            wifiOnly = false,
            disclaimerAccepted = true,
            activeModelId = "gemma4-e2b-cpu",
            strategyOverride = GenerationStrategy.ONE_PER_CALL
        )
        repository().update { changed }

        assertEquals(changed, restart().current())
    }

    @Test
    fun strategyOverrideCanBeCleared() = runBlocking {
        val repository = repository()
        repository.update { it.copy(strategyOverride = GenerationStrategy.BATCH_OF_THREE) }
        repository.update { it.copy(strategyOverride = null) }

        assertNull(repository.current().strategyOverride)
    }

    @Test
    fun uneditedStaplesFollowTheLanguage() = runBlocking {
        val repository = repository()
        repository.update { it.copy(disclaimerAccepted = true) }

        repository.update { it.copy(language = AppLanguage.FR) }
        assertEquals(FRENCH_STAPLES, repository.current().staples)

        repository.update { it.copy(language = AppLanguage.ES) }
        assertEquals(SPANISH_STAPLES, restart().current().staples)
    }

    @Test
    fun editedStaplesStayWhenTheLanguageChanges() = runBlocking {
        val repository = repository()
        repository.update { it.copy(staples = it.staples + "butter") }

        repository.update { it.copy(language = AppLanguage.FR) }

        assertEquals(ENGLISH_STAPLES + "butter", restart().current().staples)
    }

    @Test
    fun removingAllStaplesIsAnEdit() = runBlocking {
        val repository = repository()
        repository.update { it.copy(staples = emptyList()) }

        repository.update { it.copy(language = AppLanguage.FR) }

        assertEquals(emptyList<String>(), repository.current().staples)
    }

    @Test
    fun staplesPutBackToTheDefaultsFollowTheLanguageAgain() = runBlocking {
        val repository = repository()
        repository.update { it.copy(staples = listOf("salt")) }
        repository.update { it.copy(staples = ENGLISH_STAPLES) }

        repository.update { it.copy(language = AppLanguage.FR) }

        assertEquals(FRENCH_STAPLES, repository.current().staples)
    }

    @Test
    fun chosenLanguageWinsOverTheDevice() = runBlocking {
        repository().update { it.copy(language = AppLanguage.ES) }
        RuntimeEnvironment.setQualifiers("fr-rFR")

        assertEquals(AppLanguage.ES, restart().current().language)
    }

    @Test
    fun factoryRepositoriesShareOneStore() = runBlocking {
        createSettingsRepository(context).update { it.copy(defaultMinutes = 55) }

        assertEquals(55, createSettingsRepository(context).current().defaultMinutes)
    }
}
