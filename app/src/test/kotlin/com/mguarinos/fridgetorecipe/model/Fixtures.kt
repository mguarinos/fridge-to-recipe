package com.mguarinos.fridgetorecipe.model

import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.model.download.HfHttp
import com.mguarinos.fridgetorecipe.model.storage.ModelStorage
import com.mguarinos.fridgetorecipe.model.storage.StorageChecker
import java.io.File
import java.security.MessageDigest
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.fail

/** Larger than the 1 MB copy buffer, so transfers take several reads. */
val CONTENT: ByteArray = Random(7).nextBytes(3 * 1024 * 1024 + 123)

/** Never a real credential. */
const val FAKE_TOKEN = "hf_testtoken123"

fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

fun testSpec(
    id: String = "test-model",
    content: ByteArray = CONTENT,
    sha: String = sha256(content),
    gated: Boolean = false
) = ModelSpec(
    id = id,
    family = "test",
    displayNameRes = R.string.model_gemma3_1b_cpu,
    hfRepo = "org/repo",
    revision = "abc123",
    fileName = "$id.litertlm",
    sizeBytes = content.size.toLong(),
    sha256 = sha,
    backend = BackendKind.CPU,
    requiredNpuVariant = null,
    gated = gated,
    licenceUrl = "https://example.com/licence",
    minTotalRamBytes = 0,
    experimental = false
)

class FakeTokenStore(initial: String? = null) : TokenStore {
    private val token = MutableStateFlow(initial?.toCharArray())
    override suspend fun save(token: CharArray) {
        this.token.value = token.copyOf()
    }
    override suspend fun read() = token.value?.copyOf()
    override suspend fun clear() {
        token.value = null
    }
    override val hasToken = token.map { it != null }
}

class FakeSpace(var free: Long = Long.MAX_VALUE) : StorageChecker {
    override fun freeBytes() = free
}

/** Plain HTTP is allowed because MockWebServer has no certificate. */
fun testHttp(server: MockWebServer, isAllowed: (okhttp3.HttpUrl) -> Boolean = { true }) =
    HfHttp(OkHttpClient(), server.url("/"), isAllowed)

fun testEnvironment(
    root: File,
    server: MockWebServer,
    specs: List<ModelSpec> = listOf(testSpec()),
    tokens: TokenStore = FakeTokenStore(),
    space: StorageChecker = FakeSpace(),
    supported: () -> List<ModelSpec> = { specs }
) = ModelEnvironment(specs, supported, ModelStorage(root), testHttp(server), tokens, space)

fun response(code: Int, bytes: ByteArray? = null, vararg headers: Pair<String, String>): MockResponse {
    val builder = MockResponse.Builder().code(code)
    if (bytes != null) builder.body(Buffer().write(bytes))
    headers.forEach { (name, value) -> builder.setHeader(name, value) }
    return builder.build()
}

fun partial(from: Int, content: ByteArray = CONTENT) = response(
    206,
    content.copyOfRange(from, content.size),
    "Content-Range" to "bytes $from-${content.size - 1}/${content.size}"
)

fun treeResponse(spec: ModelSpec, oid: String) = response(
    200,
    """[{"type":"file","path":"README.md","size":1},
        {"type":"file","path":"${spec.fileName}","size":${spec.sizeBytes},
         "lfs":{"oid":"$oid","size":${spec.sizeBytes},"pointerSize":134}}]""".toByteArray()
)

suspend fun assertModelError(expected: ModelError, block: suspend () -> Unit): ModelException {
    try {
        block()
    } catch (e: ModelException) {
        assertEquals(expected, e.error)
        return e
    }
    fail("Expected $expected")
    error("unreachable")
}
