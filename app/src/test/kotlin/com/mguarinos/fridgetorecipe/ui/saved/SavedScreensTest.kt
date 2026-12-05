package com.mguarinos.fridgetorecipe.ui.saved

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SavedScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val omelette = savedRecipe(1, "Omelette")
    private val repository = FakeSavedRecipeRepository(omelette)

    private fun showList(onOpen: (Long) -> Unit = {}) {
        val vm = SavedListViewModel(repository)
        compose.setContent { SavedListScreen(vm, onOpen = onOpen, onBack = {}) }
    }

    @Test
    fun emptyListExplainsItself() {
        repository.rows.value = emptyList()
        showList()

        compose.onNodeWithText("No saved recipes yet").assertIsDisplayed()
    }

    @Test
    fun tappingARecipeOpensIt() {
        var opened = 0L
        showList { opened = it }

        compose.onNodeWithText("Omelette").performClick()

        compose.runOnIdle { assertEquals(1L, opened) }
    }

    @Test
    fun deleteButtonThenUndoBringsTheRecipeBack() {
        showList()

        compose.onNodeWithContentDescription("Delete Omelette").performClick()
        compose.onNodeWithText("No saved recipes yet").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()

        compose.onNodeWithText("Omelette").assertIsDisplayed()
        assertEquals(listOf(omelette), repository.rows.value)
    }

    @Test
    fun swipingDeletesAndARestoredRowCanBeSwipedAgain() {
        showList()

        repeat(2) {
            compose.onNodeWithTag("saved-row-1").performTouchInput { swipeLeft() }
            compose.waitForIdle()
            assertEquals(emptyList<Any>(), repository.rows.value)

            compose.onNodeWithText("Undo").performClick()
            compose.onNodeWithText("Omelette").assertIsDisplayed()
            assertEquals(listOf(omelette), repository.rows.value)
        }
    }

    @Test
    fun detailShowsTheWholeRecipeWithItsBadges() {
        val vm = SavedDetailViewModel(repository, 1)
        compose.setContent { SavedDetailScreen(vm, onBack = {}) }

        listOf(
            "Omelette",
            "10 min",
            "Language: Français",
            "Model: Gemma 3 1B (CPU)",
            "• eggs",
            "• chives",
            "1. Beat the eggs.",
            "eggs, tomato"
        ).forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }

    @Test
    fun deletingFromDetailClosesTheScreen() {
        var closed = 0
        val vm = SavedDetailViewModel(repository, 1)
        compose.setContent { SavedDetailScreen(vm, onBack = { closed++ }) }

        compose.onNodeWithContentDescription("Delete recipe").performClick()

        compose.runOnIdle { assertEquals(1, closed) }
        assertEquals(emptyList<Any>(), repository.rows.value)
    }
}
