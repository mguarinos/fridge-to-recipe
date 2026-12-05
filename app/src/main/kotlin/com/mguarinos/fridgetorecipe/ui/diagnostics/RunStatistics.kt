package com.mguarinos.fridgetorecipe.ui.diagnostics

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.domain.model.GenerationStats
import com.mguarinos.fridgetorecipe.domain.model.RunRecord

/** Every statistics field with its stable export name, in export order. */
internal val CSV_FIELDS: List<Pair<String, (GenerationStats) -> Any?>> = listOf(
    "model_id" to { it.modelId },
    "backend" to { it.backend.name },
    "engine_load_ms" to { it.engineLoadMs },
    "cold_start" to { it.coldStart },
    "native_init_s" to { it.nativeInitSeconds },
    "prefill_tokens" to { it.prefillTokens },
    "prefill_tokens_per_s" to { it.prefillTokensPerSecond },
    "decode_tokens" to { it.decodeTokens },
    "decode_tokens_per_s" to { it.decodeTokensPerSecond },
    "native_ttft_s" to { it.nativeTimeToFirstTokenSeconds },
    "first_chunk_ms" to { it.timeToFirstChunkMs },
    "total_ms" to { it.totalTimeMs },
    "chunks" to { it.chunkCount },
    "chunks_per_s" to { chunksPerSecond(it) },
    "output_chars" to { it.outputChars },
    "context_tokens" to { it.contextTokens },
    "peak_pss_bytes" to { it.peakMemoryBytes },
    "thermal_start" to { it.thermalStatusStart },
    "thermal_end" to { it.thermalStatusEnd },
    "battery_temp_c" to { it.batteryTemperatureCelsius }
)

private const val MILLIS_PER_SECOND = 1000.0

/** Chunks over the whole call; null for a call too short to time. */
internal fun chunksPerSecond(stats: GenerationStats): Double? = if (stats.totalTimeMs > 0 && stats.chunkCount > 0) {
    stats.chunkCount * MILLIS_PER_SECOND / stats.totalTimeMs
} else {
    null
}

/** One header line and one line per run. An unavailable value is an empty cell. */
internal fun runsToCsv(runs: List<RunRecord>): String = buildString {
    append((listOf("id", "created_at", "source") + CSV_FIELDS.map { it.first }).joinToString(","))
    append('\n')
    runs.forEach { run ->
        val cells = listOf<Any?>(run.id, run.createdAt, run.source.name) + CSV_FIELDS.map { it.second(run.stats) }
        append(cells.joinToString(",") { csvCell(it) })
        append('\n')
    }
}

private fun csvCell(value: Any?): String {
    val text = value?.toString().orEmpty()
    return if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
        "\"" + text.replace("\"", "\"\"") + "\""
    } else {
        text
    }
}

/** Averages over the runs that reported each value; null when none did. */
data class RunSummary(
    val modelId: String,
    val backend: BackendKind,
    val runs: Int,
    val engineLoadMs: Double?,
    val timeToFirstChunkMs: Double?,
    val nativeTimeToFirstTokenSeconds: Double?,
    val totalTimeMs: Double?,
    val prefillTokensPerSecond: Double?,
    val decodeTokensPerSecond: Double?,
    val chunksPerSecond: Double?,
    val peakMemoryBytes: Double?
)

internal fun summarise(runs: List<RunRecord>): List<RunSummary> = runs
    .map { it.stats }
    .groupBy { it.modelId to it.backend }
    .map { (group, stats) ->
        fun mean(value: (GenerationStats) -> Number?): Double? =
            stats.mapNotNull { value(it)?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
        RunSummary(
            modelId = group.first,
            backend = group.second,
            runs = stats.size,
            // Warm calls repeat their engine's load time, so only cold ones count each load once.
            engineLoadMs = mean { if (it.coldStart) it.engineLoadMs else null },
            timeToFirstChunkMs = mean { it.timeToFirstChunkMs },
            nativeTimeToFirstTokenSeconds = mean { it.nativeTimeToFirstTokenSeconds },
            totalTimeMs = mean { it.totalTimeMs },
            prefillTokensPerSecond = mean { it.prefillTokensPerSecond },
            decodeTokensPerSecond = mean { it.decodeTokensPerSecond },
            chunksPerSecond = mean { chunksPerSecond(it) },
            peakMemoryBytes = mean { it.peakMemoryBytes }
        )
    }
    .sortedWith(compareBy({ it.modelId }, { it.backend }))
