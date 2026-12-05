package com.mguarinos.fridgetorecipe.data.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedRecipeDao {
    @Query("SELECT * FROM saved_recipes ORDER BY createdAtEpochMs DESC, id DESC")
    fun observeAll(): Flow<List<SavedRecipeEntity>>

    @Query("SELECT * FROM saved_recipes WHERE id = :id")
    suspend fun get(id: Long): SavedRecipeEntity?

    /** An id of 0 gets a new id; ids of deleted rows are never handed out again. */
    @Insert
    suspend fun insert(entity: SavedRecipeEntity): Long

    /** Puts a deleted row back under its own id; repeating it is harmless. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun restore(entity: SavedRecipeEntity)

    @Query("DELETE FROM saved_recipes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Transaction
    suspend fun delete(id: Long): SavedRecipeEntity? = get(id)?.also { deleteById(id) }
}
