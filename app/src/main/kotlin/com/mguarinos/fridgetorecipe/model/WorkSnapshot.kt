package com.mguarinos.fridgetorecipe.model

import androidx.work.Data
import androidx.work.WorkInfo
import java.io.File
import java.util.UUID

/** The WorkManager state that, together with the files on disk, decides each model's status. */
data class WorkSnapshot(
    val downloads: List<WorkInfo> = emptyList(),
    val imports: List<WorkInfo> = emptyList(),
    val dismissed: Set<UUID> = emptySet()
) {
    fun statusOf(spec: ModelSpec, installed: File?, partBytes: Long): ModelStatus {
        if (installed != null) return ModelStatus.Installed(installed)
        imports.firstOrNull { !it.state.isFinished && it.progress.modelId == spec.id }?.let {
            return if (it.progress.verifying) {
                ModelStatus.Verifying
            } else {
                ModelStatus.Importing(it.progress.bytes, spec.sizeBytes)
            }
        }
        val own = downloads.filter { ModelWork.modelTag(spec.id) in it.tags }
        own.firstOrNull { !it.state.isFinished }?.let {
            return if (it.state == WorkInfo.State.RUNNING && it.progress.verifying) {
                ModelStatus.Verifying
            } else {
                // While waiting for the network or a retry, the part file shows how far it got.
                ModelStatus.Downloading(maxOf(it.progress.bytes, partBytes), spec.sizeBytes)
            }
        }
        val failed = (own + imports.filter { it.outputData.modelId == spec.id }).firstOrNull(::isShownFailure)
        return failed?.let { ModelStatus.Error(it.outputData.error) } ?: ModelStatus.NotInstalled
    }

    /** The failure of an import that never matched a model. */
    fun unmatchedImportError(): ModelError? =
        imports.firstOrNull { isShownFailure(it) && it.outputData.modelId == null }?.outputData?.error

    fun importRunning(): Boolean = imports.any { !it.state.isFinished }

    private fun isShownFailure(info: WorkInfo) = info.state == WorkInfo.State.FAILED && info.id !in dismissed

    private val Data.modelId get() = getString(ModelWork.KEY_MODEL_ID)
    private val Data.bytes get() = getLong(ModelWork.KEY_BYTES, 0)
    private val Data.verifying get() = getString(ModelWork.KEY_PHASE) == TransferPhase.VERIFYING.name
    private val Data.error
        get() = ModelError.entries.firstOrNull { it.name == getString(ModelWork.KEY_ERROR) } ?: ModelError.UNKNOWN
}
