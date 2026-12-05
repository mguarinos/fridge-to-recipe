package com.mguarinos.fridgetorecipe.data

import android.content.Context
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.mguarinos.fridgetorecipe.data.db.AppDatabase
import com.mguarinos.fridgetorecipe.data.db.buildAppDatabase
import com.mguarinos.fridgetorecipe.data.recipes.RoomSavedRecipeRepository
import com.mguarinos.fridgetorecipe.domain.model.AppLanguage
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.RecipeRequest
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the framework SQLite driver: the app's bundled one has no native library for the host JVM. */
@RunWith(AndroidJUnit4::class)
class SavedRecipeRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = MutableClock()
    private lateinit var database: AppDatabase
    private lateinit var repository: RoomSavedRecipeRepository

    private val recipe = Recipe(
        title = "Crêpes à l'œuf, \"maison\"",
        used = listOf("œufs", "farine, T55"),
        missing = listOf("lait"),
        steps = listOf("Mélanger.", "Cuire à feu moyen [2 min]."),
        minutes = 20
    )
    private val request = RecipeRequest(
        ingredients = listOf("œufs", "farine, T55"),
        maxMinutes = 30,
        servings = 2,
        avoid = listOf("noix"),
        staples = listOf("sel"),
        language = AppLanguage.FR
    )

    @Before
    fun open() {
        database = buildAppDatabase(context, AndroidSQLiteDriver(), context.getDatabasePath("test.db").absolutePath)
        repository = RoomSavedRecipeRepository(database.savedRecipes(), clock)
    }

    @After
    fun close() = database.close()

    @Test
    fun saveThenGetReturnsEveryField() = runBlocking {
        val id = repository.save(recipe, request, "gemma3-1b-cpu")

        val saved = repository.get(id)!!

        assertEquals(recipe, saved.recipe)
        assertEquals(AppLanguage.FR, saved.language)
        assertEquals("gemma3-1b-cpu", saved.modelId)
        assertEquals(request.ingredients, saved.inputIngredients)
        assertEquals(Instant.ofEpochMilli(clock.now), saved.createdAt)
    }

    @Test
    fun unknownIdReturnsNull() = runBlocking {
        assertNull(repository.get(42))
        assertNull(repository.delete(42))
    }

    @Test
    fun observeAllEmitsNewestFirstAndFollowsChanges() = runBlocking {
        repository.observeAll().test {
            assertEquals(emptyList<String>(), awaitItem().map { it.recipe.title })
            repository.save(recipe.copy(title = "first"), request, "m")
            assertEquals(listOf("first"), awaitItem().map { it.recipe.title })
            clock.now += 1_000
            val second = repository.save(recipe.copy(title = "second"), request, "m")
            assertEquals(listOf("second", "first"), awaitItem().map { it.recipe.title })
            repository.delete(second)
            assertEquals(listOf("first"), awaitItem().map { it.recipe.title })
        }
    }

    @Test
    fun deleteReturnsTheRowAndRestoreKeepsIdAndPosition() = runBlocking {
        val first = repository.save(recipe.copy(title = "first"), request, "m")
        clock.now += 1_000
        repository.save(recipe.copy(title = "second"), request, "m")
        val before = repository.observeAll().first()

        val deleted = repository.delete(first)!!
        assertEquals(first, deleted.id)
        assertNull(repository.get(first))

        repository.restore(deleted)
        repository.restore(deleted)

        assertEquals(before, repository.observeAll().first())
    }

    @Test
    fun deletedIdsAreNotReused() = runBlocking {
        val first = repository.save(recipe, request, "m")
        val deleted = repository.delete(first)!!

        val next = repository.save(recipe.copy(title = "next"), request, "m")
        repository.restore(deleted)

        assertNotEquals(first, next)
        assertEquals(2, repository.observeAll().first().size)
    }

    @Test
    fun dataSurvivesClosingAndReopeningTheDatabase() = runBlocking {
        val id = repository.save(recipe, request, "m")
        val saved = repository.get(id)
        database.close()

        open()

        assertEquals(saved, repository.get(id))
    }
}
