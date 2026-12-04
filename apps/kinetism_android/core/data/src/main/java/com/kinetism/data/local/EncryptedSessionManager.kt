package com.kinetism.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the Supabase session (access + refresh token) encrypted with an AES-GCM key
 * that never leaves the Android Keystore. The file lives in `noBackupFilesDir`, so it
 * is excluded from backups and device transfer.
 */
class EncryptedSessionManager(
    context: Context,
    private val json: Json,
) : SessionManager {
    private val file = File(context.noBackupFilesDir, "kinetism-session.bin")

    override suspend fun saveSession(session: UserSession) {
        withContext(Dispatchers.IO) {
            val plain = json.encodeToString(UserSession.serializer(), session).toByteArray()
            file.writeBytes(KeystoreCrypto.encrypt(plain))
        }
    }

    /** Throws when there is no stored session; the library's `loadSessionOrNull` handles that. */
    override suspend fun loadSession(): UserSession = withContext(Dispatchers.IO) {
        check(file.exists()) { "No session stored" }
        runCatching {
            val plain = KeystoreCrypto.decrypt(file.readBytes())
            json.decodeFromString(UserSession.serializer(), String(plain))
        }.getOrElse {
            // A key reset (e.g. after a device restore) makes the old file unreadable.
            file.delete()
            throw IllegalStateException("Stored session unreadable", it)
        }
    }

    override suspend fun deleteSession() {
        withContext(Dispatchers.IO) { file.delete() }
    }
}

internal object KeystoreCrypto {
    private const val KEY_ALIAS = "kinetism-session-key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec
                .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.iv + cipher.doFinal(plain)
    }

    fun decrypt(data: ByteArray): ByteArray {
        require(data.size > IV_BYTES) { "ciphertext too short" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }
}
