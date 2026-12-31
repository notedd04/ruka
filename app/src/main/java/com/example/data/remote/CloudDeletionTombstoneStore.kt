package com.example.data.remote

import android.content.Context
import com.example.engine.AtomicDiskWriter
import org.json.JSONObject
import java.io.File

/**
 * Persists deletion tombstones and per-account synced-ID manifests atomically on disk
 * so local deletes propagate to Firestore instead of being resurrected on next sync,
 * and remote deletes made on another device clean up matching unchanged local rows.
 */
class CloudDeletionTombstoneStore(private val stateFile: File) {

    constructor(context: Context) : this(
        File(context.applicationContext.filesDir, FILENAME)
    )

    private val lock = Any()

    fun recordDeletion(
        collection: String,
        rawId: String,
        deletedAtMillis: Long = System.currentTimeMillis()
    ) = synchronized(lock) {
        val docId = sanitizeCloudId(rawId)
        val root = readRootLocked()
        val tombstones = root.optJSONObject(KEY_TOMBSTONES) ?: JSONObject()
        val colObj = tombstones.optJSONObject(collection) ?: JSONObject()
        val existing = colObj.optLong(docId, 0L)
        if (deletedAtMillis > existing) {
            colObj.put(docId, deletedAtMillis)
            tombstones.put(collection, colObj)
            root.put(KEY_TOMBSTONES, tombstones)
            writeRootLocked(root)
        }
    }

    fun getTombstones(collection: String): Map<String, Long> = synchronized(lock) {
        val root = readRootLocked()
        val colObj = root.optJSONObject(KEY_TOMBSTONES)?.optJSONObject(collection) ?: return emptyMap()
        buildMap {
            val keys = colObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val ts = colObj.optLong(k, 0L)
                if (k.isNotBlank() && ts > 0L) put(k, ts)
            }
        }
    }

    fun clearTombstone(collection: String, rawId: String) = synchronized(lock) {
        val docId = sanitizeCloudId(rawId)
        val root = readRootLocked()
        val tombstones = root.optJSONObject(KEY_TOMBSTONES) ?: return
        val colObj = tombstones.optJSONObject(collection) ?: return
        if (colObj.has(docId)) {
            colObj.remove(docId)
            tombstones.put(collection, colObj)
            root.put(KEY_TOMBSTONES, tombstones)
            writeRootLocked(root)
        }
    }

    fun loadSyncedManifest(uid: String, collection: String): Map<String, Long> = synchronized(lock) {
        if (uid.isBlank()) return emptyMap()
        val root = readRootLocked()
        val colObj = root.optJSONObject(KEY_MANIFESTS)
            ?.optJSONObject(uid)
            ?.optJSONObject(collection)
            ?: return emptyMap()
        buildMap {
            val keys = colObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val ts = colObj.optLong(k, 0L)
                if (k.isNotBlank()) put(k, ts)
            }
        }
    }

    fun saveSyncedManifest(uid: String, collection: String, syncedIds: Map<String, Long>) = synchronized(lock) {
        if (uid.isBlank()) return
        val root = readRootLocked()
        val manifests = root.optJSONObject(KEY_MANIFESTS) ?: JSONObject()
        val userObj = manifests.optJSONObject(uid) ?: JSONObject()
        val colObj = JSONObject()
        syncedIds.forEach { (id, ts) ->
            if (id.isNotBlank()) colObj.put(id, ts)
        }
        userObj.put(collection, colObj)
        manifests.put(uid, userObj)
        root.put(KEY_MANIFESTS, manifests)
        writeRootLocked(root)
    }

    fun clearAll() = synchronized(lock) {
        runCatching {
            if (stateFile.exists()) stateFile.delete()
        }
    }

    private fun readRootLocked(): JSONObject {
        if (!stateFile.exists()) return JSONObject()
        return runCatching {
            JSONObject(stateFile.readText(Charsets.UTF_8))
        }.getOrDefault(JSONObject())
    }

    private fun writeRootLocked(root: JSONObject) {
        runCatching {
            AtomicDiskWriter.writeTextAtomically(stateFile, root.toString())
        }
    }

    companion object {
        private const val FILENAME = "aio_cloud_tombstones.json"
        private const val KEY_TOMBSTONES = "tombstones"
        private const val KEY_MANIFESTS = "manifests"

        const val COL_WORKSPACES = "workspaces"
        const val COL_CONVERSATIONS = "conversations"
        const val COL_KNOWLEDGE = "knowledge"
        const val COL_WORKFLOWS = "workflows"
        const val COL_MODEL_COLLECTIONS = "model_collections"

        fun sanitizeCloudId(raw: String): String {
            val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
            return cleaned.ifBlank { "item_${System.currentTimeMillis()}" }
        }
    }
}
