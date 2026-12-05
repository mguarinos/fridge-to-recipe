package com.mguarinos.fridgetorecipe.model.token

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.mguarinos.fridgetorecipe.model.FAKE_TOKEN
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Robolectric has no Android Keystore, so the same AES-GCM code runs with an in-memory key. */
@RunWith(RobolectricTestRunner::class)
class EncryptedTokenStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val file by lazy { File(folder.root, "$TOKEN_STORE_NAME.preferences_pb") }
    private val dataStore by lazy { PreferenceDataStoreFactory.create(scope = scope) { file } }

    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun store(key: SecretKey = newKey()) = EncryptedTokenStore(dataStore, AesGcmTokenCipher { key })

    @After
    fun close() = scope.cancel()

    @Test
    fun roundTripTrimsAndDoesNotStorePlainText() = runBlocking {
        val store = store()
        assertFalse(store.hasToken.first())
        assertNull(store.read())

        val input = "  $FAKE_TOKEN\n".toCharArray()
        store.save(input)

        assertTrue(store.hasToken.first())
        assertArrayEquals(FAKE_TOKEN.toCharArray(), store.read())
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains(FAKE_TOKEN))
    }

    @Test
    fun clearRemovesTheToken() = runBlocking {
        val store = store()
        store.save(FAKE_TOKEN.toCharArray())

        store.clear()

        assertFalse(store.hasToken.first())
        assertNull(store.read())
    }

    @Test
    fun aTokenSealedWithAnotherKeyIsDiscarded() = runBlocking {
        store().save(FAKE_TOKEN.toCharArray())
        val withNewKey = store()

        assertNull(withNewKey.read())
        assertFalse(withNewKey.hasToken.first())
    }

    @Test
    fun invalidInputIsRejectedWithoutEchoingIt() {
        listOf("", "   ", "hf_abc def", "hf_abc\u0001", "hf_é").forEach { input ->
            assertNull(input, normaliseToken(input.toCharArray()))
        }
        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { store().save("hf_secret value".toCharArray()) }
        }
        assertEquals("Not a valid token", failure.message)
    }
}
