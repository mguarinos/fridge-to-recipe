package com.mguarinos.fridgetorecipe.ui.diagnostics

import com.mguarinos.fridgetorecipe.llm.EngineState
import com.mguarinos.fridgetorecipe.llm.NpuProbeResult

/** Plain-text technical report for bug reports; field names are deliberately not translated. */
internal fun diagnosticsReport(state: DiagnosticsUiState, errorText: String?): String = buildString {
    val device = state.device
    appendLine("soc_manufacturer: ${device.socManufacturer}")
    appendLine("soc_model: ${device.socModel}")
    appendLine("npu_variant: ${device.npuVariant ?: "none"}")
    appendLine("total_ram_bytes: ${device.totalRamBytes}")
    appendLine("installed_models: ${state.installed.joinToString { it.id }.ifEmpty { "none" }}")
    val engine = when (val value = state.engine) {
        EngineState.Unloaded -> "unloaded"
        is EngineState.Loading -> "loading ${value.modelId}"
        is EngineState.Ready -> "ready ${value.modelId} ${value.backend} load_ms=${value.loadTimeMs}"
        is EngineState.Failed -> "failed ${value.modelId}: ${value.error.message}"
    }
    appendLine("engine: $engine")
    state.npu.forEach { row ->
        val result = when (val value = row.result) {
            null -> "not run"
            NpuProbeResult.NotApplicable -> "not applicable"
            NpuProbeResult.Passed -> "passed"
            is NpuProbeResult.Failed -> "failed: ${value.message}"
        }
        appendLine("npu_self_test ${row.spec.id}: $result")
    }
    state.stats?.let { stats ->
        appendLine("--- last run")
        CSV_FIELDS.forEach { (name, value) -> appendLine("$name: ${value(stats) ?: "unavailable"}") }
    }
    errorText?.let { appendLine("error: $it") }
    if (state.output.isNotEmpty()) {
        appendLine("--- raw output")
        appendLine(state.output)
    }
}
