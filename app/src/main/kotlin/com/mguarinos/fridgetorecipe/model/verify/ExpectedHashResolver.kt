package com.mguarinos.fridgetorecipe.model.verify

import com.mguarinos.fridgetorecipe.model.ModelError
import com.mguarinos.fridgetorecipe.model.ModelException
import com.mguarinos.fridgetorecipe.model.ModelSpec
import com.mguarinos.fridgetorecipe.model.TokenStore
import com.mguarinos.fridgetorecipe.model.download.HfHttp
import com.mguarinos.fridgetorecipe.model.download.httpFailure
import com.mguarinos.fridgetorecipe.model.storage.ModelStorage
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Headers

/**
 * Returns the SHA-256 a model file must have. Gated repos hide it from anonymous callers, so when the
 * catalog value is empty the Git LFS object id is read with the user's token from the tree API at the
 * pinned revision, then cached on disk.
 */
class ExpectedHashResolver(
    private val storage: ModelStorage,
    private val http: HfHttp,
    private val tokens: TokenStore
) {
    suspend fun resolve(spec: ModelSpec): String {
        if (spec.sha256.isNotEmpty()) return spec.sha256.lowercase()
        cached(spec)?.let { return it }
        val hash = fetch(spec)
        runCatching {
            val file = storage.cachedHashFile(spec)
            file.parentFile?.mkdirs()
            file.writeText("${spec.fileName}\n$hash")
        }
        return hash
    }

    private fun cached(spec: ModelSpec): String? {
        val lines = runCatching { storage.cachedHashFile(spec).readLines() }.getOrNull() ?: return null
        return lines.getOrNull(1)?.takeIf { lines[0] == spec.fileName && isSha256(it) }
    }

    private suspend fun fetch(spec: ModelSpec): String {
        val token = if (spec.gated) tokens.read() ?: throw ModelException(ModelError.BAD_TOKEN, spec.id) else null
        val url = http.baseUrl.newBuilder()
            .addPathSegments("api/models")
            .addPathSegments(spec.hfRepo)
            .addPathSegment("tree")
            .addPathSegment(spec.revision)
            .build()
        return try {
            http.get(url, token, Headers.Builder().build()) { response, fromHub ->
                if (response.code != 200) throw httpFailure(spec, response.code, fromHub)
                parse(spec, response.body.string())
            }
        } catch (e: IOException) {
            throw ModelException(ModelError.NETWORK, spec.id, retryable = true, cause = e)
        } finally {
            token?.fill('\u0000')
        }
    }

    private fun parse(spec: ModelSpec, body: String): String {
        val entries = try {
            json.decodeFromString<List<TreeEntry>>(body)
        } catch (e: SerializationException) {
            throw ModelException(ModelError.UNKNOWN, spec.id, cause = e)
        }
        val lfs = entries.firstOrNull { it.path == spec.fileName }?.lfs
            ?: throw ModelException(ModelError.UNKNOWN, spec.id)
        // Callers without access get a masked id ("****...") instead of the hash.
        if (lfs.oid.startsWith("*")) throw ModelException(ModelError.LICENCE_NOT_ACCEPTED, spec.id)
        val hash = lfs.oid.lowercase()
        if (!isSha256(hash) || lfs.size != spec.sizeBytes) throw ModelException(ModelError.UNKNOWN, spec.id)
        return hash
    }

    @Serializable
    private data class TreeEntry(val path: String, val lfs: Lfs? = null)

    @Serializable
    private data class Lfs(val oid: String, val size: Long)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
