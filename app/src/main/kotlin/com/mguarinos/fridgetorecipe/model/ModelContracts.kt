package com.mguarinos.fridgetorecipe.model

import android.net.Uri
import androidx.annotation.StringRes
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class ModelSpec(
    val id: String,
    val family: String,
    @StringRes val displayNameRes: Int,
    val hfRepo: String,
    /** Pinned commit hash, never "main". */
    val revision: String,
    val fileName: String,
    val sizeBytes: Long,
    /** Empty only when a gated repo hides it; it is then resolved with the user's token at [revision]. */
    val sha256: String,
    val backend: BackendKind,
    val requiredNpuVariant: String?,
    val gated: Boolean,
    val licenceUrl: String,
    val minTotalRamBytes: Long,
    val experimental: Boolean
)

sealed interface ModelStatus {
    data object NotInstalled : ModelStatus
    data class Downloading(val bytes: Long, val total: Long) : ModelStatus
    data class Importing(val bytes: Long, val total: Long) : ModelStatus
    data object Verifying : ModelStatus
    data class Installed(val file: File) : ModelStatus
    data class Error(val error: ModelError) : ModelStatus
}

enum class ModelError {
    LICENCE_NOT_ACCEPTED,
    BAD_TOKEN,
    NO_SPACE,
    HASH_MISMATCH,
    SIZE_MISMATCH,
    NETWORK,
    WRONG_FILE,
    UNSUPPORTED_DEVICE,
    UNKNOWN
}

interface ModelRepository {
    fun status(modelId: String): StateFlow<ModelStatus>

    /** Set when an import fails before it can be matched to a model; null otherwise. */
    val importError: StateFlow<ModelError?>

    /** Uses the stored token and the Wi-Fi-only setting. */
    fun startDownload(modelId: String)
    fun cancelDownload(modelId: String)

    /** Detects the matching [ModelSpec] by size and SHA-256. */
    fun startImport(uri: Uri)
    fun installedFile(modelId: String): File?

    /** Callers unload the engine first. */
    suspend fun delete(modelId: String)
}

interface TokenStore {
    suspend fun save(token: CharArray)
    suspend fun read(): CharArray?
    suspend fun clear()
    val hasToken: Flow<Boolean>
}
