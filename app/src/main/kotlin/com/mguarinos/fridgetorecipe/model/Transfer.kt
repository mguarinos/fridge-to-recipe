package com.mguarinos.fridgetorecipe.model

/** Stage of a download or import, published as WorkManager progress. */
enum class TransferPhase { TRANSFERRING, VERIFYING }

/** Names of the unique works, tags and data keys shared by the workers and the repository. */
object ModelWork {
    const val DOWNLOAD_TAG = "model-download"
    const val IMPORT_TAG = "model-import"
    const val PICKER_IMPORT_NAME = "model-import"

    fun downloadName(modelId: String) = "$DOWNLOAD_TAG-$modelId"
    fun modelTag(modelId: String) = "model:$modelId"

    const val KEY_MODEL_ID = "modelId"
    const val KEY_PHASE = "phase"
    const val KEY_BYTES = "bytes"
    const val KEY_TOTAL = "total"
    const val KEY_ERROR = "error"
    const val KEY_URI = "uri"
    const val KEY_DELETE_SOURCE = "deleteSource"
}
