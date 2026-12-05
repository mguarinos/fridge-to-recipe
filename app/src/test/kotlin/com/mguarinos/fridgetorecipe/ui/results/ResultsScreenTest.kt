package com.mguarinos.fridgetorecipe.ui.results

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.FailureReason
import com.mguarinos.fridgetorecipe.domain.model.GenerationResult
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RejectedIdea
import com.mguarinos.fridgetorecipe.domain.model.RejectionReason
import com.mguarinos.fridgetorecipe.domain.usecase.GenerationEvent
import com.mguarinos.fridgetorecipe.ui.common.InMemorySavedRecipes
import com.mguarinos.fridgetorecipe.ui.common.InMemorySettings
import com.mguarinos.fridgetorecipe.ui.common.ScriptedRecipeGenerator
import com.mguarinos.fridgetorecipe.ui.common.sampleRequest
import com.mguarinos.fridgetorecipe.ui.common.sampleStats
import com.mguarinos.fridgetorecipe.ui.common.success
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class ResultsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val generator = ScriptedRecipeGenerator()
    private val saved = InMemorySavedRecipes()
    private var backs = 0
    private val asked = mutableListOf<Recipe?>()

    private fun show(fontScale: Float = 1f) {
        val vm = ResultsViewModel(sampleRequest, generator, saved, InMemorySettings())
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                ResultsScreen(vm, onBack = { backs++ }, onAsk = { asked += it })
            }
        }
        compose.waitForIdle()
    }

    private fun send(vararg events: GenerationEvent) {
        compose.runOnIdle { generator.send(*events) }
        compose.waitForIdle()
    }

    private fun text(value: String) = compose.onNodeWithText(value)

    private fun click(value: String) {
        text(value).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun disclaimer() = compose.onNodeWithTag(ResultsTags.DISCLAIMER)

    @Test
    fun happyPathShowsTheRecipeFlagsAndSaves() {
        show()
        disclaimer().assertIsDisplayed()
        send(GenerationEvent.AttemptStarted(1), GenerationEvent.Progress(1, 5))
        text("Writing recipes…").assertIsDisplayed()

        send(success(rejected = 2))
        text("Tomato omelette").assertExists()
        text("10 minutes").assertExists()
        click("Tomato omelette")
        text("eggs").assertExists()
        text("truffle (not in your list)").performScrollTo().assertIsDisplayed()
        text("chives").assertExists()
        text("Beat the eggs.").assertExists()
        text("2 ideas were hidden because they broke your limits.").assertExists()
        disclaimer().assertIsDisplayed()

        compose.onNodeWithContentDescription("Save Tomato omelette").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Tomato omelette saved").assertIsNotEnabled()
        assertEquals(1, saved.rows.value.size)
    }

    @Test
    fun aRecipeStartsCollapsedAndHoldsItsActionsWhenOpened() {
        show()
        send(success())
        text("10 minutes").assertExists()
        text("Beat the eggs.").assertDoesNotExist()
        text("Ask the assistant").assertDoesNotExist()

        click("Tomato omelette")
        text("Beat the eggs.").assertExists()
        click("Ask the assistant")
        assertEquals(listOf("Tomato omelette"), asked.map { it?.title })

        click("Tomato omelette")
        text("Beat the eggs.").assertDoesNotExist()
    }

    @Test
    fun secondCallIsShownThenSucceeds() {
        show()
        send(GenerationEvent.LoadingModel)
        text("Loading the model…").assertIsDisplayed()
        send(
            GenerationEvent.AttemptStarted(1),
            GenerationEvent.AttemptFinished(1, "not json", parsed = false, stats = sampleStats()),
            GenerationEvent.AttemptStarted(2)
        )
        text("Writing recipes… (model call 2)").performScrollTo().assertIsDisplayed()
        send(success(attempts = 2))
        text("Tomato omelette").assertExists()
    }

    @Test
    fun allRejectedOffersRetryAndGoingBack() {
        show()
        send(GenerationEvent.Finished(GenerationResult.Failure(FailureReason.ALL_REJECTED, 2)))
        text("Nothing fit all your limits").assertIsDisplayed()
        disclaimer().assertIsDisplayed()
        click("Change ingredients")
        assertEquals(1, backs)
        click("Retry")
        assertEquals(2, generator.requests.size)
        text("Writing recipes…").assertIsDisplayed()
    }

    @Test
    fun aNearMissIsOfferedAndMoreTimeCanBeAllowed() {
        show()
        val slow = Recipe(title = "Slow stew", steps = listOf("Simmer."), minutes = 43)
        send(
            GenerationEvent.Finished(
                GenerationResult.Failure(
                    FailureReason.ALL_REJECTED,
                    2,
                    rejected = listOf(RejectedIdea(RejectionReason.TOO_LONG, slow))
                )
            )
        )
        text("Slow stew").assertExists()
        click("Allow 45 minutes")
        assertEquals(45, generator.requests.last().maxMinutes)
    }

    @Test
    fun cancelStopsGenerationAndRegenerateIsAvailableAfterSuccess() {
        show()
        click("Cancel")
        text("Generation cancelled.").assertIsDisplayed()
        assertEquals(1, generator.cancellations)
        click("Retry")
        send(success())
        click("New ideas")
        assertEquals(3, generator.requests.size)
    }

    @Test
    fun statisticsAreCollapsedAndShowUnavailableValuesAsSuch() {
        show()
        send(success(stats = listOf(sampleStats(), sampleStats(9))))
        text("Call 1").assertDoesNotExist()
        compose.onNodeWithTag(StatsTags.HEADER).performScrollTo().performClick()
        compose.waitForIdle()
        text("Call 1").assertExists()
        text("Call 2").assertExists()
        fun row(label: Int) = compose.onNodeWithTag(StatsTags.row(1, label))
        row(R.string.recipes_stat_load).assertTextContains("1,234 ms")
        row(R.string.recipes_stat_decode_speed).assertTextContains("15.5 tokens/s")
        row(R.string.recipes_stat_prefill_speed).assertTextContains("Unavailable")
        row(R.string.recipes_stat_battery).assertTextContains("Unavailable")
        row(R.string.recipes_stat_start).assertTextContains("Cold (first call after loading)")
        row(R.string.recipes_stat_model).assertTextContains("Gemma 3 1B (CPU) · gemma3-1b-cpu")
        compose.onNodeWithTag(StatsTags.HEADER).performScrollTo().performClick()
        text("Call 1").assertDoesNotExist()
    }

    @Test
    fun everyFailureReasonHasItsOwnMessage() {
        assertEquals(FailureReason.entries.size, FailureReason.entries.map(::failureMessage).distinct().size)
    }

    @Test
    fun disclaimerAndRecipeStayReachableAtDoubleFontScale() {
        show(fontScale = 2f)
        send(success())
        disclaimer().assertIsDisplayed()
        click("Tomato omelette")
        compose.onNodeWithContentDescription("Save Tomato omelette").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr")
    fun isTranslatedToFrench() {
        show()
        send(success())
        click("Tomato omelette")
        text("truffle (absent de votre liste)").assertExists()
        text("Statistiques").assertExists()
    }
}
