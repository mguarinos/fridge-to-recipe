package com.mguarinos.fridgetorecipe.data.stats

import com.mguarinos.fridgetorecipe.data.RunStatsRepository
import com.mguarinos.fridgetorecipe.data.db.RunStatsDao
import com.mguarinos.fridgetorecipe.data.db.RunStatsEntity
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunRecord
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

internal const val MAX_RUN_RECORDS = 500

private val json = Json {
    ignoreUnknownKeys = true
    // A runtime may report NaN or infinity (for example a rate over zero time); keep it as reported.
    allowSpecialFloatingPointValues = true
}

internal class RoomRunStatsRepository(
    private val dao: RunStatsDao,
    private val clock: Clock = Clock.systemUTC(),
    private val maxRecords: Int = MAX_RUN_RECORDS
) : RunStatsRepository {

    override fun observeAll(): Flow<List<RunRecord>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun add(stats: GenerationStats, source: RunSource) = dao.insertAndTrim(
        RunStatsEntity(
            createdAtEpochMs = clock.millis(),
            source = source.name,
            statsJson = json.encodeToString(stats)
        ),
        keep = maxRecords
    )

    override suspend fun clear() = dao.clear()
}

private fun RunStatsEntity.toDomain() = RunRecord(
    id = id,
    createdAt = Instant.ofEpochMilli(createdAtEpochMs),
    source = RunSource.valueOf(source),
    stats = json.decodeFromString<GenerationStats>(statsJson)
)
