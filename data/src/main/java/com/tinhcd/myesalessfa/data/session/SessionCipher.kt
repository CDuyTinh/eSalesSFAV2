package com.tinhcd.myesalessfa.data.session

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Seals and opens the stored sign-in session; the key never leaves the cipher. */
interface SessionCipher {
    fun encrypt(plain: ByteArray): ByteArray

    /** Throws a GeneralSecurityException when [sealed] was not sealed with this key, or was altered. */
    fun decrypt(sealed: ByteArray): ByteArray
}

/**
 * AES-256-GCM with a key generated inside Android Keystore: kept in the
 * phone's secure hardware where it has some (TEE or StrongBox), never readable
 * by the app or anything that copies its files, and gone with the app's data.
 * GCM also authenticates, so a session edited on disk fails to open rather
 * than opening wrong. The 12-byte IV the cipher draws is kept in front of the
 * ciphertext.
 *
 * The key does not ask for the user: the session is read in the background
 * too (GPS tracking, token refresh), with nobody at the screen. Proving the
 * user is present is the app lock's job.
 */
class KeystoreSessionCipher(private val alias: String = "auth-session") : SessionCipher {

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    override fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun decrypt(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val TAG_BITS = 128
        const val IV_BYTES = 12
    }
}
