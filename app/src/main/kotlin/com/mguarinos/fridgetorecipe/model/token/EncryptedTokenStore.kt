package com.mguarinos.fridgetorecipe.model.token

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import com.mguarinos.fridgetorecipe.model.TokenStore
import java.io.IOException
import java.nio.CharBuffer
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** DataStore file name; both backup rule files exclude `datastore/<name>.preferences_pb`. */
const val TOKEN_STORE_NAME = "hf_token"

private val IV = byteArrayPreferencesKey("iv")
private val CIPHERTEXT = byteArrayPreferencesKey("ciphertext")

/**
 * Returns a trimmed copy of [input], or null when it cannot be a token: empty, or containing
 * whitespace or characters that are not allowed in an HTTP header.
 */
fun normaliseToken(input: CharArray): CharArray? {
    val start = input.indexOfFirst { !it.isWhitespace() }
    if (start < 0) return null
    val end = input.indexOfLast { !it.isWhitespace() }
    val token = input.copyOfRange(start, end + 1)
    if (token.all { it in '!'..'~' }) return token
    token.fill('\u0000')
    return null
}

/** Stores the token as AES-GCM ciphertext. Callers own, and should clear, the arrays they pass or get. */
class EncryptedTokenStore(private val store: DataStore<Preferences>, private val cipher: TokenCipher) : TokenStore {
    override val hasToken: Flow<Boolean> = store.data
        .map { it[CIPHERTEXT] != null }
        .catch { if (it is IOException) emit(false) else throw it }
        .distinctUntilChanged()

    override suspend fun save(token: CharArray) = withContext(Dispatchers.IO) {
        val clean = requireNotNull(normaliseToken(token)) { "Not a valid token" }
        // Printable ASCII only, so each character is one byte.
        val bytes = ByteArray(clean.size) { clean[it].code.toByte() }
        clean.fill('\u0000')
        val sealed = try {
            cipher.encrypt(bytes)
        } finally {
            bytes.fill(0)
        }
        store.edit {
            it[IV] = sealed.iv
            it[CIPHERTEXT] = sealed.ciphertext
        }
        Unit
    }

    override suspend fun read(): CharArray? = withContext(Dispatchers.IO) {
        val preferences = try {
            store.data.first()
        } catch (e: IOException) {
            return@withContext null
        }
        val iv = preferences[IV] ?: return@withContext null
        val ciphertext = preferences[CIPHERTEXT] ?: return@withContext null
        val bytes = try {
            cipher.decrypt(SealedToken(iv, ciphertext))
        } catch (e: AEADBadTagException) {
            // The key changed (for example after a restore): the stored value is useless.
            clear()
            return@withContext null
        } catch (e: GeneralSecurityException) {
            return@withContext null
        }
        val chars = CharBuffer.allocate(bytes.size)
        bytes.forEach { chars.put(it.toInt().toChar()) }
        bytes.fill(0)
        chars.array()
    }

    override suspend fun clear() {
        store.edit { it.clear() }
    }
}
