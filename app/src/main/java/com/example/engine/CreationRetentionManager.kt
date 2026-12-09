package com.example.engine

import android.content.Context
import com.example.data.local.AioDatabase
import com.example.data.local.deleteManagedMediaFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class CleanupSummary(
    val removedCreations: Int,
    val removedMediaAssets: Int,
    val removedCacheFiles: Int,
    val freedBytes: Long
) {
    val totalRemovedItems: Int get() = removedCreations + removedMediaAssets
}

data class PendingRetentionCleanup(
    val expiredCreations: List<com.example.data.local.DevFileEntity>,
    val expiredMedia: List<com.example.data.local.CreativeAssetEntity>,
    val retentionDays: Int,
    val estimatedBytes: Long
) {
    val totalItems: Int get() = expiredCreations.size + expiredMedia.size
    val isEmpty: Boolean get() = totalItems == 0
}

/**
 * Enforces retention cleanup for unstarred creations and media assets so on-device storage
 * stays lean while starred (favourited) creations remain permanently protected.
 */
object CreationRetentionManager {

    const val DEFAULT_RETENTION_DAYS = 14

    fun cutoffMillisForDays(retentionDays: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        if (retentionDays <= 0) return Long.MIN_VALUE
        return nowMillis - TimeUnit.DAYS.toMillis(retentionDays.toLong())
    }

    /** Scans expired unstarred creations and media without deleting them so users can star or export first. */
    suspend fun findExpiredPendingCleanup(
        db: AioDatabase,
        retentionDays: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): PendingRetentionCleanup? = withContext(Dispatchers.IO) {
        if (retentionDays <= 0) return@withContext null
        val cutoff = cutoffMillisForDays(retentionDays, nowMillis)
        val creations = db.devFileDao().listExpiredUnstarredCreations(cutoff)
        val media = db.creativeAssetDao().listExpiredUnstarred(cutoff)
        if (creations.isEmpty() && media.isEmpty()) return@withContext null
        val bytes = creations.sumOf { it.content.toByteArray(Charsets.UTF_8).size.toLong() } +
            media.sumOf { File(it.filePath).let { f -> if (f.isFile) f.length() else 0L } }
        PendingRetentionCleanup(
            expiredCreations = creations,
            expiredMedia = media,
            retentionDays = retentionDays,
            estimatedBytes = bytes
        )
    }

    /**
     * Deletes unstarred creations and media assets older than [retentionDays] days,
     * plus stale temporary cache HTML/thumbnail files. Never removes starred items.
     */
    suspend fun sweepExpired(
        context: Context,
        db: AioDatabase,
        retentionDays: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): CleanupSummary = withContext(Dispatchers.IO) {
        if (retentionDays <= 0) {
            return@withContext CleanupSummary(0, 0, 0, 0L)
        }
        val cutoff = cutoffMillisForDays(retentionDays, nowMillis)
        val expiredCreations = db.devFileDao().listExpiredUnstarredCreations(cutoff)
        val expiredMedia = db.creativeAssetDao().listExpiredUnstarred(cutoff)

        val removedCreations = if (expiredCreations.isNotEmpty()) {
            db.devFileDao().deleteExpiredUnstarredCreations(cutoff)
        } else 0
        val removedMedia = if (expiredMedia.isNotEmpty()) {
            db.creativeAssetDao().deleteExpiredUnstarred(cutoff)
        } else 0

        var freedBytes = 0L
        var removedCacheFiles = 0

        expiredCreations.forEach { file ->
            freedBytes += file.content.toByteArray(Charsets.UTF_8).size.toLong()
            runCatching { db.creationCheckpointDao().deleteByCreationId(file.id) }
            val hash = file.id.removePrefix("creation_")
            if (hash.length == 16 && hash != file.id) {
                val html = File(File(context.cacheDir, "game_windows"), "app_$hash.html")
                val thumb = File(File(context.cacheDir, "game_thumbs"), "thumb_$hash.png")
                listOf(html, thumb).forEach { f ->
                    if (f.isFile) {
                        val sz = f.length()
                        if (f.delete()) {
                            freedBytes += sz
                            removedCacheFiles++
                        }
                    }
                }
            }
        }

        expiredMedia.forEach { asset ->
            val f = File(asset.filePath)
            if (f.isFile) freedBytes += f.length()
            deleteManagedMediaFile(context, asset.filePath)
        }

        // Sweep unreferenced old temporary cache files in game_windows beyond cutoff
        val winDir = File(context.cacheDir, "game_windows")
        if (winDir.isDirectory) {
            val starredHashes = db.devFileDao().listAll()
                .filter { it.isStarred }
                .map { it.id.removePrefix("creation_") }
                .toSet()
            winDir.listFiles()?.forEach { f ->
                val hash = f.name.removePrefix("app_").removeSuffix(".html")
                if (f.isFile && f.lastModified() < cutoff && hash !in starredHashes) {
                    val sz = f.length()
                    if (f.delete()) {
                        freedBytes += sz
                        removedCacheFiles++
                    }
                }
            }
        }

        CleanupSummary(
            removedCreations = removedCreations,
            removedMediaAssets = removedMedia,
            removedCacheFiles = removedCacheFiles,
            freedBytes = freedBytes
        )
    }

    /**
     * Immediately wipes ALL unstarred creations and unstarred media assets (user-confirmed).
     * Starred (favourited) items are strictly preserved.
     */
    suspend fun sweepAllUnstarred(
        context: Context,
        db: AioDatabase
    ): CleanupSummary = withContext(Dispatchers.IO) {
        val unstarredCreations = db.devFileDao().listAllUnstarredCreations()
        val unstarredMedia = db.creativeAssetDao().listAllUnstarred()

        val removedCreations = if (unstarredCreations.isNotEmpty()) {
            db.devFileDao().deleteAllUnstarredCreations()
        } else 0
        val removedMedia = if (unstarredMedia.isNotEmpty()) {
            db.creativeAssetDao().deleteAllUnstarred()
        } else 0

        var freedBytes = 0L
        var removedCacheFiles = 0

        val starredHashes = db.devFileDao().listAll()
            .filter { it.isStarred }
            .map { it.id.removePrefix("creation_") }
            .toSet()

        unstarredCreations.forEach { file ->
            freedBytes += file.content.toByteArray(Charsets.UTF_8).size.toLong()
            runCatching { db.creationCheckpointDao().deleteByCreationId(file.id) }
            val hash = file.id.removePrefix("creation_")
            if (hash.isNotBlank() && hash !in starredHashes) {
                val html = File(File(context.cacheDir, "game_windows"), "app_$hash.html")
                val thumb = File(File(context.cacheDir, "game_thumbs"), "thumb_$hash.png")
                listOf(html, thumb).forEach { f ->
                    if (f.isFile) {
                        val sz = f.length()
                        if (f.delete()) {
                            freedBytes += sz
                            removedCacheFiles++
                        }
                    }
                }
            }
        }

        unstarredMedia.forEach { asset ->
            val f = File(asset.filePath)
            if (f.isFile) freedBytes += f.length()
            deleteManagedMediaFile(context, asset.filePath)
        }

        CleanupSummary(
            removedCreations = removedCreations,
            removedMediaAssets = removedMedia,
            removedCacheFiles = removedCacheFiles,
            freedBytes = freedBytes
        )
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        return String.format(java.util.Locale.US, "%.2f MB", kb / 1024.0)
    }
}
