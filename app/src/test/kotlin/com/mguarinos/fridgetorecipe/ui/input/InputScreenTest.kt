package com.mguarinos.fridgetorecipe.ui.input

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.App
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelStatus
import com.mguarinos.fridgetorecipe.ui.common.FakeModels
import com.mguarinos.fridgetorecipe.ui.common.InMemorySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class InputScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val settings = InMemorySettings(AppSettings(AppLanguage.EN, staples = listOf("salt")))
    private val models = FakeModels()
    private val requests = mutableListOf<RecipeRequest>()
    private var setupOpened = 0

    private fun show() {
        val vm = InputViewModel(settings, models, SavedStateHandle())
        compose.setContent {
            InputScreen(
                vm = vm,
                onGenerate = { requests += it },
                onOpenSaved = {},
                onOpenSettings = {},
                onOpenSetup = { setupOpened++ }
            )
        }
    }

    private fun field(field: ChipField = ChipField.INGREDIENTS) = compose.onNodeWithTag(InputTags.field(field))

    private fun generate() = compose.onNodeWithTag(InputTags.GENERATE)

    @Test
    fun addEditRemoveAndGenerate() {
        show()
        generate().assertIsNotEnabled()
        compose.onNodeWithText("salt").assertExists()

        field().performTextInput("eggs, milk, flour")
        field().performTextInput("butter")
        field().performImeAction()
        compose.onNodeWithContentDescription("Remove milk").performScrollTo().performClick()
        compose.onNodeWithText("milk").assertDoesNotExist()

        compose.onNodeWithText("flour").performScrollTo().performClick()
        compose.onNodeWithTag(InputTags.EDIT_FIELD).performTextReplacement("rice flour")
        compose.onNodeWithText("OK").performClick()

        compose.onNodeWithContentDescription("More time").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Fewer servings").performScrollTo().performClick()
        generate().assertIsEnabled().performClick()

        val request = requests.single()
        assertEquals(listOf("eggs", "rice flour", "butter"), request.ingredients)
        assertEquals(35, request.maxMinutes)
        assertEquals(1, request.servings)
        assertEquals(listOf("salt"), request.staples)
    }

    @Test
    fun factoryBuildsAViewModelFromTheAppContainer() {
        val container = ApplicationProvider.getApplicationContext<App>().container
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val vm = ViewModelProvider(activity, InputViewModel.factory(container))[InputViewModel::class.java]
        // The real settings store loads off the main thread.
        val deadline = System.currentTimeMillis() + 5_000
        while (!vm.state.value.loaded && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(vm.state.value.loaded)
    }

    @Test
    fun modelNotReadyDisablesGenerateAndOffersSetup() {
        models.set(ModelCatalog.GEMMA3_1B_CPU, ModelStatus.NotInstalled)
        show()
        field().performTextInput("eggs,")
        generate().assertIsNotEnabled()
        compose.onNodeWithText("Set up the model").performScrollTo().performClick()
        assertEquals(1, setupOpened)

        models.set(ModelCatalog.GEMMA3_1B_CPU, FakeModels.INSTALLED)
        generate().assertIsEnabled()
    }
}
