package com.mguarinos.fridgetorecipe.ui.results

import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.Recipe
import com.mguarinos.fridgetorecipe.domain.model.ValidatedRecipe
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ResultsFormattingTest {
    private val model = StatValue.Plain("m")

    private fun rows(stats: GenerationStats, locale: Locale = Locale.US) =
        statRows(stats, model, locale).associate { it.label to it.value }

    @Test
    fun missingValuesAreUnavailable() {
        val rows = rows(GenerationStats("m", BackendKind.CPU))
        val unavailable = rows.filterValues { it == StatValue.Unavailable }.keys
        assertEquals(
            setOf(
                R.string.recipes_stat_load,
                R.string.recipes_stat_native_init,
                R.string.recipes_stat_prefill_tokens,
                R.string.recipes_stat_prefill_speed,
                R.string.recipes_stat_decode_tokens,
                R.string.recipes_stat_decode_speed,
                R.string.recipes_stat_native_ttft,
                R.string.recipes_stat_wall_ttft,
                R.string.recipes_stat_context,
                R.string.recipes_stat_memory,
                R.string.recipes_stat_thermal_start,
                R.string.recipes_stat_thermal_end,
                R.string.recipes_stat_battery
            ),
            unavailable
        )
        assertEquals(StatValue.Resource(R.string.recipes_start_warm), rows[R.string.recipes_stat_start])
    }

    @Test
    fun everyValueIsFormattedForTheLocale() {
        val stats = GenerationStats(
            modelId = "m",
            backend = BackendKind.NPU,
            engineLoadMs = 2500,
            coldStart = true,
            nativeInitSeconds = 1.5,
            prefillTokens = 1200,
            prefillTokensPerSecond = 300.25,
            decodeTokens = 200,
            decodeTokensPerSecond = 20.0,
            nativeTimeToFirstTokenSeconds = 0.5,
            timeToFirstChunkMs = 600,
            totalTimeMs = 12000,
            chunkCount = 40,
            outputChars = 900,
            contextTokens = 1400,
            peakMemoryBytes = 512L * 1024 * 1024,
            thermalStatusStart = 0,
            thermalStatusEnd = 42,
            batteryTemperatureCelsius = 31.4
        )
        val rows = rows(stats, Locale.FRANCE)
        assertEquals(19, rows.size)
        assertEquals(0, rows.values.count { it == StatValue.Unavailable })
        assertEquals(StatValue.Measure(R.string.recipes_unit_s, "1,50"), rows[R.string.recipes_stat_native_init])
        assertEquals(StatValue.Measure(R.string.recipes_unit_mib, "512"), rows[R.string.recipes_stat_memory])
        assertEquals(StatValue.Measure(R.string.recipes_unit_celsius, "31,4"), rows[R.string.recipes_stat_battery])
        assertEquals(StatValue.Resource(R.string.recipes_backend_npu), rows[R.string.recipes_stat_backend])
        assertEquals(StatValue.Resource(R.string.recipes_thermal_none), rows[R.string.recipes_stat_thermal_start])
        assertEquals(StatValue.Plain("42"), rows[R.string.recipes_stat_thermal_end])
    }

    @Test
    fun flagsUnexpectedIngredientsRegardlessOfCase() {
        val validated = ValidatedRecipe(Recipe("t", used = listOf("Eggs", "Truffle ")), listOf("truffle", "saffron"))
        assertEquals(listOf("Eggs" to false, "Truffle " to true, "saffron" to true), usedIngredients(validated))
    }
}
