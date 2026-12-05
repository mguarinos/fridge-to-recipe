package com.mguarinos.fridgetorecipe.data.db

import androidx.room3.Entity
import androidx.room3.PrimaryKey

/**
 * One row of the statistics history. [statsJson] is the serialized `GenerationStats`, so every field
 * of the contract is kept, and a field added later (with a default) needs no schema migration.
 */
@Entity(tableName = "run_stats")
data class RunStatsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAtEpochMs: Long,
    val source: String,
    val statsJson: String
)
