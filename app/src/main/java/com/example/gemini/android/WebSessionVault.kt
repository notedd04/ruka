package com.example.gemini.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import com.example.gemini.protocol.GeminiCapability
import com.example.gemini.protocol.ModelInfo
import com.example.gemini.protocol.ProtocolRedactor
import com.example.gemini.protocol.UsageSnapshot
import com.example.gemini.protocol.WebAccountState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.resume
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class WebAccountRecord(
    val id: String,
    val label: String,
    val state: WebAccountState = WebAccountState.ACTIVE,
    val limitedUntilMillis: Long? = null,
    val usageSnapshot: UsageSnapshot = UsageSnapshot(),
    val capabilities: Set<GeminiCapability> = setOf(
        GeminiCapability.TEXT,
        GeminiCapability.STREAMING,
        GeminiCapability.VISION,
        GeminiCapability.IMAGE_GEN
    ),
    val modelsOffered: List<ModelInfo> = emptyList(),
    val maskedCookieHint: String = "",
    val lastGoodAtMillis: Long = 0L,
    val lastRefreshedAtMillis: Long = 0L,
    val cooldownUntilMillis: Long? = null // diagnostics only; never drives a global timer
) {
    val isHealthyForUse: Boolean
        get() = state == WebAccountState.ACTIVE || state == WebAccountState.LIMITED
}

/**
 * Abstraction for symmetric AES-GCM encryption of Gemini Web session cookies.
 * Production code uses [AndroidKeyStoreVaultCipher] (Android Keystore only, fail-closed).
 */
interface VaultCipher {
    fun encrypt(plaintext: String): String?
    fun decrypt(encoded: String): String?
}

class AndroidKeyStoreVaultCipher : VaultCipher {
    override fun encrypt(plaintext: String): String? {
        val ksKey = getOrCreateAesKey()
        if (ksKey == null) {
            android.util.Log.w(TAG, "Keystore unavailable; refusing plaintext fallback encryption")
            return null
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, ksKey)
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val body = Base64.encodeToString(cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            "ks1:$iv:$body"
        } catch (e: java.security.GeneralSecurityException) {
            android.util.Log.w(TAG, "Keystore encryption failed (${e.javaClass.simpleName}); failing closed")
            runCatching { recreateKeystoreAliasIfInvalidated() }
            null
        }
    }

    override fun decrypt(encoded: String): String? {
        val parts = encoded.split(':', limit = 3)
        if (parts.size != 3) return null
        val prefix = parts[0]
        if (prefix != "ks1") {
            // Never decrypt legacy plaintext-keyed "fb1:" blobs; force clean re-authentication
            android.util.Log.w(TAG, "Rejecting legacy non-Keystore session blob prefix=$prefix")
            return null
        }
        val key = getOrCreateAesKey() ?: return null
        return try {
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val body = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (e: java.security.GeneralSecurityException) {
            android.util.Log.w(TAG, "Keystore unavailable or invalidated (${e.javaClass.simpleName}); clearing unreadable session")
            runCatching { recreateKeystoreAliasIfInvalidated() }
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun recreateKeystoreAliasIfInvalidated() {
        runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(KEYSTORE_ALIAS)) {
                ks.deleteEntry(KEYSTORE_ALIAS)
            }
        }
    }

    private fun getOrCreateAesKey(): SecretKey? {
        return runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return@runCatching it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            generator.init(spec)
            generator.generateKey()
        }.getOrNull()
    }

