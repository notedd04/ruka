package com.example.gemini.android

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.gemini.protocol.AccountCapabilities
import com.example.gemini.protocol.GeminiAccountState
import com.example.gemini.protocol.GeminiWebProtocol
import com.example.gemini.protocol.UsageSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * UI-safe metadata record for a saved Gemini web-session account.
 * NEVER exposes raw cookies outside the vault/transport layer (Spec v2 Section 5.3 & 17).
 */
data class GeminiWebAccountSummary(
    val id: String,
    val label: String,
    val state: GeminiAccountState,
    val usage: UsageSnapshot?,
    val capabilities: AccountCapabilities,
    val lastGoodAtMs: Long,
    val cooldownUntilMs: Long,
    val hasRotatablePsidts: Boolean,
    val maskedPreview: String
)

/**
 * Android Keystore AES-GCM multi-account cookie vault (`aio_gemini_web_vault.xml`).
 * Excluded from Auto Backup & device transfer in backup_rules.xml & data_extraction_rules.xml.
 */
class GeminiWebAccountVault(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _accounts = MutableStateFlow<List<GeminiWebAccountSummary>>(emptyList())
    val accounts: StateFlow<List<GeminiWebAccountSummary>> = _accounts.asStateFlow()

    init {
        _accounts.value = loadSummariesLocked()
    }

    fun listAccounts(): List<GeminiWebAccountSummary> = synchronized(lock) {
        loadSummariesLocked()
    }

    fun getCookies(accountId: String): Map<String, String> = synchronized(lock) {
        val rec = loadRawArrayLocked().let { arr ->
            (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optString("id") == accountId }
        } ?: return emptyMap()
        val encrypted = rec.optString("cookieBlob")
        if (encrypted.isBlank()) return emptyMap()
        val plainJson = decrypt(encrypted) ?: return emptyMap()
        val obj = runCatching { JSONObject(plainJson) }.getOrNull() ?: return emptyMap()
        val map = linkedMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k)
            if (k.isNotBlank() && v.isNotBlank()) map[k] = v
        }
        map
    }

    fun upsertAccount(
        id: String = "acct_${UUID.randomUUID().toString().take(8)}",
        label: String,
        cookies: Map<String, String>,
        state: GeminiAccountState = GeminiAccountState.ACTIVE
    ): GeminiWebAccountSummary = synchronized(lock) {
        val scoped = cookies.filterKeys { k ->
            k == GeminiWebProtocol.COOKIE_1PSID ||
                k == GeminiWebProtocol.COOKIE_1PSIDTS ||
                k.startsWith("__Secure-1PSID") ||
                k.startsWith("__Secure-3PSID") ||
                k == "NID" || k == "SAPISID" || k == "HSID" || k == "SSID" || k == "APISID" || k == "SID"
        }
        val arr = loadRawArrayLocked()
        var existingIdx = -1
        for (i in 0 until arr.length()) {
            if (arr.getJSONObject(i).optString("id") == id) {
                existingIdx = i
                break
            }
        }
        val obj = if (existingIdx >= 0) arr.getJSONObject(existingIdx) else JSONObject()
        val plainCookiesJson = JSONObject(scoped).toString()
        val psid = scoped[GeminiWebProtocol.COOKIE_1PSID].orEmpty()
        obj.put("id", id)
        obj.put("label", label.trim().ifBlank { "Account ${arr.length() + 1}" })
        obj.put("cookieBlob", encrypt(plainCookiesJson))
        obj.put("state", state.name)
        obj.put("lastGoodAtMs", if (state == GeminiAccountState.ACTIVE) System.currentTimeMillis() else obj.optLong("lastGoodAtMs", 0L))
        obj.put("hasPsidts", !scoped[GeminiWebProtocol.COOKIE_1PSIDTS].isNullOrBlank())
        obj.put("maskedPreview", maskToken(psid))
        if (!obj.has("cooldownUntilMs")) obj.put("cooldownUntilMs", 0L)
        if (!obj.has("capabilities")) {
            obj.put("capabilities", JSONObject().apply {
                put("image", true)
                put("audio", false)
                put("music", false)
                put("podcast", false)
                put("video", false)
                put("extensions", false)
            })
        }
        if (existingIdx >= 0) arr.put(existingIdx, obj) else arr.put(obj)
        saveRawArrayLocked(arr)
        refreshFlowLocked()
        parseSummary(obj)
    }

    fun updateRotatedCookies(accountId: String, updated: Map<String, String>) = synchronized(lock) {
        if (updated.isEmpty()) return
        val current = getCookies(accountId).toMutableMap()
        var changed = false
        updated.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank() && current[k] != v) {
                current[k] = v
                changed = true
            }
        }
        if (!changed) return
        val arr = loadRawArrayLocked()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.optString("id") == accountId) {
                obj.put("cookieBlob", encrypt(JSONObject(current).toString()))
                obj.put("hasPsidts", !current[GeminiWebProtocol.COOKIE_1PSIDTS].isNullOrBlank())
                obj.put("maskedPreview", maskToken(current[GeminiWebProtocol.COOKIE_1PSID].orEmpty()))
                saveRawArrayLocked(arr)
                refreshFlowLocked()
                break
            }
        }
    }

    fun updateLabel(accountId: String, newLabel: String) = synchronized(lock) {
        val clean = newLabel.trim()
        if (clean.isEmpty()) return
        mutateAccountLocked(accountId) { it.put("label", clean) }
    }

    fun updateState(
        accountId: String,
        state: GeminiAccountState,
        cooldownUntilMs: Long = 0L,
        markGoodNow: Boolean = false
    ) = synchronized(lock) {
        mutateAccountLocked(accountId) { obj ->
            obj.put("state", state.name)
            obj.put("cooldownUntilMs", cooldownUntilMs)
            if (markGoodNow) obj.put("lastGoodAtMs", System.currentTimeMillis())
        }
    }

    fun updateUsage(accountId: String, usage: UsageSnapshot) = synchronized(lock) {
        mutateAccountLocked(accountId) { obj ->
            obj.put("usage", JSONObject().apply {
                usage.currentPercent?.let { put("currentPercent", it) }
                usage.currentResetsAt?.let { put("currentResetsAt", it) }
                usage.weeklyPercent?.let { put("weeklyPercent", it) }
                usage.weeklyResetsAt?.let { put("weeklyResetsAt", it) }
                put("readAtEpochMs", usage.readAtEpochMs)
                put("isEstimated", usage.isEstimated)
            })
        }
    }

    fun updateCapabilities(accountId: String, caps: AccountCapabilities) = synchronized(lock) {
        mutateAccountLocked(accountId) { obj ->
            obj.put("capabilities", JSONObject().apply {
                put("image", caps.image)
                put("audio", caps.audio)
                put("music", caps.music)
                put("podcast", caps.podcast)
                put("video", caps.video)
                put("extensions", caps.extensions)
            })
        }
    }

    fun removeAccount(accountId: String) = synchronized(lock) {
        val arr = loadRawArrayLocked()
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.optString("id") != accountId) {
                kept.put(obj)
            }
        }
        saveRawArrayLocked(kept)
        refreshFlowLocked()
    }

    fun clearAll() = synchronized(lock) {
        prefs.edit().remove(KEY_ACCOUNTS).apply()
        _accounts.value = emptyList()
    }

    private fun mutateAccountLocked(accountId: String, block: (JSONObject) -> Unit) {
        val arr = loadRawArrayLocked()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.optString("id") == accountId) {
                block(obj)
                saveRawArrayLocked(arr)
                refreshFlowLocked()
                return
            }
        }
    }

    private fun loadRawArrayLocked(): JSONArray {
        val raw = prefs.getString(KEY_ACCOUNTS, null).orEmpty()
        return runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
    }

    private fun saveRawArrayLocked(arr: JSONArray) {
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    private fun loadSummariesLocked(): List<GeminiWebAccountSummary> {
        val arr = loadRawArrayLocked()
        return (0 until arr.length()).mapNotNull { i ->
            runCatching { parseSummary(arr.getJSONObject(i)) }.getOrNull()
        }
    }

    private fun refreshFlowLocked() {
        _accounts.value = loadSummariesLocked()
    }

    private fun parseSummary(obj: JSONObject): GeminiWebAccountSummary {
        val state = GeminiAccountState.entries.firstOrNull { it.name == obj.optString("state") }
            ?: GeminiAccountState.ACTIVE
        val usageObj = obj.optJSONObject("usage")
        val usage = usageObj?.let {
            UsageSnapshot(
                currentPercent = if (it.has("currentPercent")) it.optInt("currentPercent") else null,
                currentResetsAt = it.optString("currentResetsAt").takeIf { s -> s.isNotBlank() },
                weeklyPercent = if (it.has("weeklyPercent")) it.optInt("weeklyPercent") else null,
                weeklyResetsAt = it.optString("weeklyResetsAt").takeIf { s -> s.isNotBlank() },
                readAtEpochMs = it.optLong("readAtEpochMs", 0L),
                isEstimated = it.optBoolean("isEstimated", false)
            )
        }
        val capsObj = obj.optJSONObject("capabilities")
        val caps = AccountCapabilities(
            image = capsObj?.optBoolean("image", true) ?: true,
            audio = capsObj?.optBoolean("audio", false) ?: false,
            music = capsObj?.optBoolean("music", false) ?: false,
            podcast = capsObj?.optBoolean("podcast", false) ?: false,
            video = capsObj?.optBoolean("video", false) ?: false,
            extensions = capsObj?.optBoolean("extensions", false) ?: false
        )
        return GeminiWebAccountSummary(
            id = obj.optString("id"),
            label = obj.optString("label", "Account"),
            state = state,
            usage = usage,
            capabilities = caps,
            lastGoodAtMs = obj.optLong("lastGoodAtMs", 0L),
            cooldownUntilMs = obj.optLong("cooldownUntilMs", 0L),
            hasRotatablePsidts = obj.optBoolean("hasPsidts", false),
            maskedPreview = obj.optString("maskedPreview", "••••••••")
        )
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(1 + iv.size + ct.size)
        packed[0] = iv.size.toByte()
        System.arraycopy(iv, 0, packed, 1, iv.size)
        System.arraycopy(ct, 0, packed, 1 + iv.size, ct.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? = runCatching {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = packed[0].toInt() and 0xFF
        val iv = packed.copyOfRange(1, 1 + ivLen)
        val ct = packed.copyOfRange(1 + ivLen, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    private fun maskToken(token: String): String {
        if (token.length <= 8) return "••••••••"
        return "••••${token.takeLast(4)}"
    }

    companion object {
        const val PREFS_NAME = "aio_gemini_web_vault"
        private const val KEY_ACCOUNTS = "accounts_json"
        private const val KEY_ALIAS = "aio_gemini_web_aes_key_v1"
    }
}
