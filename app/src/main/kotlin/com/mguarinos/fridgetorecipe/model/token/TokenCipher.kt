package com.mguarinos.fridgetorecipe.model.token

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SealedToken(val iv: ByteArray, val ciphertext: ByteArray)

interface TokenCipher {
    fun encrypt(plaintext: ByteArray): SealedToken
    fun decrypt(sealed: SealedToken): ByteArray
}

private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val TAG_BITS = 128
private const val KEY_BITS = 256

/** AES-GCM; the key is supplied by [key] so that it can stay inside a keystore. */
open class AesGcmTokenCipher(private val key: () -> SecretKey) : TokenCipher {
    override fun encrypt(plaintext: ByteArray): SealedToken {
        // The provider picks a fresh random IV; Android Keystore rejects caller-chosen ones.
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val ciphertext = cipher.doFinal(plaintext)
        return SealedToken(cipher.iv, ciphertext)
    }

    override fun decrypt(sealed: SealedToken): ByteArray = Cipher.getInstance(TRANSFORMATION)
        .apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, sealed.iv)) }
        .doFinal(sealed.ciphertext)
}

private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "hf_token_key"

/** Uses a non-exportable AES-256 key held by the Android Keystore. */
class KeystoreTokenCipher : AesGcmTokenCipher(::keystoreKey)

private val keyLock = Any()

private fun keystoreKey(): SecretKey = synchronized(keyLock) {
    val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    (store.getKey(KEY_ALIAS, null) as? SecretKey) ?: generateKey()
}

private fun generateKey(): SecretKey {
    val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(KEY_BITS)
        .setUserAuthenticationRequired(false)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
}