    companion object {
        private const val TAG = "WebSessionVault"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "aio_web_session_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/**
 * Multi-account vault for Gemini Web sessions.
 * - Cookies are encrypted with Android Keystore AES-256-GCM; never written plaintext to disk, logs,
 *   crash reports, backups, or UI state.
 * - UI and ViewModels see [WebAccountRecord] (account IDs & metadata only).
 * - Host-restricted strictly to `gemini.google.com` and `accounts.google.com`.
 */
class WebSessionVault(
    context: Context,
    private val cipher: VaultCipher = AndroidKeyStoreVaultCipher()
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val vaultFile = File(appContext.filesDir, "aio_web_session_vault.json")
    private val lock = Any()
    private val cachedBlobs = LinkedHashMap<String, String>()
    private var lastVaultFileModified = -1L

    private val _accounts = MutableStateFlow<List<WebAccountRecord>>(emptyList())
    val accounts: StateFlow<List<WebAccountRecord>> = _accounts.asStateFlow()

    init {
        synchronized(lock) {
            if (prefs.contains("_jvm_fb_key")) {
                prefs.edit().remove("_jvm_fb_key").apply()
            }
        }
        refreshFromDisk()
    }

    fun refreshFromDisk() {
        synchronized(lock) {
            loadFromDiskOrMigrateLocked(force = true)
        }
    }

    fun listAccounts(): List<WebAccountRecord> = synchronized(lock) {
        ensureFreshFromDiskLocked()
        _accounts.value
    }

    fun findAccount(id: String): WebAccountRecord? = synchronized(lock) {
        ensureFreshFromDiskLocked()
        _accounts.value.firstOrNull { it.id == id }
    }

    fun saveAccountWithCookies(
        existingId: String? = null,
        label: String,
        cookieHeader: String,
        initialModels: List<ModelInfo> = emptyList(),
        initialUsage: UsageSnapshot = UsageSnapshot()
    ): WebAccountRecord {
        val sanitizedHeader = sanitizeCookieHeader(cookieHeader)
        require(extractCookieValue(sanitizedHeader, "__Secure-1PSID").isNotBlank()) {
            "Missing required __Secure-1PSID session cookie."
        }
        val now = System.currentTimeMillis()
        synchronized(lock) {
            ensureFreshFromDiskLocked()
            val current = _accounts.value.toMutableList()
            val targetId = existingId?.takeIf { it.isNotBlank() } ?: "wacct_${UUID.randomUUID().toString().take(8)}"
            val cleanLabel = label.trim().ifBlank { "Account ${current.size + 1}" }.take(40)
            val prev = current.firstOrNull { it.id == targetId }

            storeEncryptedBlobLocked(targetId, sanitizedHeader)

            val psidVal = extractCookieValue(sanitizedHeader, "__Secure-1PSID")
            val masked = "PSID ••••${psidVal.takeLast(4).ifBlank { "****" }}"
            val record = WebAccountRecord(
                id = targetId,
                label = cleanLabel,
                state = WebAccountState.ACTIVE,
                limitedUntilMillis = null,
                usageSnapshot = if (initialUsage.readAtMillis != null) initialUsage else (prev?.usageSnapshot ?: UsageSnapshot()),
                capabilities = prev?.capabilities ?: setOf(
                    GeminiCapability.TEXT,
                    GeminiCapability.STREAMING,
                    GeminiCapability.VISION,
                    GeminiCapability.IMAGE_GEN
                ),
                modelsOffered = initialModels.ifEmpty { prev?.modelsOffered.orEmpty() },
                maskedCookieHint = masked,
                lastGoodAtMillis = now,
                lastRefreshedAtMillis = now,
                cooldownUntilMillis = null
            )

            val idx = current.indexOfFirst { it.id == targetId }
            if (idx >= 0) current[idx] = record else current.add(record)
            persistMetadataLocked(current)
            return record
        }
    }

    fun renameAccount(accountId: String, newLabel: String) {
        val clean = newLabel.trim().take(40)
        if (clean.isBlank()) return
        updateAccount(accountId) { it.copy(label = clean) }
    }

    fun updateAccountState(
        accountId: String,
        state: WebAccountState,
        limitedUntilMillis: Long? = null,
        cooldownUntilMillis: Long? = null
    ) {
        val now = System.currentTimeMillis()
        updateAccount(accountId) { rec ->
            rec.copy(
                state = state,
                limitedUntilMillis = if (state == WebAccountState.LIMITED) limitedUntilMillis else null,
                lastGoodAtMillis = if (state == WebAccountState.ACTIVE) now else rec.lastGoodAtMillis,
                cooldownUntilMillis = cooldownUntilMillis ?: rec.cooldownUntilMillis
            )
        }
    }

    fun updateUsageSnapshot(accountId: String, snapshot: UsageSnapshot) {
        val now = System.currentTimeMillis()
        updateAccount(accountId) { rec ->
            // Store honest usage telemetry without bricking always-available models (Helium/Hydrogen/Flash)
            val nextState = if (rec.state == WebAccountState.LIMITED) WebAccountState.ACTIVE else rec.state
            rec.copy(
                usageSnapshot = snapshot,
                state = nextState,
                limitedUntilMillis = null,
                lastRefreshedAtMillis = now
            )
        }
    }

    fun updateModelsAndCapabilities(
        accountId: String,
        models: List<ModelInfo>,
        capabilities: Set<GeminiCapability>
    ) {
        updateAccount(accountId) { rec ->
            rec.copy(
                modelsOffered = models.ifEmpty { rec.modelsOffered },
                capabilities = rec.capabilities + capabilities
            )
        }
    }

    /** Updates rotated cookies (e.g. __Secure-1PSIDTS) inside encrypted vault immediately. */
    fun mergeRotatedCookies(accountId: String, setCookiePairs: Map<String, String>) {
        if (setCookiePairs.isEmpty()) return
        synchronized(lock) {
            ensureFreshFromDiskLocked()
            val existing = getDecryptedCookieHeaderLocked(accountId).orEmpty()
            if (existing.isBlank()) return
            val map = parseCookiePairs(existing).toMutableMap()
            setCookiePairs.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) map[k.trim()] = v.trim()
            }
            val merged = map.entries.joinToString("; ") { "${it.key}=${it.value}" }
            runCatching { storeEncryptedBlobLocked(accountId, merged) }.onFailure {
                android.util.Log.w("WebSessionVault", "Failed to persist rotated cookies cleanly: ${it.message}")
                return
            }
            val now = System.currentTimeMillis()
            val rotatedAuthCookie = setCookiePairs.keys.any {
                it.equals("__Secure-1PSID", ignoreCase = true) ||
                    it.equals("__Secure-1PSIDTS", ignoreCase = true)
            }
            updateAccountLocked(accountId) { rec ->
                val nextState = if (rotatedAuthCookie && rec.state != WebAccountState.DISABLED) {
                    WebAccountState.ACTIVE
                } else {
                    rec.state
                }
                rec.copy(lastRefreshedAtMillis = now, state = nextState)
            }
        }
    }

