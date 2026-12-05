package com.mguarinos.fridgetorecipe.model

import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.llm.DeviceProfile

/**
 * Values read from the Hugging Face API on 2026-12-05
 * (/api/models/<repo> and /api/models/<repo>/tree/<revision>).
 */
object ModelCatalog {
    const val GEMMA3_1B_CPU = "gemma3-1b-cpu"
    const val GEMMA4_E2B_NPU_G5 = "gemma4-e2b-npu-g5"
    const val GEMMA4_E2B_CPU = "gemma4-e2b-cpu"

    private const val GIB = 1024L * 1024L * 1024L
    private const val GEMMA3_REPO = "litert-community/Gemma3-1B-IT"
    private const val GEMMA4_REPO = "litert-community/gemma-4-E2B-it-litert-lm"
    private const val GEMMA3_REVISION = "a9bd85643f05cdb1e5cd5af7ba4e74b0e8210ca0"
    private const val GEMMA4_REVISION = "2e12bfd869b2962984f97a1f2a26807316d534cc"

    val all: List<ModelSpec> = listOf(
        ModelSpec(
            id = GEMMA3_1B_CPU,
            family = "gemma3",
            displayNameRes = R.string.model_gemma3_1b_cpu,
            hfRepo = GEMMA3_REPO,
            revision = GEMMA3_REVISION,
            fileName = "Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm",
            sizeBytes = 584_417_280L,
            sha256 = "",
            backend = BackendKind.CPU,
            requiredNpuVariant = null,
            gated = true,
            licenceUrl = "https://ai.google.dev/gemma/terms",
            minTotalRamBytes = 3 * GIB,
            experimental = false
        ),
        ModelSpec(
            id = GEMMA4_E2B_NPU_G5,
            family = "gemma4",
            displayNameRes = R.string.model_gemma4_e2b_npu,
            hfRepo = GEMMA4_REPO,
            revision = GEMMA4_REVISION,
            fileName = "gemma-4-E2B-it_Google_Tensor_G5.litertlm",
            sizeBytes = 3_206_299_658L,
            sha256 = "72d056066f34362adcecf6b76995de67ad899f6f33dfe9079593c1acd2984191",
            backend = BackendKind.NPU,
            requiredNpuVariant = "Google_Tensor_G5",
            gated = false,
            licenceUrl = "https://ai.google.dev/gemma/docs/gemma_4_license",
            minTotalRamBytes = 7 * GIB,
            experimental = true
        ),
        ModelSpec(
            id = GEMMA4_E2B_CPU,
            family = "gemma4",
            displayNameRes = R.string.model_gemma4_e2b_cpu,
            hfRepo = GEMMA4_REPO,
            revision = GEMMA4_REVISION,
            fileName = "gemma-4-E2B-it.litertlm",
            sizeBytes = 2_588_147_712L,
            sha256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
            backend = BackendKind.CPU,
            requiredNpuVariant = null,
            gated = false,
            licenceUrl = "https://ai.google.dev/gemma/docs/gemma_4_license",
            minTotalRamBytes = 7 * GIB,
            experimental = false
        )
    )

    fun availableFor(device: DeviceProfile): List<ModelSpec> = all.filter { spec ->
        (spec.requiredNpuVariant == null || spec.requiredNpuVariant == device.npuVariant) &&
            device.totalRamBytes >= spec.minTotalRamBytes
    }

    fun byId(id: String): ModelSpec = all.first { it.id == id }
}
