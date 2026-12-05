package com.mguarinos.fridgetorecipe.model.storage

import android.annotation.SuppressLint
import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelException
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import java.io.IOException

private const val MIB = 1024L * 1024L
private const val HEADROOM_BYTES = 512 * MIB
private const val MINIMUM_FREE_BYTES = 1024 * MIB
private const val EXHAUSTED_BYTES = 8 * MIB

fun interface StorageChecker {
    fun freeBytes(): Long
}

/** Free space of the volume holding [directory] or its closest existing parent. */
class FileStorageChecker(private val directory: File) : StorageChecker {
    @SuppressLint("UsableSpace")
    override fun freeBytes(): Long = generateSequence(directory) { it.parentFile }
        .firstOrNull { it.exists() }
        ?.usableSpace ?: 0L
}

/**
 * Free space needed to fetch [spec] when [alreadyBytes] of it are on disk: what remains plus 512 MB,
 * where a fresh start never needs less than 1 GB.
 */
fun requiredFreeBytes(spec: ModelSpec, alreadyBytes: Long = 0): Long {
    val fresh = maxOf(spec.sizeBytes + HEADROOM_BYTES, MINIMUM_FREE_BYTES)
    return (fresh - alreadyBytes).coerceAtLeast(HEADROOM_BYTES)
}

fun StorageChecker.require(spec: ModelSpec, alreadyBytes: Long = 0) {
    if (freeBytes() < requiredFreeBytes(spec, alreadyBytes)) throw ModelException(ModelError.NO_SPACE, spec.id)
}

/** True when a failed write was caused by a full disk. */
fun StorageChecker.isOutOfSpace(error: IOException): Boolean {
    val message = error.message.orEmpty()
    return "ENOSPC" in message || "No space left" in message || freeBytes() < EXHAUSTED_BYTES
}
