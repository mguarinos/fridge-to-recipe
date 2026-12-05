package com.mguarinos.fridgetorecipe.data

import android.content.Context
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mguarinos.fridgetorecipe.data.db.AppDatabase
import com.mguarinos.fridgetorecipe.data.db.buildAppDatabase
import com.mguarinos.fridgetorecipe.data.stats.MAX_RUN_RECORDS
import com.mguarinos.fridgetorecipe.data.stats.RoomRunStatsRepository
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunSource
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RunStatsRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = MutableClock()
    private lateinit var database: AppDatabase

    private val full = GenerationStats(
        modelId = "gemma4-e2b-npu-g5",
        backend = BackendKind.NPU,
        engineLoadMs = 1234,
        coldStart = true,
        nativeInitSeconds = 1.5,
        prefillTokens = 200,
        prefillTokensPerSecond = 812.25,
        decodeTokens = 400,
        decodeTokensPerSecond = 21.75,
        nativeTimeToFirstTokenSeconds = 0.42,
        timeToFirstChunkMs = 480,
        totalTimeMs = 19_000,
        chunkCount = 390,
        outputChars = 1600,
        contextTokens = 600,
        peakMemoryBytes = 3_500_000_000,
        thermalStatusStart = 0,
        thermalStatusEnd = 2,
        batteryTemperatureCelsius = 31.5
    )
    private val sparse = GenerationStats(modelId = "gemma3-1b-cpu", backend = BackendKind.CPU)

    @Before
    fun open() {
        database = buildAppDatabase(context, AndroidSQLiteDriver(), context.getDatabasePath("test.db").absolutePath)
    }

    @After
    fun close() = database.close()

    private fun repository(maxRecords: Int = MAX_RUN_RECORDS) =
        RoomRunStatsRepository(database.runStats(), clock, maxRecords)

    @Test
    fun everyFieldAndEveryNullSurvivesReopening() = runBlocking {
        repository().add(full, RunSource.RECIPES)
        clock.now += 1
        repository().add(sparse, RunSource.EVALUATION)
        database.close()
        open()

        val records = repository().observeAll().first()

        assertEquals(listOf(sparse, full), records.map { it.stats })
        assertEquals(listOf(RunSource.EVALUATION, RunSource.RECIPES), records.map { it.source })
        assertEquals(Instant.ofEpochMilli(clock.now), records.first().createdAt)
    }

    @Test
    fun nonFiniteNativeValuesAreKept() = runBlocking {
        val odd = sparse.copy(decodeTokensPerSecond = Double.POSITIVE_INFINITY, nativeInitSeconds = Double.NaN)

        repository().add(odd, RunSource.DIAGNOSTICS)

        assertEquals(odd, repository().observeAll().first().single().stats)
    }

    @Test
    fun historyKeepsOnlyTheNewestRecords() = runBlocking {
        val repository = repository(maxRecords = 3)
        repeat(5) {
            clock.now += 1
            repository.add(sparse.copy(chunkCount = it), RunSource.RECIPES)
        }

        assertEquals(listOf(4, 3, 2), repository.observeAll().first().map { it.stats.chunkCount })
    }

    @Test
    fun defaultLimitIsFiveHundred() = runBlocking {
        val repository = repository()
        repeat(502) { repository.add(sparse.copy(chunkCount = it), RunSource.EVALUATION) }

        val records = repository.observeAll().first()

        assertEquals(500, records.size)
        assertEquals(501, records.first().stats.chunkCount)
        assertEquals(2, records.last().stats.chunkCount)
    }

    @Test
    fun clearEmptiesTheHistory() = runBlocking {
        repository().add(full, RunSource.RECIPES)

        repository().clear()

        assertEquals(0, repository().observeAll().first().size)
    }
}
