package com.smarttvremote.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Seals small secrets with a hardware-backed (where available) AES-256-GCM key
 * held by Android Keystore. The key material never enters the app process.
 *
 * Envelope: [version = 1][12-byte IV][ciphertext + 16-byte GCM tag].
 * There is deliberately no unsealed fallback: if the Keystore key is gone the
 * data is unrecoverable and the user simply pairs again.
 */
class KeystoreSealer {

    private val alias = "smart_tv_remote_identity_master_v1"

    fun seal(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val iv = cipher.iv
        require(iv.size == IV_BYTES) { "Unexpected IV size ${iv.size}" }
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(1 + IV_BYTES + ciphertext.size).also { out ->
            out[0] = ENVELOPE_VERSION
            System.arraycopy(iv, 0, out, 1, IV_BYTES)
            System.arraycopy(ciphertext, 0, out, 1 + IV_BYTES, ciphertext.size)
        }
    }

    fun unseal(envelope: ByteArray): ByteArray {
        require(envelope.size > 1 + IV_BYTES + 16) { "Sealed identity is truncated" }
        require(envelope[0] == ENVELOPE_VERSION) { "Unknown sealed identity version" }
        val iv = envelope.copyOfRange(1, 1 + IV_BYTES)
        val ciphertext = envelope.copyOfRange(1 + IV_BYTES, envelope.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    @Synchronized
    private fun masterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val ENVELOPE_VERSION: Byte = 1
    }
}
