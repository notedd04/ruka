package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class SecretProviderKey(
    val storageKey: String,
    val label: String,
    val envVarName: String
) {
    GEMINI("key_gemini", "Gemini Personal API Key", "GEMINI_API_KEY"),
    OPENROUTER("key_openrouter", "OpenRouter API Key", "OPENROUTER_API_KEY"),
    GROQ("key_groq", "Groq API Key (Free Tier)", "GROQ_API_KEY"),
    CEREBRAS("key_cerebras", "Cerebras API Key (Free Tier)", "CEREBRAS_API_KEY"),
    CLOUDFLARE("key_cloudflare", "Cloudflare AI (ACCOUNT_ID:TOKEN)", "CLOUDFLARE_API_KEY"),
    DEEPSEEK("key_deepseek", "DeepSeek API Key", "DEEPSEEK_API_KEY"),
    XAI("key_xai", "xAI / Grok API Key", "XAI_API_KEY"),
    ANTHROPIC("key_anthropic", "Anthropic Claude API Key", "ANTHROPIC_API_KEY"),
    OPENAI("key_openai", "OpenAI API Key", "OPENAI_API_KEY"),
    POLLINATIONS("key_pollinations", "Pollinations Token (Optional)", "POLLINATIONS_API_KEY"),
    JAMENDO("key_jamendo", "Jamendo Client ID (Optional)", "JAMENDO_CLIENT_ID")
}

data class KeySourceStatus(
    val providerKey: SecretProviderKey,
    val hasVaultKey: Boolean,
    val hasBuildSecret: Boolean = false,
    val maskedPreview: String
) {
    val isConfigured: Boolean get() = hasVaultKey
    val sourceLabel: String
        get() = if (hasVaultKey) "On-Device AES-256 Vault" else "Not configured"
}

