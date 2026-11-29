package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.vaultDataStore by preferencesDataStore(name = "ruka_secret_vault")

/** Raised when credentials cannot be protected by Android Keystore. */
class SecretVaultException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

class SecretVaultManager(private val context: Context) {

    companion object {
        private const val KEYSTORE_ALIAS = "ruka_vault_aes_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_PREFIX = "GCM2:"
        private const val LEGACY_GCM_PREFIX = "GCM:"
        private const val LEGACY_PREFIX = "PLAIN:"
    }

    private val keyLock = Any()

    /**
     * Credentials are never written in plaintext or Base64-only form. If Keystore is
     * unavailable, saving fails so callers can show a recoverable error to the user.
     */
    private fun getOrCreateAesKey(): SecretKey = synchronized(keyLock) {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return@synchronized existing

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE
            )
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (error: Exception) {
            throw SecretVaultException(
                "Android Keystore is unavailable. Credentials were not saved. Check device security services and try again.",
                error
            )
        }
    }

    private fun encrypt(slotKey: String, plainText: String): String {
        val key = getOrCreateAesKey()
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(slotKey.toByteArray(Charsets.UTF_8))
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
            return "$GCM_PREFIX$ivB64:$dataB64"
        } catch (error: Exception) {
            throw SecretVaultException(
                "Android Keystore encryption failed. Credentials were not saved.",
                error
            )
        }
    }

    private fun decryptEncrypted(encoded: String, slotKey: String): String? {
        val isSlotBound = encoded.startsWith(GCM_PREFIX)
        val prefix = when {
            isSlotBound -> GCM_PREFIX
            encoded.startsWith(LEGACY_GCM_PREFIX) -> LEGACY_GCM_PREFIX
            else -> return null
        }
        val parts = encoded.split(":", limit = 3)
        if (parts.size != 3 || parts[0] + ":" != prefix || parts[1].isBlank() || parts[2].isBlank()) {
            return null
        }
        return runCatching {
            val key = getOrCreateAesKey()
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            if (isSlotBound) cipher.updateAAD(slotKey.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun decodeLegacyValue(encoded: String): String? {
        if (!encoded.startsWith(LEGACY_PREFIX)) return null
        return runCatching {
            String(
                Base64.decode(encoded.removePrefix(LEGACY_PREFIX), Base64.NO_WRAP),
                Charsets.UTF_8
            )
        }.getOrNull()
    }

    suspend fun saveSecret(slotKey: String, secretValue: String) {
        val cleanSecret = secretValue.trim()
        require(slotKey.isNotBlank()) { "Vault slot cannot be blank." }
        require(cleanSecret.isNotBlank()) { "Secret cannot be blank." }

        // Encrypt before touching DataStore, so a crypto failure never overwrites a
        // previously valid credential with an unusable value.
        val encrypted = encrypt(slotKey, cleanSecret)
        val prefKey = stringPreferencesKey(slotKey)
        context.vaultDataStore.edit { prefs ->
            prefs[prefKey] = encrypted
        }
    }

    suspend fun getSecret(slotKey: String): String? {
        if (slotKey.isBlank()) return null
        val prefKey = stringPreferencesKey(slotKey)
        val stored = context.vaultDataStore.data.first()[prefKey] ?: return null

        if (stored.startsWith(GCM_PREFIX)) {
            return decryptEncrypted(stored, slotKey)
        }

        // Earlier versions used AES-GCM without binding ciphertext to its preference
        // slot. Re-encrypt those values with slot-bound AAD on first successful read.
        val legacyEncryptedValue = if (stored.startsWith(LEGACY_GCM_PREFIX)) {
            decryptEncrypted(stored, slotKey)
        } else {
            decodeLegacyValue(stored)
        } ?: return null

        // Older builds could also fall back to Base64-only plaintext. Never return
        // either legacy format until the AES-GCM v2 migration has succeeded.
        return runCatching {
            saveSecret(slotKey, legacyEncryptedValue)
            legacyEncryptedValue
        }.getOrNull()
    }

    suspend fun deleteSecret(slotKey: String) {
        if (slotKey.isBlank()) return
        val prefKey = stringPreferencesKey(slotKey)
        context.vaultDataStore.edit { prefs ->
            prefs.remove(prefKey)
        }
    }

    fun maskToken(token: String?): String {
        if (token.isNullOrBlank()) return "Not set"
        if (token.length <= 10) return "••••••••"
        return "${token.take(5)}••••••${token.takeLast(4)}"
    }
}
