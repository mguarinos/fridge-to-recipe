package com.mguarinos.fridgetorecipe.model.download

import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelException
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.TokenStore
import com.mguarinos.fridgetorecipe.model.TransferPhase
import com.mguarinos.fridgetorecipe.model.storage.ModelStorage
import com.mguarinos.fridgetorecipe.model.storage.StorageChecker
import com.mguarinos.fridgetorecipe.model.storage.isOutOfSpace
import com.mguarinos.fridgetorecipe.model.storage.require
import com.mguarinos.fridgetorecipe.model.verify.BUFFER_BYTES
import com.mguarinos.fridgetorecipe.model.verify.ExpectedHashResolver
import com.mguarinos.fridgetorecipe.model.verify.Sha256
import com.mguarinos.fridgetorecipe.model.verify.Sha256Verifier
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Headers
import okhttp3.Response

private val CONTENT_RANGE = Regex("""bytes (\d+)-\d+/(\d+|\*)""")

typealias ProgressListener = suspend (phase: TransferPhase, bytes: Long, total: Long) -> Unit

/** Resumable download into `<file>.part`, verified by size and SHA-256 before an atomic rename. */
class ModelDownloader(
    private val storage: ModelStorage,
    private val http: HfHttp,
    private val tokens: TokenStore,
    private val hashes: ExpectedHashResolver,
    private val space: StorageChecker
) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Serialises everything that writes a model's directory. */
    suspend fun <T> locked(modelId: String, block: suspend () -> T): T =
        locks.getOrPut(modelId) { Mutex() }.withLock { block() }

    /** Throws [ModelException]; a partial file is kept unless it is known to be wrong. */
    suspend fun download(spec: ModelSpec, onProgress: ProgressListener = { _, _, _ -> }): Unit = locked(spec.id) {
        if (storage.installedFile(spec) != null) return@locked
        val expected = hashes.resolve(spec)
        val part = storage.downloadPart(spec)
        if (part.length() > spec.sizeBytes) part.delete()
        // The digest of a fresh download; null when the whole file still has to be read back.
        val streamed = if (part.length() == spec.sizeBytes) {
            null
        } else {
            space.require(spec, part.length())
            transfer(spec, part, onProgress)
        }
        val actual = streamed ?: verifyPart(spec, part, onProgress)
        if (actual != expected) reject(spec, part, ModelError.HASH_MISMATCH)
        install(spec, part)
    }

    private suspend fun verifyPart(spec: ModelSpec, part: File, onProgress: ProgressListener): String {
        if (part.length() != spec.sizeBytes) reject(spec, part, ModelError.SIZE_MISMATCH)
        onProgress(TransferPhase.VERIFYING, 0, spec.sizeBytes)
        return Sha256Verifier.hash(part) { onProgress(TransferPhase.VERIFYING, it, spec.sizeBytes) }
    }

    private suspend fun transfer(spec: ModelSpec, part: File, onProgress: ProgressListener): String? {
        val offset = part.length()
        // Public models are fetched anonymously, so a stale token cannot break them.
        val token = if (spec.gated) tokens.read() ?: throw ModelException(ModelError.BAD_TOKEN, spec.id) else null
        val url = http.baseUrl.newBuilder()
            .addPathSegments(spec.hfRepo)
            .addPathSegment("resolve")
            .addPathSegment(spec.revision)
            .addPathSegment(spec.fileName)
            .build()
        val headers = Headers.Builder().apply { if (offset > 0) add("Range", "bytes=$offset-") }.build()
        return try {
            http.get(url, token, headers) { response, fromHub ->
                when {
                    response.code == 200 -> {
                        val length = response.body.contentLength()
                        if (length >= 0 && length != spec.sizeBytes) reject(spec, part, ModelError.SIZE_MISMATCH)
                        write(spec, part, response, 0, onProgress)
                    }
                    response.code == 206 && offset > 0 -> {
                        checkRange(spec, part, response, offset)
                        write(spec, part, response, offset, onProgress)
                    }
                    // Nothing left to send: verify what is there.
                    response.code == 416 && offset > 0 -> null
                    else -> throw httpFailure(spec, response.code, fromHub)
                }
            }
        } catch (e: IOException) {
            throw ModelException(ModelError.NETWORK, spec.id, retryable = true, cause = e)
        } finally {
            token?.fill('\u0000')
        }
    }

    private fun checkRange(spec: ModelSpec, part: File, response: Response, offset: Long) {
        val match = response.header("Content-Range")?.let(CONTENT_RANGE::matchEntire)
        if (match == null || match.groupValues[1].toLongOrNull() != offset) {
            part.delete()
            throw ModelException(ModelError.NETWORK, spec.id, retryable = true)
        }
        val total = match.groupValues[2].toLongOrNull()
        if (total != null && total != spec.sizeBytes) reject(spec, part, ModelError.SIZE_MISMATCH)
    }

    /** Writes the body at [offset]. Returns the SHA-256 when the file was written from its first byte. */
    private suspend fun write(
        spec: ModelSpec,
        part: File,
        response: Response,
        offset: Long,
        onProgress: ProgressListener
    ): String? {
        val sha = if (offset == 0L) Sha256() else null
        var written = offset
        val input = response.body.byteStream()
        val buffer = ByteArray(BUFFER_BYTES)
        val output = disk(spec) {
            part.parentFile?.mkdirs()
            FileOutputStream(part, offset > 0)
        }
        output.use {
            onProgress(TransferPhase.TRANSFERRING, written, spec.sizeBytes)
            while (true) {
                coroutineContext.ensureActive()
                // Network failures propagate as IOException and leave the part file for a resume.
                val read = input.read(buffer)
                if (read < 0) break
                if (written + read > spec.sizeBytes) reject(spec, part, ModelError.SIZE_MISMATCH)
                disk(spec) { output.write(buffer, 0, read) }
                sha?.update(buffer, read)
                written += read
                onProgress(TransferPhase.TRANSFERRING, written, spec.sizeBytes)
            }
            disk(spec) { output.fd.sync() }
        }
        if (written != spec.sizeBytes) reject(spec, part, ModelError.SIZE_MISMATCH)
        return sha?.hex()
    }

    private inline fun <T> disk(spec: ModelSpec, block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        val error = if (space.isOutOfSpace(e)) ModelError.NO_SPACE else ModelError.UNKNOWN
        throw ModelException(error, spec.id, cause = e)
    }

    private fun reject(spec: ModelSpec, part: File, error: ModelError): Nothing {
        part.delete()
        throw ModelException(error, spec.id)
    }

    private fun install(spec: ModelSpec, part: File) {
        // A previously completed part may not have been flushed by this process.
        disk(spec) { FileOutputStream(part, true).use { it.fd.sync() } }
        if (!part.renameTo(storage.modelFile(spec))) throw ModelException(ModelError.UNKNOWN, spec.id)
    }
}
