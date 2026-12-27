package io.github.aeroloc.xposed.data

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Small Android Keystore-backed store for Google Maps Platform credentials.
 *
 * Google credentials are local UI data and are never written to the shared
 * RemotePreferences snapshot. Older builds did not have Google credentials,
 * but the plain-key fallback also makes migration safe if a development build
 * stored them before Keystore support was enabled.
 */
internal class GoogleApiKeyStore(
    private val prefs: SharedPreferences,
    private val alias: String = ConfigKeys.GOOGLE_KEYSTORE_ALIAS
) {
    private val slots = mapOf(
        Slot.MAPS to SlotKeys(ConfigKeys.KEY_GOOGLE_MAPS_API_KEY_SECURE, ConfigKeys.KEY_GOOGLE_MAPS_API_KEY),
        Slot.PLACES to SlotKeys(ConfigKeys.KEY_GOOGLE_PLACES_API_KEY_SECURE, ConfigKeys.KEY_GOOGLE_PLACES_API_KEY)
    )

    enum class Slot { MAPS, PLACES }

    private data class SlotKeys(val secure: String, val legacy: String)

    /** Returns a trimmed key, migrating an old plain value when possible. */
    fun read(slot: Slot): String {
        val keys = slots.getValue(slot)
        val encrypted = prefs.getString(keys.secure, null)
        if (!encrypted.isNullOrBlank()) {
            decrypt(encrypted)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        }

        val legacy = prefs.getString(keys.legacy, null).orEmpty().trim()
        if (legacy.isNotEmpty() && writeEncrypted(slot, legacy)) {
            prefs.edit().remove(keys.legacy).apply()
        }
        return legacy
    }

    /** Stores a key encrypted at rest. Blank values remove both secure and legacy values. */
    fun write(slot: Slot, value: String): Boolean {
        val keys = slots.getValue(slot)
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(keys.secure).remove(keys.legacy).apply()
            return true
        }
        if (!writeEncrypted(slot, trimmed)) {
            // Keystore can be unavailable on unusual test or recovery runtimes.
            // Keep the value usable rather than silently losing a user credential.
            prefs.edit().putString(keys.legacy, trimmed).remove(keys.secure).apply()
            return false
        }
        prefs.edit().remove(keys.legacy).apply()
        return true
    }

    private fun writeEncrypted(slot: Slot, value: String): Boolean {
        val keys = slots.getValue(slot)
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val payload = ByteBuffer.allocate(IV_LENGTH + ciphertext.size)
                .put(iv.copyOf(IV_LENGTH))
                .put(ciphertext)
                .array()
            prefs.edit()
                .putString(keys.secure, Base64.encodeToString(payload, Base64.NO_WRAP))
                .commit()
        }.getOrDefault(false)
    }

    private fun decrypt(encoded: String): String? = runCatching {
        val payload = Base64.decode(encoded, Base64.DEFAULT)
        if (payload.size <= IV_LENGTH) return@runCatching null
        val iv = payload.copyOfRange(0, IV_LENGTH)
        val ciphertext = payload.copyOfRange(IV_LENGTH, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        keyGenerator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build()
        )
        return keyGenerator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_LENGTH_BITS = 128
        const val KEY_SIZE_BITS = 256
    }
}
