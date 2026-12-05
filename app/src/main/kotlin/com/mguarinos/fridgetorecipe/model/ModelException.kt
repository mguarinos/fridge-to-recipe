package com.mguarinos.fridgetorecipe.model

/**
 * A model could not be downloaded or imported. [retryable] marks transient failures.
 * [modelId] is null when the file could not be matched to a catalog entry.
 * Messages must never contain tokens or signed URLs.
 */
class ModelException(
    val error: ModelError,
    val modelId: String? = null,
    val retryable: Boolean = false,
    cause: Throwable? = null
) : Exception("Model operation failed: $error", cause)
