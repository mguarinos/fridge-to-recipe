package com.mguarinos.fridgetorecipe.model.verify

import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

const val BUFFER_BYTES = 1024 * 1024

private val HEX_64 = Regex("[0-9a-f]{64}")

fun isSha256(value: String): Boolean = HEX_64.matches(value)

/** Incremental SHA-256, used while bytes are copied or downloaded. */
class Sha256 {
    private val digest = MessageDigest.getInstance("SHA-256")

    fun update(buffer: ByteArray, length: Int) = digest.update(buffer, 0, length)

    /** Finishes the digest; call once. */
    fun hex(): String = digest.digest().joinToString("") { "%02x".format(it) }
}

object Sha256Verifier {
    /** Hashes the whole file with a 1 MB buffer, reporting the bytes read; cancellable. */
    suspend fun hash(file: File, onProgress: suspend (Long) -> Unit = {}): String = withContext(Dispatchers.IO) {
        val sha = Sha256()
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        file.inputStream().use { input ->
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                sha.update(buffer, read)
                total += read
                onProgress(total)
            }
        }
        sha.hex()
    }
}