class EncryptedKeyVault(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val vaultMirrorFile = java.io.File(appContext.filesDir, "aio_key_vault_map.json")
    private val cacheLock = Any()
    private val mirrorCache = mutableMapOf<String, String>()
    @Volatile
    private var lastLoadedMirrorMod: Long = -1L

    init {
        syncMirrorCacheLocked()
    }

    // Non-blocking initial snapshot using preference key presence only (zero Main-Thread KeyStore IPC at launch)
    private val _statuses = MutableStateFlow(computeFastStatuses())
    val statuses: StateFlow<List<KeySourceStatus>> = _statuses.asStateFlow()

    fun refreshStatuses() {
        syncMirrorCacheLocked()
        _statuses.value = computeStatuses()
    }

    fun getKey(provider: SecretProviderKey): String {
        return readDecrypted(provider.storageKey)?.trim().orEmpty()
    }

    fun saveVaultKey(provider: SecretProviderKey, rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            clearVaultKey(provider)
            return
        }
        runCatching {
            val encrypted = encryptString(trimmed)
            prefs.edit().putString(provider.storageKey, encrypted).apply()
            putMirrorEntry(provider.storageKey, encrypted)
            _statuses.value = computeStatuses()
        }
    }

    fun clearVaultKey(provider: SecretProviderKey) {
        runCatching {
            prefs.edit().remove(provider.storageKey).apply()
            putMirrorEntry(provider.storageKey, null)
            _statuses.value = computeStatuses()
        }
    }

    fun clearAllSecrets() {
        runCatching {
            prefs.edit().clear().apply()
            synchronized(cacheLock) {
                mirrorCache.clear()
                com.example.engine.AtomicDiskWriter.writeTextAtomically(vaultMirrorFile, "{}")
                lastLoadedMirrorMod = vaultMirrorFile.lastModified()
            }
            _statuses.value = computeFastStatuses()
        }
    }

    fun getCustomKey(alias: String): String {
        val clean = alias.trim()
        if (clean.isEmpty()) return ""
        return readDecrypted("custom_key_$clean")?.trim().orEmpty()
    }

    fun saveCustomKey(alias: String, rawKey: String) {
        val cleanAlias = alias.trim()
        if (cleanAlias.isEmpty()) return
        val storageKey = "custom_key_$cleanAlias"
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            runCatching {
                prefs.edit().remove(storageKey).apply()
                putMirrorEntry(storageKey, null)
            }
            return
        }
        runCatching {
            val encrypted = encryptString(trimmed)
            prefs.edit().putString(storageKey, encrypted).apply()
            putMirrorEntry(storageKey, encrypted)
        }
    }

    private fun computeFastStatuses(): List<KeySourceStatus> = SecretProviderKey.entries.map { key ->
        val present = !getRawEncrypted(key.storageKey).isNullOrBlank()
        KeySourceStatus(
            providerKey = key,
            hasVaultKey = present,
            hasBuildSecret = false,
            maskedPreview = if (present) "••••••••" else "—"
        )
    }

    private fun computeStatuses(): List<KeySourceStatus> = SecretProviderKey.entries.map { key ->
        val vaultVal = readDecrypted(key.storageKey)?.trim().orEmpty()
        KeySourceStatus(
            providerKey = key,
            hasVaultKey = vaultVal.isNotEmpty(),
            hasBuildSecret = false,
            maskedPreview = maskKey(vaultVal)
        )
    }

    private fun getRawEncrypted(storageKey: String): String? {
        syncMirrorCacheLocked()
        val fromMirror = synchronized(cacheLock) { mirrorCache[storageKey] }
        if (!fromMirror.isNullOrBlank()) return fromMirror
        return runCatching { prefs.getString(storageKey, null) }.getOrNull()
    }

    private fun syncMirrorCacheLocked() = synchronized(cacheLock) {
        val mod = if (vaultMirrorFile.exists()) vaultMirrorFile.lastModified() else 0L
        if (mod != lastLoadedMirrorMod) {
            if (vaultMirrorFile.exists()) {
                runCatching {
                    val obj = org.json.JSONObject(vaultMirrorFile.readText(Charsets.UTF_8))
                    mirrorCache.clear()
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k, "")
                        if (v.isNotBlank()) mirrorCache[k] = v
                    }
                    lastLoadedMirrorMod = mod
                }
            } else {
                // One-time seed from SharedPreferences for pre-existing installs
                val seed = org.json.JSONObject()
                runCatching {
                    prefs.all.forEach { (k, v) ->
                        val str = v as? String
                        if (!str.isNullOrBlank()) {
                            mirrorCache[k] = str
                            seed.put(k, str)
                        }
                    }
                }
                if (seed.length() > 0) {
                    com.example.engine.AtomicDiskWriter.writeTextAtomically(vaultMirrorFile, seed.toString())
                    lastLoadedMirrorMod = vaultMirrorFile.lastModified()
                } else {
                    lastLoadedMirrorMod = 0L
                }
            }
        }
    }

    private fun putMirrorEntry(storageKey: String, encryptedValue: String?) = synchronized(cacheLock) {
        syncMirrorCacheLocked()
        if (encryptedValue.isNullOrBlank()) {
            mirrorCache.remove(storageKey)
        } else {
            mirrorCache[storageKey] = encryptedValue
        }
        val obj = org.json.JSONObject()
        mirrorCache.forEach { (k, v) -> obj.put(k, v) }
        com.example.engine.AtomicDiskWriter.writeTextAtomically(vaultMirrorFile, obj.toString())
        lastLoadedMirrorMod = vaultMirrorFile.lastModified()
    }

    private fun maskKey(value: String): String {
        if (value.isBlank()) return "—"
        if (value.length <= 8) return "••••••••"
        return "${value.take(4)}••••${value.takeLast(4)}"
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = runCatching { keyStore.getKey(KEY_ALIAS, null) as? SecretKey }.getOrNull()
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptString(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun readDecrypted(storageKey: String): String? {
        val encoded = getRawEncrypted(storageKey) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivSize = combined[0].toInt() and 0xFF
            if (ivSize <= 0 || 1 + ivSize >= combined.size) return null
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val ciphertext = combined.copyOfRange(1 + ivSize, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    private companion object {
        const val PREFS_NAME = "aio_encrypted_key_vault"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "aio_mobile_vault_aes256"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