    /** Disconnect clears session cookies & WebView CookieManager without deleting the account slot unless requested. */
    fun disconnectAccount(accountId: String) {
        synchronized(lock) {
            ensureFreshFromDiskLocked()
            cachedBlobs.remove(accountId)
            prefs.edit().remove(blobKey(accountId)).commit()
            updateAccountLocked(accountId) {
                it.copy(state = WebAccountState.NEEDS_REAUTH, maskedCookieHint = "Disconnected")
            }
        }
        clearAppWebViewCookies()
    }

    fun removeAccount(accountId: String) {
        synchronized(lock) {
            ensureFreshFromDiskLocked()
            cachedBlobs.remove(accountId)
            prefs.edit().remove(blobKey(accountId)).commit()
            val updated = _accounts.value.filterNot { it.id == accountId }
            persistMetadataLocked(updated)
        }
        clearAppWebViewCookies()
    }

    fun clearAllSessions() {
        synchronized(lock) {
            ensureFreshFromDiskLocked()
            cachedBlobs.clear()
            val editor = prefs.edit()
            prefs.all.keys.forEach { key ->
                if (key.startsWith("blob_") || key == "_jvm_fb_key") {
                    editor.remove(key)
                }
            }
            val disconnected = _accounts.value.map {
                it.copy(state = WebAccountState.NEEDS_REAUTH, maskedCookieHint = "Signed out")
            }
            val arr = JSONArray()
            disconnected.forEach { arr.put(serializeRecord(it)) }
            editor.putString(KEY_ACCOUNTS_METADATA, arr.toString())
            editor.commit()
            _accounts.value = disconnected
            writeVaultFileLocked(disconnected)
        }
        clearAppWebViewCookies()
    }

    fun hasCookies(accountId: String): Boolean =
        !getDecryptedCookieHeader(accountId).isNullOrBlank()

