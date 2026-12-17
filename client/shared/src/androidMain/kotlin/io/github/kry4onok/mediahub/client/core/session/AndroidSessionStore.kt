package io.github.kry4onok.mediahub.client.core.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AndroidSessionStore(
    context: Context,
    private val preferencesName: String = "mediahub.sessions",
) : SessionStore {
    private val preferences = context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    override suspend fun read(origin: String): String? =
        withContext(dispatcher) {
            val id = identifier(origin)
            val encoded = preferences.getString(id, null) ?: return@withContext null
            try {
                require(encoded.startsWith("v1:"))
                val bytes = Base64.decode(encoded.substringAfter(':'), Base64.NO_WRAP)
                require(bytes.size > IV_BYTES + TAG_BYTES)
                val key = keys.getKey(alias(id), null) as? SecretKey
                if (key == null) {
                    invalidate(id)
                    return@withContext null
                }
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, bytes.copyOfRange(0, IV_BYTES)))
                cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
            } catch (_: GeneralSecurityException) {
                invalidate(id)
                null
            } catch (_: IllegalArgumentException) {
                invalidate(id)
                null
            }
        }

    override suspend fun write(
        origin: String,
        token: String,
    ): Unit =
        withContext(dispatcher) {
            require(token.isNotBlank())
            val id = identifier(origin)
            val key = (keys.getKey(alias(id), null) as? SecretKey) ?: createKey(alias(id))
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            check(cipher.iv.size == IV_BYTES)
            val encrypted = cipher.iv + cipher.doFinal(token.encodeToByteArray())
            val encoded = "v1:" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
            check(preferences.edit().putString(id, encoded).commit()) { "Не удалось сохранить сессию на устройстве" }
        }

    override suspend fun clear(origin: String): Unit = withContext(dispatcher) { invalidate(identifier(origin)) }

    private fun invalidate(id: String) {
        check(preferences.edit().remove(id).commit()) { "Не удалось удалить сохранённую сессию" }
        if (keys.containsAlias(alias(id))) keys.deleteEntry(alias(id))
    }

    private fun createKey(alias: String): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec
                    .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }

    private fun identifier(origin: String): String =
        MessageDigest.getInstance("SHA-256").digest(origin.encodeToByteArray()).joinToString("") {
            val value = it.toInt() and 0xff
            "${HEX[value ushr 4]}${HEX[value and 0x0f]}"
        }

    private fun alias(id: String): String = "$preferencesName.$id"

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BYTES = 16
        const val HEX = "0123456789abcdef"
    }
}
