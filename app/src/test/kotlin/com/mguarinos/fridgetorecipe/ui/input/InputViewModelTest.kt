package com.mguarinos.fridgetorecipe.ui.input

import androidx.lifecycle.SavedStateHandle
import com.mguarinos.fridgetorecipe.domain.ingredients.IngredientParser
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.AppSettings
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelStatus
import com.mguarinos.fridgetorecipe.ui.common.FakeModels
import com.mguarinos.fridgetorecipe.ui.common.InMemorySettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InputViewModelTest {
    private val settings = InMemorySettings(
        AppSettings(AppLanguage.FR, staples = listOf("sel", "eau"), avoid = listOf("arachides"), defaultMinutes = 45)
    )
    private val models = FakeModels()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) = InputViewModel(settings, models, saved)

    private fun InputViewModel.type(field: ChipField, text: String) {
        text.forEach { onDraftChange(field, draft(field) + it) }
    }

    @Test
    fun startsFromTheSettings() {
        val state = viewModel().state.value
        assertTrue(state.loaded)
        assertEquals(listOf("sel", "eau"), state.staples)
        assertEquals(listOf("arachides"), state.avoid)
        assertEquals(45, state.minutes)
        assertEquals(2, state.servings)
        assertEquals(AppLanguage.FR, state.language)
    }

    @Test
    fun typedSeparatorsMakeChips() {
        val vm = viewModel()
        vm.type(ChipField.INGREDIENTS, "eggs, milk;flour\nbut")
        assertEquals(listOf("eggs", "milk", "flour"), vm.state.value.ingredients)
        assertEquals("but", vm.draft(ChipField.INGREDIENTS))
        vm.commitDraft(ChipField.INGREDIENTS)
        assertEquals(listOf("eggs", "milk", "flour", "but"), vm.state.value.ingredients)
        assertEquals("", vm.draft(ChipField.INGREDIENTS))
    }

    @Test
    fun pastedListBecomesChipsCompletely() {
        val vm = viewModel()
        vm.onDraftChange(ChipField.INGREDIENTS, "eggs, milk, flour")
        assertEquals(listOf("eggs", "milk", "flour"), vm.state.value.ingredients)
        assertEquals("", vm.draft(ChipField.INGREDIENTS))
    }

    @Test
    fun editAndRemoveKeepTheOrder() {
        val vm = viewModel()
        vm.onDraftChange(ChipField.INGREDIENTS, "a, b, c")
        vm.replaceChip(ChipField.INGREDIENTS, 1, "x, y")
        assertEquals(listOf("a", "x", "y", "c"), vm.state.value.ingredients)
        vm.replaceChip(ChipField.INGREDIENTS, 0, "  ")
        vm.removeChip(ChipField.INGREDIENTS, 2)
        assertEquals(listOf("x", "y"), vm.state.value.ingredients)
    }

    @Test
    fun fullListKeepsTheDraftInsteadOfDroppingIt() {
        val vm = viewModel()
        vm.onDraftChange(ChipField.INGREDIENTS, (1..IngredientParser.MAX_CHIPS).joinToString(",") { "item $it" })
        vm.type(ChipField.INGREDIENTS, "extra,")
        assertEquals(IngredientParser.MAX_CHIPS, vm.state.value.ingredients.size)
        assertEquals("extra,", vm.draft(ChipField.INGREDIENTS))
    }

    @Test
    fun aFullAvoidListNeverSilentlyIgnoresAnotherFood() {
        val vm = viewModel()
        vm.onDraftChange(ChipField.INGREDIENTS, "eggs,")
        vm.onDraftChange(ChipField.AVOID, (1..IngredientParser.MAX_CHIPS).joinToString(",") { "item $it" })
        vm.onDraftChange(ChipField.AVOID, "sesame")
        assertFalse(vm.canGenerate(vm.state.value))
        assertNull(vm.buildRequest())
    }

    @Test
    fun minutesAndServingsAreClamped() {
        val vm = viewModel()
        vm.setMinutes(1)
        vm.setServings(99)
        assertEquals(5, vm.state.value.minutes)
        assertEquals(12, vm.state.value.servings)
        vm.setMinutes(500)
        vm.setServings(0)
        assertEquals(180, vm.state.value.minutes)
        assertEquals(1, vm.state.value.servings)
    }

    @Test
    fun generateNeedsIngredientsAndAnInstalledModel() {
        models.set(ModelCatalog.GEMMA3_1B_CPU, ModelStatus.NotInstalled)
        val vm = viewModel()
        vm.type(ChipField.INGREDIENTS, "eggs")
        assertFalse(vm.canGenerate(vm.state.value))

        models.set(ModelCatalog.GEMMA3_1B_CPU, FakeModels.INSTALLED)
        assertTrue(vm.canGenerate(vm.state.value))

        vm.onDraftChange(ChipField.INGREDIENTS, "")
        assertFalse(vm.canGenerate(vm.state.value))
    }

    @Test
    fun followsTheActiveModel() {
        models.set(ModelCatalog.GEMMA4_E2B_CPU, ModelStatus.NotInstalled)
        val vm = viewModel()
        assertTrue(vm.state.value.modelReady)
        settings.settings.value = settings.settings.value.copy(activeModelId = ModelCatalog.GEMMA4_E2B_CPU)
        assertFalse(vm.state.value.modelReady)
        assertEquals(ModelCatalog.byId(ModelCatalog.GEMMA4_E2B_CPU).displayNameRes, vm.state.value.modelNameRes)
    }

    @Test
    fun requestIncludesTextStillBeingTyped() {
        val vm = viewModel()
        vm.type(ChipField.INGREDIENTS, "eggs")
        vm.type(ChipField.AVOID, "sesame")
        vm.setServings(4)
        val request = requireNotNull(vm.buildRequest())
        assertEquals(listOf("eggs"), request.ingredients)
        assertEquals(listOf("arachides", "sesame"), request.avoid)
        assertEquals(listOf("sel", "eau"), request.staples)
        assertEquals(45, request.maxMinutes)
        assertEquals(4, request.servings)
        assertEquals(AppLanguage.FR, request.language)
    }

    @Test
    fun laterSettingsChangesApplyOnTopOfLocalEdits() {
        val vm = viewModel()
        vm.removeChip(ChipField.STAPLES, 1)
        vm.type(ChipField.AVOID, "sesame,")
        vm.setMinutes(20)

        settings.settings.value = settings.settings.value.copy(avoid = listOf("arachides", "lait"))
        assertEquals(listOf("lait", "arachides", "sesame"), vm.state.value.avoid)
        assertEquals(listOf("sel"), vm.state.value.staples)
        assertEquals(20, vm.state.value.minutes)

        settings.settings.value = settings.settings.value.copy(defaultMinutes = 60, avoid = listOf("lait"))
        assertEquals(60, vm.state.value.minutes)
        assertEquals(listOf("lait", "sesame"), vm.state.value.avoid)
    }

    @Test
    fun inputSurvivesProcessRecreation() {
        val saved = SavedStateHandle()
        viewModel(saved).apply {
            type(ChipField.INGREDIENTS, "eggs,mil")
            removeChip(ChipField.AVOID, 0)
            setServings(6)
        }
        val restored = viewModel(saved)
        assertEquals(listOf("eggs"), restored.state.value.ingredients)
        assertEquals("mil", restored.draft(ChipField.INGREDIENTS))
        assertEquals(emptyList<String>(), restored.state.value.avoid)
        assertEquals(6, restored.state.value.servings)
    }
}
