package com.example.gemini.android

import android.content.Context
import com.example.gemini.protocol.ProtocolRedactor
import org.json.JSONObject
import java.io.File

data class RequestJournalEntry(
    val requestId: String,
    val accountId: String,
    val conversationId: String,
    val localConversationId: String = "",
    val prompt: String,
    val state: String, // RUNNING | COMPLETED | INTERRUPTED
    val partialText: String,
    val partialThought: String,
    val modelId: String,
    val updatedAtMillis: Long
)

/**
 * Cookie-free crash and kill recovery journal persisted in short bursts for each in-flight turn.
 * Deleted when the turn completes normally; if AIO crashes or is force-stopped mid-stream, the
 * partial reply is restored with Continue / Retry actions on next launch.
 */
class RequestJournalStore(context: Context) {
    private val journalDir = File(context.applicationContext.filesDir, "aio_request_journals").apply { mkdirs() }
    private val lock = Any()

    fun upsert(entry: RequestJournalEntry) {
        synchronized(lock) {
            runCatching {
                val target = File(journalDir, "${sanitizeFileName(entry.requestId)}.json")
                val tmp = File(journalDir, "${sanitizeFileName(entry.requestId)}.json.tmp")
                val obj = JSONObject().apply {
                    put("requestId", entry.requestId)
                    put("accountId", entry.accountId)
                    put("conversationId", entry.conversationId)
                    put("localConversationId", entry.localConversationId)
                    put("prompt", ProtocolRedactor.redact(entry.prompt.take(2000)))
                    put("state", entry.state)
                    put("partialText", ProtocolRedactor.redact(entry.partialText))
                    put("partialThought", ProtocolRedactor.redact(entry.partialThought.take(4000)))
                    put("modelId", entry.modelId)
                    put("updatedAtMillis", entry.updatedAtMillis)
                }
                tmp.writeText(obj.toString())
                if (!tmp.renameTo(target)) {
                    target.writeText(obj.toString())
                    tmp.delete()
                }
            }
        }
    }

    fun delete(requestId: String) {
        synchronized(lock) {
            runCatching { File(journalDir, "${sanitizeFileName(requestId)}.json").delete() }
            runCatching { File(journalDir, "${sanitizeFileName(requestId)}.json.tmp").delete() }
        }
    }

    fun listRecoverableForConversation(conversationId: String): List<RequestJournalEntry> {
        if (conversationId.isBlank()) return emptyList()
        synchronized(lock) {
            return listAll().filter {
                (it.localConversationId == conversationId || it.conversationId == conversationId) &&
                    (it.state == "RUNNING" || it.state == "INTERRUPTED")
            }
        }
    }

    fun listAll(): List<RequestJournalEntry> {
        synchronized(lock) {
            val files = journalDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
            return files.mapNotNull { file ->
                runCatching {
                    val obj = JSONObject(file.readText())
                    RequestJournalEntry(
                        requestId = obj.optString("requestId"),
                        accountId = obj.optString("accountId"),
                        conversationId = obj.optString("conversationId"),
                        localConversationId = obj.optString("localConversationId"),
                        prompt = obj.optString("prompt"),
                        state = obj.optString("state", "INTERRUPTED"),
                        partialText = obj.optString("partialText"),
                        partialThought = obj.optString("partialThought"),
                        modelId = obj.optString("modelId"),
                        updatedAtMillis = obj.optLong("updatedAtMillis", file.lastModified())
                    )
                }.getOrNull()
            }.sortedByDescending { it.updatedAtMillis }
        }
    }

    fun totalDiskBytes(): Long {
        val files = journalDir.listFiles() ?: return 0L
        return files.sumOf { it.length() }
    }

    private fun sanitizeFileName(id: String): String =
        id.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "req" }
}
