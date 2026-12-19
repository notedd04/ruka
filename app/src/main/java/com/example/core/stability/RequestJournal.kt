package com.example.core.stability

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileWriter

data class RecoveredTurnJournal(
    val requestId: String,
    val accountId: String,
    val conversationId: String,
    val promptText: String,
    val state: String,
    val accumulatedText: String,
    val updatedAtMillis: Long
)

/**
 * Append-only per-turn request journal in app-private storage (Spec v2 Section 11.1 & 11.2).
 * Never stores cookies or secrets. Deleted immediately when a turn completes normally.
 * Allows recovery of partial replies with Continue / Retry after a crash or process kill.
 */
class RequestJournal(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "request_journals").apply { mkdirs() }
    private val lock = Any()

    fun beginTurn(
        requestId: String,
        accountId: String,
        conversationId: String,
        promptText: String
    ) {
        synchronized(lock) {
            runCatching {
                val meta = JSONObject().apply {
                    put("requestId", requestId)
                    put("accountId", accountId)
                    put("conversationId", conversationId)
                    put("promptText", AioDiagnosticsLogger.redactSecrets(promptText.take(2_000)))
                    put("state", "RUNNING")
                    put("updatedAtMillis", System.currentTimeMillis())
                }
                val metaFile = metaFile(requestId)
                val tmp = File(dir, "${metaFile.name}.tmp")
                tmp.writeText(meta.toString())
                tmp.renameTo(metaFile)
                framesFile(requestId).writeText("")
            }
        }
    }

    fun appendDelta(requestId: String, redactedTextChunk: String) {
        if (redactedTextChunk.isEmpty()) return
        synchronized(lock) {
            runCatching {
                FileWriter(framesFile(requestId), true).use { fw ->
                    fw.write(AioDiagnosticsLogger.redactSecrets(redactedTextChunk))
                }
                val mf = metaFile(requestId)
                if (mf.isFile) {
                    val obj = JSONObject(mf.readText())
                    obj.put("updatedAtMillis", System.currentTimeMillis())
                    val tmp = File(dir, "${mf.name}.tmp")
                    tmp.writeText(obj.toString())
                    tmp.renameTo(mf)
                }
            }
        }
    }

    fun markCompleted(requestId: String) {
        synchronized(lock) {
            runCatching {
                metaFile(requestId).delete()
                framesFile(requestId).delete()
            }
        }
    }

    fun markInterrupted(requestId: String, state: String = "INTERRUPTED") {
        synchronized(lock) {
            runCatching {
                val mf = metaFile(requestId)
                if (!mf.isFile) return@runCatching
                val obj = JSONObject(mf.readText())
                obj.put("state", state)
                obj.put("updatedAtMillis", System.currentTimeMillis())
                val tmp = File(dir, "${mf.name}.tmp")
                tmp.writeText(obj.toString())
                tmp.renameTo(mf)
            }
        }
    }

    fun listRecoverableTurns(): List<RecoveredTurnJournal> = synchronized(lock) {
        val out = mutableListOf<RecoveredTurnJournal>()
        dir.listFiles { f -> f.isFile && f.name.endsWith(".meta.json") }?.forEach { mf ->
            runCatching {
                val obj = JSONObject(mf.readText())
                val reqId = obj.optString("requestId")
                if (reqId.isBlank()) return@runCatching
                val textFile = framesFile(reqId)
                val body = if (textFile.isFile) textFile.readText() else ""
                out += RecoveredTurnJournal(
                    requestId = reqId,
                    accountId = obj.optString("accountId"),
                    conversationId = obj.optString("conversationId"),
                    promptText = obj.optString("promptText"),
                    state = obj.optString("state", "INTERRUPTED"),
                    accumulatedText = body,
                    updatedAtMillis = obj.optLong("updatedAtMillis", 0L)
                )
            }
        }
        out.sortedByDescending { it.updatedAtMillis }
    }

    fun discard(requestId: String) = markCompleted(requestId)

    private fun metaFile(requestId: String): File = File(dir, "${safeId(requestId)}.meta.json")
    private fun framesFile(requestId: String): File = File(dir, "${safeId(requestId)}.frames.txt")

    private fun safeId(raw: String): String = raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)
}
