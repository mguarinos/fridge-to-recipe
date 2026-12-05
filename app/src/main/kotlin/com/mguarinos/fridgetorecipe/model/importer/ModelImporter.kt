package com.mguarinos.fridgetorecipe.model.importer

import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelException
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.TransferPhase
import com.mguarinos.fridgetorecipe.model.download.ModelDownloader
import com.mguarinos.fridgetorecipe.model.storage.ModelStorage
import com.mguarinos.fridgetorecipe.model.storage.StorageChecker
import com.mguarinos.fridgetorecipe.model.storage.isOutOfSpace
import com.mguarinos.fridgetorecipe.model.storage.require
import com.mguarinos.fridgetorecipe.model.verify.BUFFER_BYTES
import com.mguarinos.fridgetorecipe.model.verify.ExpectedHashResolver
import com.mguarinos.fridgetorecipe.model.verify.Sha256
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A file offered for import. [size] is null when the provider does not report it. */
class ImportSource(val size: Long?, val open: () -> InputStream)

/** [copied] is false when the model was already installed and the source was not read. */
data class ImportResult(val spec: ModelSpec, val copied: Boolean)

typealias ImportProgressListener = suspend (spec: ModelSpec?, phase: TransferPhase, bytes: Long, total: Long) -> Unit

/** Copies a user-provided file into app storage, identifying the model by size and then SHA-256. */
class ModelImporter(
    private val specs: List<ModelSpec>,
    private val supported: () -> List<ModelSpec>,
    private val storage: ModelStorage,
    private val hashes: ExpectedHashResolver,
    private val space: StorageChecker,
    private val downloader: ModelDownloader
) {
    /** [key] names the temporary file. Throws [ModelException]. */
    suspend fun import(
        source: ImportSource,
        key: String,
        onProgress: ImportProgressListener = { _, _, _, _ -> }
    ): ImportResult = withContext(Dispatchers.IO) {
        // With a known size, everything that can fail early is checked before copying gigabytes.
        val announced = source.size?.let { match(it) }
        var expected: String? = null
        if (announced != null) {
            if (storage.installedFile(announced) != null) return@withContext ImportResult(announced, copied = false)
            onProgress(announced, TransferPhase.TRANSFERRING, 0, announced.sizeBytes)
            expected = hashes.resolve(announced)
            space.require(announced)
        }
        val part = storage.importPart(key)
        try {
            val (length, actual) = copy(source, part, announced, onProgress)
            val spec = announced ?: match(length)
            if (length != spec.sizeBytes) throw ModelException(ModelError.SIZE_MISMATCH, spec.id)
            onProgress(spec, TransferPhase.VERIFYING, length, length)
            if (actual != (expected ?: hashes.resolve(spec))) throw ModelException(ModelError.HASH_MISMATCH, spec.id)
            downloader.locked(spec.id) { install(spec, part) }
            ImportResult(spec, copied = true)
        } finally {
            part.delete()
        }
    }

    private fun match(size: Long): ModelSpec {
        val spec = specs.firstOrNull { it.sizeBytes == size } ?: throw ModelException(ModelError.WRONG_FILE)
        // Reported without a model id because unsupported models are not listed in setup.
        if (supported().none { it.id == spec.id }) throw ModelException(ModelError.UNSUPPORTED_DEVICE)
        return spec
    }

    private suspend fun copy(
        source: ImportSource,
        part: File,
        announced: ModelSpec?,
        onProgress: ImportProgressListener
    ): Pair<Long, String> {
        val limit = announced?.sizeBytes ?: specs.maxOf { it.sizeBytes }
        val sha = Sha256()
        var total = 0L
        read(announced) { source.open() }.use { input ->
            write(announced) {
                part.parentFile?.mkdirs()
                FileOutputStream(part)
            }.use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    coroutineContext.ensureActive()
                    val count = read(announced) { input.read(buffer) }
                    if (count < 0) break
                    total += count
                    if (total > limit) throw ModelException(ModelError.WRONG_FILE, announced?.id)
                    write(announced) { output.write(buffer, 0, count) }
                    sha.update(buffer, count)
                    onProgress(announced, TransferPhase.TRANSFERRING, total, announced?.sizeBytes ?: 0)
                }
                write(announced) { output.fd.sync() }
            }
        }
        return total to sha.hex()
    }

    /** The source may be a cloud document provider, so a failed read is reported apart from a full disk. */
    private inline fun <T> read(spec: ModelSpec?, block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw ModelException(ModelError.UNKNOWN, spec?.id, cause = e)
    } catch (e: SecurityException) {
        throw ModelException(ModelError.UNKNOWN, spec?.id, cause = e)
    }

    private inline fun <T> write(spec: ModelSpec?, block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        val error = if (space.isOutOfSpace(e)) ModelError.NO_SPACE else ModelError.UNKNOWN
        throw ModelException(error, spec?.id, cause = e)
    }

    private fun install(spec: ModelSpec, part: File) {
        val target = storage.modelFile(spec)
        target.parentFile?.mkdirs()
        if (!part.renameTo(target)) throw ModelException(ModelError.UNKNOWN, spec.id)
        storage.downloadPart(spec).delete()
    }
}
