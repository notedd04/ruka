package com.example.gemini.android

import android.content.Context
import android.content.SharedPreferences
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.AioContainer
import com.example.gemini.protocol.GeminiWebProtocol
import com.example.gemini.protocol.RemoteChatIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class RemoteChatMapping(
    val localConversationId: String,
    val accountId: String,
    val remoteConversationId: String,
    val lastResponseId: String,
    val chosenCandidateId: String,
    val uploadedSourceHashes: List<String> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class ContinuousTaskRecord(
    val conversationId: String,
    val currentRequest: String,
    val planStep: String,
    val pendingToolCall: String,
    val lastGoodSnapshot: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class RemoteGeminiChatSummary(
    val remoteConversationId: String,
    val title: String,
    val accountId: String
)

/**
 * Manages 1:1 local-to-remote Gemini conversation mappings, continuous task records,
 * remote history listing/import, and scheduled idle cookie-refresh WorkManager job
 * (Spec v2 Sections 6.4, 15, 15.1).
 */
class GeminiAccountSyncManager(
    context: Context,
    private val vault: GeminiWebAccountVault,
    private val webClient: GeminiWebClient
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val appContext = context.applicationContext
    private val lock = Any()

    fun getMapping(localConversationId: String, accountId: String): RemoteChatMapping? = synchronized(lock) {
        val all = loadMappingsLocked()
        val key = mappingKey(localConversationId, accountId)
        val obj = all.optJSONObject(key) ?: return null
        RemoteChatMapping(
            localConversationId = localConversationId,
            accountId = accountId,
            remoteConversationId = obj.optString("cid"),
            lastResponseId = obj.optString("rid"),
            chosenCandidateId = obj.optString("rcid"),
            uploadedSourceHashes = obj.optJSONArray("hashes")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }
            }.orEmpty(),
            updatedAtMs = obj.optLong("updatedAt", 0L)
        )
    }

    fun saveMapping(
        localConversationId: String,
        accountId: String,
        remoteIds: RemoteChatIds,
        uploadedSourceHashes: List<String>? = null
    ) = synchronized(lock) {
        if (localConversationId.isBlank() || accountId.isBlank()) return
        val all = loadMappingsLocked()
        val key = mappingKey(localConversationId, accountId)
        val obj = all.optJSONObject(key) ?: JSONObject()
        obj.put("cid", remoteIds.conversationId)
        obj.put("rid", remoteIds.responseId)
        obj.put("rcid", remoteIds.candidateId)
        if (uploadedSourceHashes != null) {
            obj.put("hashes", JSONArray(uploadedSourceHashes.distinct()))
        }
        obj.put("updatedAt", System.currentTimeMillis())
        all.put(key, obj)
        prefs.edit().putString(KEY_MAPPINGS, all.toString()).apply()
    }

    fun saveTaskRecord(record: ContinuousTaskRecord) = synchronized(lock) {
        val all = runCatching { JSONObject(prefs.getString(KEY_TASKS, "{}").orEmpty()) }.getOrElse { JSONObject() }
        all.put(record.conversationId, JSONObject().apply {
            put("req", record.currentRequest)
            put("step", record.planStep)
            put("tool", record.pendingToolCall)
            put("snap", record.lastGoodSnapshot)
            put("updatedAt", record.updatedAtMs)
        })
        prefs.edit().putString(KEY_TASKS, all.toString()).apply()
    }

    fun getTaskRecord(conversationId: String): ContinuousTaskRecord? = synchronized(lock) {
        val all = runCatching { JSONObject(prefs.getString(KEY_TASKS, "{}").orEmpty()) }.getOrNull() ?: return null
        val obj = all.optJSONObject(conversationId) ?: return null
        ContinuousTaskRecord(
            conversationId = conversationId,
            currentRequest = obj.optString("req"),
            planStep = obj.optString("step"),
            pendingToolCall = obj.optString("tool"),
            lastGoodSnapshot = obj.optString("snap"),
            updatedAtMs = obj.optLong("updatedAt", 0L)
        )
    }

    fun clearMappingsForAccount(accountId: String) = synchronized(lock) {
        val all = loadMappingsLocked()
        val suffix = "|$accountId"
        val kept = JSONObject()
        val keys = all.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (!k.endsWith(suffix)) kept.put(k, all.opt(k))
        }
        prefs.edit().putString(KEY_MAPPINGS, kept.toString()).apply()
    }

    suspend fun listRemoteChats(accountId: String): Result<List<RemoteGeminiChatSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val cookies = vault.getCookies(accountId)
            check(GeminiWebProtocol.hasMinimumAuthCookie(cookies)) { "Account not connected." }
            val req = Request.Builder()
                .url("${GeminiWebProtocol.URL_BATCH_EXECUTE}?rpcids=MaZiqc&hl=en&rt=c")
                .header("Cookie", GeminiWebProtocol.formatCookieHeader(cookies))
                .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                .header("Origin", "https://gemini.google.com")
                .header("Referer", GeminiWebProtocol.URL_APP)
                .header("User-Agent", GeminiWebClient.CHROME_USER_AGENT)
                .post(GeminiWebProtocol.buildListChatsBatchBody().toRequestBody("application/x-www-form-urlencoded;charset=UTF-8".toMediaType()))
                .build()
            webClient.getOkHttpClient().newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "Sync failed (HTTP ${resp.code})" }
                val body = resp.body?.string().orEmpty()
                val matches = Regex(""""(c_[A-Za-z0-9_-]{8,})","([^"]{1,80})"""").findAll(body)
                val seen = linkedSetOf<String>()
                matches.mapNotNull { m ->
                    val id = m.groupValues[1]
                    val title = m.groupValues[2].trim()
                    if (seen.add(id) && title.isNotBlank()) {
                        RemoteGeminiChatSummary(remoteConversationId = id, title = title, accountId = accountId)
                    } else null
                }.take(25).toList()
            }
        }
    }

    fun schedulePeriodicCookieRefresh() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<GeminiCookieRefreshWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            WORK_NAME_REFRESH,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun mappingKey(localId: String, acctId: String) = "$localId|$acctId"

    private fun loadMappingsLocked(): JSONObject =
        runCatching { JSONObject(prefs.getString(KEY_MAPPINGS, "{}").orEmpty()) }.getOrElse { JSONObject() }

    companion object {
        private const val PREFS_NAME = "aio_gemini_web_sync"
        private const val KEY_MAPPINGS = "remote_chat_mappings"
        private const val KEY_TASKS = "continuous_task_records"
        private const val WORK_NAME_REFRESH = "aio_gemini_cookie_refresh"
    }
}

class GeminiCookieRefreshWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = AioContainer.getInstance(applicationContext)
        val accounts = container.geminiWebVault.listAccounts()
        accounts.forEach { acct ->
            runCatching { container.geminiWebClient.rotateCookies(acct.id) }
        }
        return Result.success()
    }
}
