package com.mguarinos.fridgetorecipe.data.db

import android.content.Context
import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers

@Database(entities = [SavedRecipeEntity::class, RunStatsEntity::class], version = 1)
@ColumnTypeConverters(StringListConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun savedRecipes(): SavedRecipeDao

    abstract fun runStats(): RunStatsDao
}

private const val DATABASE_NAME = "fridge-to-recipe.db"

/** The [driver] is a parameter because the bundled SQLite library of the app only covers Android. */
internal fun buildAppDatabase(context: Context, driver: SQLiteDriver, name: String = DATABASE_NAME): AppDatabase =
    Room.databaseBuilder<AppDatabase>(context.applicationContext, name)
        .setDriver(driver)
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

private val databases = mutableMapOf<String, AppDatabase>()

/**
 * The one database of this process. Keyed by file path: an app has a single path, while each
 * Robolectric test gets its own data directory and must not inherit another test's instance.
 */
internal fun appDatabase(context: Context): AppDatabase = synchronized(databases) {
    databases.getOrPut(context.applicationContext.getDatabasePath(DATABASE_NAME).absolutePath) {
        buildAppDatabase(context, BundledSQLiteDriver())
    }
}