    /** Strictly for the transport / proxy layer — UI/ViewModels must never read this. */
    internal fun getDecryptedCookieHeader(accountId: String): String? {
        synchronized(lock) {
            ensureFreshFromDiskLocked()
            return getDecryptedCookieHeaderLocked(accountId)
        }
    }

    private fun getDecryptedCookieHeaderLocked(accountId: String): String? {
        val prefsPacked = prefs.getString(blobKey(accountId), null)
        // Reject & purge legacy non-Keystore blobs injected into SharedPreferences
        if (prefsPacked != null && !prefsPacked.startsWith("ks1:")) {
            cachedBlobs.remove(accountId)
            prefs.edit().remove(blobKey(accountId)).commit()
            updateAccountLocked(accountId) {
                if (it.state != WebAccountState.NEEDS_REAUTH) {
                    it.copy(state = WebAccountState.NEEDS_REAUTH, maskedCookieHint = "Re-auth required")
                } else it
            }
            return null
        }
        val packed = cachedBlobs[accountId] ?: prefsPacked ?: return null
        val decrypted = decryptString(packed)?.takeIf { it.isNotBlank() }
        if (decrypted == null) {
            cachedBlobs.remove(accountId)
            prefs.edit().remove(blobKey(accountId)).commit()
            updateAccountLocked(accountId) {
                if (it.state != WebAccountState.NEEDS_REAUTH) {
                    it.copy(state = WebAccountState.NEEDS_REAUTH, maskedCookieHint = "Re-auth required")
                } else it
            }
        }
        return decrypted
    }

    private fun updateAccount(accountId: String, transform: (WebAccountRecord) -> WebAccountRecord) {
        synchronized(lock) {
            ensureFreshFromDiskLocked()
            updateAccountLocked(accountId, transform)
        }
    }

    private fun updateAccountLocked(accountId: String, transform: (WebAccountRecord) -> WebAccountRecord) {
        val list = _accounts.value.map { if (it.id == accountId) transform(it) else it }
        persistMetadataLocked(list)
    }

    private fun persistMetadataLocked(list: List<WebAccountRecord>) {
        val arr = JSONArray()
        list.forEach { arr.put(serializeRecord(it)) }
        prefs.edit().putString(KEY_ACCOUNTS_METADATA, arr.toString()).commit()
        _accounts.value = list
        writeVaultFileLocked(list)
    }

    private fun storeEncryptedBlobLocked(accountId: String, cookieHeader: String) {
        val encrypted = encryptString(cookieHeader)
            ?: throw IllegalStateException("Android Keystore encryption unavailable; please sign in again.")
        cachedBlobs[accountId] = encrypted
        prefs.edit()
            .remove("_jvm_fb_key")
            .putString(blobKey(accountId), encrypted)
            .commit()
    }

    private fun ensureFreshFromDiskLocked() {
        val fileMod = if (vaultFile.exists()) vaultFile.lastModified() else -1L
        if (fileMod > 0L && fileMod != lastVaultFileModified) {
            loadFromDiskOrMigrateLocked(force = false)
        }
    }

