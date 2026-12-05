package com.mguarinos.fridgetorecipe.data.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface RunStatsDao {
    @Query("SELECT * FROM run_stats ORDER BY createdAtEpochMs DESC, id DESC")
    fun observeAll(): Flow<List<RunStatsEntity>>

    @Insert
    suspend fun insert(entity: RunStatsEntity)

    @Query(
        "DELETE FROM run_stats WHERE id NOT IN " +
            "(SELECT id FROM run_stats ORDER BY createdAtEpochMs DESC, id DESC LIMIT :keep)"
    )
    suspend fun trim(keep: Int)

    @Transaction
    suspend fun insertAndTrim(entity: RunStatsEntity, keep: Int) {
        insert(entity)
        trim(keep)
    }

    @Query("DELETE FROM run_stats")
    suspend fun clear()
}
