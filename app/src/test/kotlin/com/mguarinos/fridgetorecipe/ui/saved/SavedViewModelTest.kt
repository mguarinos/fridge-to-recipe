package com.mguarinos.fridgetorecipe.ui.saved

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SavedViewModelTest {
    private val first = savedRecipe(1, "Omelette")
    private val second = savedRecipe(2, "Soup")
    private val repository = FakeSavedRecipeRepository(first, second)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.list() = SavedListViewModel(repository).also { vm ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
    }

    @Test
    fun deleteThenUndoRestoresTheSameRow() = runTest {
        val vm = list()

        vm.delete(1)
        assertEquals(listOf(second), vm.state.value.recipes)
        assertEquals(first, vm.state.value.undoable)

        vm.undo(first)
        assertEquals(listOf(second, first), vm.state.value.recipes)
        assertNull(vm.state.value.undoable)
    }

    @Test
    fun severalDeletionsCanEachBeUndoneNewestFirst() = runTest {
        val vm = list()

        vm.delete(1)
        vm.delete(2)
        assertEquals(second, vm.state.value.undoable)

        vm.dismissUndo(2)
        assertEquals(first, vm.state.value.undoable)
    }

    @Test
    fun deletingFromTheDetailScreenIsOfferedForUndoOnTheList() = runTest {
        val detail = SavedDetailViewModel(repository, 2)
        assertEquals(SavedDetailUiState.Loaded(second), detail.state.value)

        detail.delete()

        assertEquals(SavedDetailUiState.Deleted, detail.state.value)
        assertEquals(second, list().state.value.undoable)
    }

    @Test
    fun missingRecipeIsReported() = runTest {
        assertEquals(SavedDetailUiState.NotFound, SavedDetailViewModel(repository, 99).state.value)
    }

    @Test
    fun storageFailuresAreShownAndNothingIsLost() = runTest {
        val vm = list()
        val detail = SavedDetailViewModel(repository, 1)
        repository.failing = true

        vm.delete(1)
        detail.delete()

        assertTrue(vm.state.value.failed)
        assertEquals(2, vm.state.value.recipes.size)
        assertEquals(SavedDetailUiState.Loaded(first, deleteFailed = true), detail.state.value)
    }

    @Test
    fun failedUndoCanBeRetried() = runTest {
        val vm = list()
        vm.delete(1)
        repository.failing = true

        vm.undo(first)

        assertEquals(first, vm.state.value.undoable)
    }
}