    private fun loadFromDiskOrMigrateLocked(force: Boolean) {
        if (vaultFile.exists() && vaultFile.length() > 0L) {
            val loaded = runCatching {
                val root = JSONObject(vaultFile.readText(Charsets.UTF_8))
                val arr = root.optJSONArray("accounts") ?: JSONArray()
                val parsed = buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { parseRecord(it) }?.let { add(it) }
                    }
                }
                val blobsObj = root.optJSONObject("blobs")
                val newBlobs = LinkedHashMap<String, String>()
                if (blobsObj != null) {
                    val keys = blobsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = blobsObj.optString(k, "")
                        if (k.isNotBlank() && v.isNotBlank()) newBlobs[k] = v
                    }
                }
                parsed to newBlobs
            }.getOrNull()
            if (loaded != null) {
                cachedBlobs.clear()
                cachedBlobs.putAll(loaded.second)
                _accounts.value = loaded.first
                lastVaultFileModified = vaultFile.lastModified()
                return
            }
        }
        if (force) {
            val raw = prefs.getString(KEY_ACCOUNTS_METADATA, "[]") ?: "[]"
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { parseRecord(it) }?.let { add(it) }
                }
            }
            cachedBlobs.clear()
            prefs.all.forEach { (k, v) ->
                if (k.startsWith("blob_") && v is String && v.isNotBlank()) {
                    cachedBlobs[k.removePrefix("blob_")] = v
                }
            }
            _accounts.value = list
            if (list.isNotEmpty() || cachedBlobs.isNotEmpty()) {
                writeVaultFileLocked(list)
            }
        }
    }

    private fun writeVaultFileLocked(list: List<WebAccountRecord>) {
        runCatching {
            vaultFile.parentFile?.mkdirs()
            val root = JSONObject().apply {
                val arr = JSONArray()
                list.forEach { arr.put(serializeRecord(it)) }
                put("accounts", arr)
                val blobsObj = JSONObject()
                cachedBlobs.forEach { (k, v) -> blobsObj.put(k, v) }
                put("blobs", blobsObj)
            }
            val tmp = File(vaultFile.parentFile, "${vaultFile.name}.tmp")
            FileOutputStream(tmp).use { fos ->
                fos.write(root.toString().toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            runCatching {
                tmp.setReadable(false, false)
                tmp.setReadable(true, true)
                tmp.setWritable(false, false)
                tmp.setWritable(true, true)
            }
            if (!tmp.renameTo(vaultFile)) {
                tmp.copyTo(vaultFile, overwrite = true)
                tmp.delete()
            }
            lastVaultFileModified = vaultFile.lastModified()
        }
    }

    private fun blobKey(accountId: String): String = "blob_$accountId"

    internal fun encryptString(plaintext: String): String? = cipher.encrypt(plaintext)

    internal fun decryptString(encoded: String): String? = cipher.decrypt(encoded)

    private fun serializeRecord(r: WebAccountRecord): JSONObject = JSONObject().apply {
        put("id", r.id)
        put("label", r.label)
        put("state", r.state.name)
        if (r.limitedUntilMillis != null) put("limitedUntilMillis", r.limitedUntilMillis)
        put("maskedCookieHint", ProtocolRedactor.redact(r.maskedCookieHint))
        put("lastGoodAtMillis", r.lastGoodAtMillis)
        put("lastRefreshedAtMillis", r.lastRefreshedAtMillis)
        if (r.cooldownUntilMillis != null) put("cooldownUntilMillis", r.cooldownUntilMillis)
        put("capabilities", JSONArray(r.capabilities.map { it.name }))
        put("usage", JSONObject().apply {
            r.usageSnapshot.currentPercent?.let { put("currentPercent", it) }
            r.usageSnapshot.currentResetAt?.let { put("currentResetAt", it) }
            r.usageSnapshot.currentResetAtMillis?.let { put("currentResetAtMillis", it) }
            r.usageSnapshot.weeklyPercent?.let { put("weeklyPercent", it) }
            r.usageSnapshot.weeklyResetAt?.let { put("weeklyResetAt", it) }
            r.usageSnapshot.readAtMillis?.let { put("readAtMillis", it) }
            put("isEstimated", r.usageSnapshot.isEstimated)
        })
        put("models", JSONArray().apply {
            r.modelsOffered.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("displayName", m.displayName)
                    put("shortName", m.shortName)
                    put("isAlwaysAvailable", m.isAlwaysAvailable)
                    put("isLimitedTier", m.isLimitedTier)
                })
            }
        })
    }

    private fun parseRecord(obj: JSONObject): WebAccountRecord? {
        val id = obj.optString("id", "").trim()
        if (id.isBlank()) return null
        val state = runCatching { WebAccountState.valueOf(obj.optString("state", "ACTIVE")) }
            .getOrDefault(WebAccountState.ACTIVE)
        val caps = buildSet {
            val arr = obj.optJSONArray("capabilities") ?: JSONArray()
            for (i in 0 until arr.length()) {
                runCatching { GeminiCapability.valueOf(arr.optString(i)) }.getOrNull()?.let { add(it) }
            }
        }
        val usageObj = obj.optJSONObject("usage")
        val usage = if (usageObj != null) {
            UsageSnapshot(
                currentPercent = if (usageObj.has("currentPercent")) usageObj.optInt("currentPercent") else null,
                currentResetAt = usageObj.optString("currentResetAt", "").takeIf { it.isNotBlank() },
                currentResetAtMillis = if (usageObj.has("currentResetAtMillis")) usageObj.optLong("currentResetAtMillis") else null,
                weeklyPercent = if (usageObj.has("weeklyPercent")) usageObj.optInt("weeklyPercent") else null,
                weeklyResetAt = usageObj.optString("weeklyResetAt", "").takeIf { it.isNotBlank() },
                readAtMillis = if (usageObj.has("readAtMillis")) usageObj.optLong("readAtMillis") else null,
                isEstimated = usageObj.optBoolean("isEstimated", false)
            )
        } else UsageSnapshot()
        val models = buildList {
            val arr = obj.optJSONArray("models") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                val mid = m.optString("id", "").trim()
                if (mid.isNotBlank()) {
                    add(
                        ModelInfo(
                            id = mid,
                            displayName = m.optString("displayName", mid),
                            shortName = m.optString("shortName", mid),
                            isAlwaysAvailable = m.optBoolean("isAlwaysAvailable", false),
                            isLimitedTier = m.optBoolean("isLimitedTier", false)
                        )
                    )
                }
            }
        }
        return WebAccountRecord(
            id = id,
            label = obj.optString("label", id).ifBlank { id },
            state = state,
            limitedUntilMillis = if (obj.has("limitedUntilMillis")) obj.optLong("limitedUntilMillis") else null,
            usageSnapshot = usage,
            capabilities = caps,
            modelsOffered = models,
            maskedCookieHint = obj.optString("maskedCookieHint", ""),
            lastGoodAtMillis = obj.optLong("lastGoodAtMillis", 0L),
            lastRefreshedAtMillis = obj.optLong("lastRefreshedAtMillis", 0L),
            cooldownUntilMillis = if (obj.has("cooldownUntilMillis")) obj.optLong("cooldownUntilMillis") else null
        )
    }

    companion object {
        const val PREFS_NAME = "aio_web_session_vault"
        private const val KEY_ACCOUNTS_METADATA = "accounts_meta_v1"

        fun sanitizeCookieHeader(raw: String): String {
            val cleaned = raw.trim()
                .removePrefix("Cookie:")
                .removePrefix("cookie:")
                .trim()
            val pairs = parseCookiePairs(cleaned)
            return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }

        fun buildFromManualPair(psid: String, psidts: String?): String {
            val p1 = psid.trim().removePrefix("__Secure-1PSID=").trim()
            val p2 = psidts?.trim()?.removePrefix("__Secure-1PSIDTS=")?.trim().orEmpty()
            return buildString {
                append("__Secure-1PSID=").append(p1)
                if (p2.isNotBlank()) {
                    append("; __Secure-1PSIDTS=").append(p2)
                }
            }
        }

        fun extractCookieValue(cookieHeader: String, name: String): String {
            return parseCookiePairs(cookieHeader).entries
                .firstOrNull { it.key.equals(name, ignoreCase = true) }
                ?.value.orEmpty()
        }

        fun parseCookiePairs(cookieHeader: String): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            cookieHeader.split(';').forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = part.substring(0, eq).trim()
                    val v = part.substring(eq + 1).trim()
                    if (k.isNotBlank() && v.isNotBlank()) {
                        map[k] = v
                    }
                }
            }
            return map
        }

        fun mergeCookieHeaders(existing: String, incoming: String): String {
            val map = LinkedHashMap<String, String>()
            parseCookiePairs(existing).forEach { (k, v) -> map[k] = v }
            parseCookiePairs(incoming).forEach { (k, v) -> map[k] = v }
            return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }

        fun clearAppWebViewCookies() {
            runCatching {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            }
        }

        suspend fun clearAppWebViewCookiesAndAwait() {
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                val resumed = java.util.concurrent.atomic.AtomicBoolean(false)
                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.removeAllCookies {
                        runCatching { cm.flush() }
                        if (resumed.compareAndSet(false, true)) cont.resume(Unit)
                    }
                }.onFailure {
                    if (resumed.compareAndSet(false, true)) cont.resume(Unit)
                }
            }
        }
    }
}
