package com.example.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

data class DuskQuotaStatus(
    val usedBytes: Long,
    val maxBytes: Long = AioSandboxVfs.DUSK_MAX_CONTAINER_BYTES,
    val projectCount: Int,
    val fileCount: Int,
    val snapshotCount: Int,
    val prunedSnapshots: Int = 0
) {
    val remainingBytes: Long
        get() = (maxBytes - usedBytes).coerceAtLeast(0L)

    val usedPercent: Float
        get() = ((usedBytes.toDouble() / maxBytes.coerceAtLeast(1L).toDouble()) * 100.0)
            .toFloat()
            .coerceIn(0f, 100f)

    fun formattedUsed(): String = formatBytes(usedBytes)
    fun formattedMax(): String = formatBytes(maxBytes)
    fun formattedRemaining(): String = formatBytes(remainingBytes)

    companion object {
        fun formatBytes(bytes: Long): String {
            val safe = bytes.coerceAtLeast(0L)
            return when {
                safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
                safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
                safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
                else -> "$safe B"
            }
        }
    }
}

data class DuskFileEntry(
    val relativePath: String,
    val sizeBytes: Long,
    val lineCount: Int,
    val sha256: String,
    val language: String,
    val updatedAtMillis: Long
)

data class VfsSnapshotRecord(
    val id: String,
    val relativePath: String,
    val backupFileName: String,
    val contentHash: String,
    val reason: String,
    val createdAtMillis: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("relativePath", relativePath)
        put("backupFileName", backupFileName)
        put("contentHash", contentHash)
        put("reason", reason)
        put("createdAtMillis", createdAtMillis)
    }

    companion object {
        fun fromJson(obj: JSONObject?): VfsSnapshotRecord? {
            if (obj == null) return null
            val id = obj.optString("id").trim()
            val rel = obj.optString("relativePath").trim()
            val backup = obj.optString("backupFileName").trim()
            if (id.isBlank() || rel.isBlank() || backup.isBlank()) return null
            return VfsSnapshotRecord(
                id = id,
                relativePath = rel,
                backupFileName = backup,
                contentHash = obj.optString("contentHash"),
                reason = obj.optString("reason", "snapshot"),
                createdAtMillis = obj.optLong("createdAtMillis", 0L)
            )
        }
    }
}

data class VfsManifest(
    val projectId: String,
    val slug: String,
    val title: String,
    val currentRevision: Int,
    val patchCount: Int,
    val activeHash: String,
    val entryPath: String,
    val category: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val storageBackend: String = "github",
    val remoteRef: String = "",
    val movedToProjectId: String = "",
    val movedNote: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("projectId", projectId)
        put("slug", slug)
        put("title", title)
        put("currentRevision", currentRevision)
        put("patchCount", patchCount)
        put("activeHash", activeHash)
        put("entryPath", entryPath)
        put("category", category)
        put("createdAtMillis", createdAtMillis)
        put("updatedAtMillis", updatedAtMillis)
        put("storageBackend", storageBackend)
        put("remoteRef", remoteRef)
        put("movedToProjectId", movedToProjectId)
        put("movedNote", movedNote)
    }

    companion object {
        fun fromJson(raw: String): VfsManifest? = runCatching {
            val obj = JSONObject(raw)
            VfsManifest(
                projectId = obj.optString("projectId"),
                slug = obj.optString("slug"),
                title = obj.optString("title", "AIO Project"),
                currentRevision = obj.optInt("currentRevision", 1).coerceAtLeast(1),
                patchCount = obj.optInt("patchCount", 0).coerceAtLeast(0),
                activeHash = obj.optString("activeHash"),
                entryPath = obj.optString("entryPath", "src/index.html"),
                category = obj.optString("category", "app"),
                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis()),
                storageBackend = obj.optString("storageBackend", "github").ifBlank { "github" },
                remoteRef = obj.optString("remoteRef", ""),
                movedToProjectId = obj.optString("movedToProjectId", ""),
                movedNote = obj.optString("movedNote", "")
            )
        }.getOrNull()
    }
}

data class VfsWriteOutcome(
    val success: Boolean,
    val relativePath: String,
    val newHash: String = "",
    val snapshotId: String = "",
    val revision: Int = 1,
    val errorCode: String? = null,
    val message: String = ""
)

/**
 * Dusk 4 GB Sparse Virtual OS (`/dusk/home/projects/<slug>/`) inside Play-compliant app-private storage:
 * - Sparse expandable container ledger capped at 4 GiB (4,294,967,296 bytes) with soft LRU snapshot pruning at 85%
 * - Seamless transparent migration from legacy `/work/<slug>/` directories
 * - Clean Architecture multi-file project trees (`android_app`, `game_engine`, `alarm_system`, `web_app`)
 * - Transactional temp-stage writes, pre-write `.history/` snapshots, symbol indexing, & storage backend lineage
 */
class AioSandboxVfs(
    private val context: Context
) {
    companion object {
        const val DUSK_MAX_CONTAINER_BYTES: Long = 4L * 1024L * 1024L * 1024L
        const val DUSK_SOFT_PRUNE_THRESHOLD: Long = (DUSK_MAX_CONTAINER_BYTES * 85L) / 100L
        const val DUSK_URI_PREFIX = "dusk://project/"

        fun buildDuskFileUri(projectId: String, relativePath: String): String {
            val cleanId = projectId.trim().ifBlank { "default" }
            val cleanPath = relativePath.trim().replace('\\', '/').trimStart('/')
            return "$DUSK_URI_PREFIX$cleanId/$cleanPath"
        }

        fun parseDuskFileUri(uri: String): Pair<String, String>? {
            val trimmed = uri.trim()
            if (!trimmed.startsWith(DUSK_URI_PREFIX)) return null
            val rest = trimmed.removePrefix(DUSK_URI_PREFIX)
            val slashIdx = rest.indexOf('/')
            if (slashIdx <= 0 || slashIdx >= rest.lastIndex) return null
            val projectId = rest.substring(0, slashIdx)
            val relPath = rest.substring(slashIdx + 1)
            return projectId to relPath
        }
    }

    val duskRoot: File
        get() = File(context.filesDir, "dusk").apply {
            mkdirs()
            File(this, ".dusk").mkdirs()
            File(this, "home/projects").mkdirs()
        }

    val workRoot: File
        get() {
            val projectsDir = File(duskRoot, "home/projects").apply { mkdirs() }
            migrateLegacyWorkRootIfPresent(projectsDir)
            return projectsDir
        }

    private val legacyWorkRoot: File
        get() = File(context.filesDir, "work")

    private fun quotaLedgerFile(): File = File(duskRoot, ".dusk/quota.json")
    private fun slugFileMapFile(): File = File(workRoot, ".project_slugs.json")

    @Synchronized
    private fun migrateLegacyWorkRootIfPresent(targetProjectsDir: File) {
        val legacy = legacyWorkRoot
        if (!legacy.exists() || !legacy.isDirectory) return
        val legacyChildren = legacy.listFiles().orEmpty()
        if (legacyChildren.isEmpty()) return

        val targetSlugsFile = File(targetProjectsDir, ".project_slugs.json")
        val legacySlugsFile = File(legacy, ".project_slugs.json")
        if (legacySlugsFile.exists()) {
            runCatching {
                val merged = if (targetSlugsFile.exists()) JSONObject(targetSlugsFile.readText()) else JSONObject()
                val legacyObj = JSONObject(legacySlugsFile.readText())
                val keys = legacyObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (!merged.has(k)) merged.put(k, legacyObj.optString(k))
                }
                targetSlugsFile.writeText(merged.toString(2))
            }
            legacySlugsFile.delete()
        }

        legacyChildren.filter { it.isDirectory && !it.name.startsWith(".") }.forEach { oldProjDir ->
            val dest = File(targetProjectsDir, oldProjDir.name)
            if (!dest.exists()) {
                if (!oldProjDir.renameTo(dest)) {
                    runCatching {
                        oldProjDir.copyRecursively(dest, overwrite = false)
                        oldProjDir.deleteRecursively()
                    }
                }
            } else {
                oldProjDir.deleteRecursively()
            }
        }
    }

    @Synchronized
    fun resolveProjectSlug(projectId: String, titleHint: String = ""): String {
        val cleanId = projectId.trim().ifBlank { "default" }
        val mapObj = runCatching {
            val f = slugFileMapFile()
            if (f.exists()) JSONObject(f.readText()) else JSONObject()
        }.getOrElse { JSONObject() }

        val existing = mapObj.optString(cleanId).trim()
        if (existing.isNotBlank()) return existing

        val baseSlug = titleHint.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(32)
            .ifBlank {
                cleanId.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(28).ifBlank { "project" }
            }
        var candidate = baseSlug
        val usedSlugs = buildSet {
            val keys = mapObj.keys()
            while (keys.hasNext()) {
                add(mapObj.optString(keys.next()))
            }
        }
        if (candidate in usedSlugs || File(workRoot, candidate).exists()) {
            val suffix = ProjectFileCacheRepository.sha256Hex(cleanId).take(5)
            candidate = "${baseSlug.take(26)}-$suffix"
        }
        mapObj.put(cleanId, candidate)
        runCatching { slugFileMapFile().writeText(mapObj.toString(2)) }
        return candidate
    }

    fun projectDir(projectId: String, titleHint: String = ""): File {
        val slug = resolveProjectSlug(projectId, titleHint)
        return File(workRoot, slug).apply { mkdirs() }
    }

    fun resolveSafePath(projectDir: File, relativePath: String): File? {
        val clean = relativePath.trim()
            .replace('\\', '/')
            .removePrefix("/")
            .removePrefix("./")
        if (clean.isBlank() || clean.contains("..")) return null
        val target = File(projectDir, clean)
        val rootCanon = projectDir.canonicalPath
        val targetCanon = target.canonicalPath
        if (targetCanon != rootCanon && !targetCanon.startsWith(rootCanon + File.separator)) {
            return null
        }
        return target
    }

    fun normalizeToVfsRelativePath(rawPath: String, languageHint: String = ""): String {
        val clean = rawPath.trim().replace('\\', '/').removePrefix("/").removePrefix("./")
        return when {
            clean in setOf(
                "aio.json", "dusk.json", "spec.md", "ROADMAP.md", "PLAN.md", "WALKTHROUGH.md",
                "index.json", "settings.gradle.kts", "build.gradle.kts", "gradle.properties", "README.md"
            ) -> clean
            clean.startsWith("src/") || clean.startsWith("assets/") || clean.startsWith(".history/") ||
                clean.startsWith("app/") || clean.startsWith("docs/") || clean.startsWith("domain/") ||
                clean.startsWith("data/") || clean.startsWith("ui/") || clean.startsWith("tests/") ||
                clean.startsWith("preview/") || clean.startsWith(".github/") || clean.startsWith("gradle/") -> clean
            clean.startsWith("creations/") -> "src/" + clean.substringAfterLast('/')
            clean.startsWith("artifacts/") -> "assets/" + clean.substringAfterLast('/')
            clean.isBlank() -> if (languageHint.equals("aio", true)) "src/app.aio" else "src/index.html"
            clean.contains('/') -> clean
            else -> "src/$clean"
        }
    }

    suspend fun computeQuotaStatus(pruneIfNeeded: Boolean = false): DuskQuotaStatus = withContext(Dispatchers.IO) {
        val root = workRoot
        var used = 0L
        var projects = 0
        var files = 0
        var snapshots = 0
        val snapshotBackups = mutableListOf<File>()

        root.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }.forEach { projDir ->
            projects++
            projDir.walkTopDown().filter { it.isFile }.forEach { f ->
                val len = f.length()
                used += len
                if (f.path.contains("${File.separator}.history${File.separator}") && f.name.endsWith(".bak")) {
                    snapshots++
                    snapshotBackups += f
                } else if (!f.name.startsWith(".")) {
                    files++
                }
            }
        }

        var pruned = 0
        if (pruneIfNeeded && used > DUSK_SOFT_PRUNE_THRESHOLD && snapshotBackups.size > 6) {
            val sortedOldest = snapshotBackups.sortedBy { it.lastModified() }
            val keepTail = 6
            for (i in 0 until (sortedOldest.size - keepTail)) {
                if (used <= (DUSK_SOFT_PRUNE_THRESHOLD * 80L) / 100L) break
                val victim = sortedOldest[i]
                val sz = victim.length()
                if (victim.delete()) {
                    used = (used - sz).coerceAtLeast(0L)
                    snapshots = (snapshots - 1).coerceAtLeast(0)
                    pruned++
                }
            }
        }

        val status = DuskQuotaStatus(
            usedBytes = used,
            maxBytes = DUSK_MAX_CONTAINER_BYTES,
            projectCount = projects,
            fileCount = files,
            snapshotCount = snapshots,
            prunedSnapshots = pruned
        )

        runCatching {
            val obj = JSONObject().apply {
                put("containerName", "DUSK_SYS")
                put("maxBytes", DUSK_MAX_CONTAINER_BYTES)
                put("usedBytes", status.usedBytes)
                put("remainingBytes", status.remainingBytes)
                put("projectCount", status.projectCount)
                put("fileCount", status.fileCount)
                put("snapshotCount", status.snapshotCount)
                put("updatedAtMillis", System.currentTimeMillis())
            }
            quotaLedgerFile().writeText(obj.toString(2))
        }
        status
    }

    suspend fun ensureProjectWorkspace(
        projectId: String,
        title: String = "AIO Project",
        category: String = "app",
        entryPath: String = "src/index.html",
        specSummary: String = "",
        storageBackend: String = ""
    ): VfsManifest = withContext(Dispatchers.IO) {
        val root = projectDir(projectId, title)
        val slug = root.name
        File(root, "src").mkdirs()
        File(root, "assets").mkdirs()
        File(root, "docs").mkdirs()
        File(root, ".history").mkdirs()

        val manifestFile = File(root, "aio.json")
        val now = System.currentTimeMillis()
        val current = if (manifestFile.exists()) VfsManifest.fromJson(manifestFile.readText()) else null
        val manifest = if (current != null) {
            current.copy(
                title = title.ifBlank { current.title },
                category = category.ifBlank { current.category },
                entryPath = entryPath.ifBlank { current.entryPath },
                storageBackend = storageBackend.ifBlank { current.storageBackend },
                updatedAtMillis = now
            )
        } else {
            VfsManifest(
                projectId = projectId,
                slug = slug,
                title = title.ifBlank { "AIO Project" },
                currentRevision = 1,
                patchCount = 0,
                activeHash = "",
                entryPath = entryPath.ifBlank { "src/index.html" },
                category = category.ifBlank { "app" },
                createdAtMillis = now,
                updatedAtMillis = now,
                storageBackend = storageBackend.ifBlank { "github" }
            )
        }
        manifestFile.writeText(manifest.toJson().toString(2))

        val specFile = File(root, "spec.md")
        if (!specFile.exists() || specFile.readText().isBlank()) {
            val initialSpec = buildString {
                append("# ").append(manifest.title).append("\n\n")
                append("- **Dusk Container**: `/dusk/home/projects/").append(slug).append("/`\n")
                append("- **Project ID**: `").append(projectId).append("`\n")
                append("- **Storage**: `").append(manifest.storageBackend).append("`\n")
                append("- **Entry**: `").append(manifest.entryPath).append("`\n")
                if (specSummary.isNotBlank()) {
                    append("\n## Specification\n").append(specSummary.trim()).append('\n')
                }
            }
            specFile.writeText(initialSpec)
        }
        val roadmapFile = File(root, "ROADMAP.md")
        if (!roadmapFile.exists()) {
            roadmapFile.writeText("# Roadmap\n\n- [ ] Plan architecture & modular file layout\n- [ ] Build modular source files\n- [ ] Verify static syntax & preview render\n")
        }
        val planFile = File(root, "PLAN.md")
        if (!planFile.exists()) {
            planFile.writeText("# Implementation Plan\n\nTarget entry: `${manifest.entryPath}`\n")
        }
        val walkthroughFile = File(root, "WALKTHROUGH.md")
        if (!walkthroughFile.exists()) {
            walkthroughFile.writeText("# Verification Walkthrough\n\nPending verification.\n")
        }
        manifest
    }

    suspend fun readManifest(projectId: String): VfsManifest? = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val f = File(root, "aio.json")
        if (!f.exists()) null else VfsManifest.fromJson(f.readText())
    }

    suspend fun listAllProjectManifests(): List<VfsManifest> = withContext(Dispatchers.IO) {
        workRoot.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .mapNotNull { dir ->
                val f = File(dir, "aio.json")
                if (f.exists()) VfsManifest.fromJson(f.readText()) else null
            }
            .sortedByDescending { it.updatedAtMillis }
    }

    suspend fun setStorageTarget(
        projectId: String,
        backend: String,
        remoteRef: String = "",
        movedToProjectId: String = "",
        movedNote: String = ""
    ): VfsManifest = withContext(Dispatchers.IO) {
        val current = ensureProjectWorkspace(projectId)
        val updated = current.copy(
            storageBackend = backend.ifBlank { current.storageBackend },
            remoteRef = remoteRef.ifBlank { current.remoteRef },
            movedToProjectId = movedToProjectId.ifBlank { current.movedToProjectId },
            movedNote = movedNote.ifBlank { current.movedNote },
            updatedAtMillis = System.currentTimeMillis()
        )
        File(projectDir(projectId), "aio.json").writeText(updated.toJson().toString(2))
        updated
    }

    suspend fun markProjectMoved(
        oldProjectId: String,
        targetProjectId: String,
        note: String
    ) = withContext(Dispatchers.IO) {
        val root = projectDir(oldProjectId)
        val manifestFile = File(root, "aio.json")
        if (manifestFile.exists()) {
            val cur = VfsManifest.fromJson(manifestFile.readText()) ?: return@withContext
            val next = cur.copy(
                movedToProjectId = targetProjectId,
                movedNote = note,
                updatedAtMillis = System.currentTimeMillis()
            )
            manifestFile.writeText(next.toJson().toString(2))
        }
    }

    suspend fun listProjectFiles(projectId: String): List<DuskFileEntry> = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        root.walkTopDown()
            .filter { it.isFile && !it.path.contains("${File.separator}.history${File.separator}") && !it.name.startsWith(".") }
            .map { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                val text = runCatching { file.readText() }.getOrDefault("")
                DuskFileEntry(
                    relativePath = rel,
                    sizeBytes = file.length(),
                    lineCount = if (text.isEmpty()) 0 else text.lines().size,
                    sha256 = ProjectFileCacheRepository.sha256Hex(text),
                    language = RepoMapBuilder.inferLanguage(rel, text),
                    updatedAtMillis = file.lastModified()
                )
            }
            .sortedBy { it.relativePath }
            .toList()
    }

    suspend fun readFileContent(projectId: String, relativePath: String): String? = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val safe = resolveSafePath(root, relativePath) ?: return@withContext null
        if (safe.exists() && safe.isFile) safe.readText() else null
    }

    suspend fun collectSyncableFiles(projectId: String): Map<String, ByteArray> = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val result = linkedMapOf<String, ByteArray>()
        root.walkTopDown()
            .filter { it.isFile && !it.path.contains("${File.separator}.history${File.separator}") && !it.name.startsWith(".dusk") }
            .forEach { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                if (rel.isNotBlank() && file.length() <= 2L * 1024L * 1024L) {
                    result[rel] = file.readBytes()
                }
            }
        result
    }

    suspend fun writeDocFile(projectId: String, fileName: String, content: String) = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        ensureProjectWorkspace(projectId)
        val safeTarget = resolveSafePath(root, fileName) ?: return@withContext
        safeTarget.parentFile?.mkdirs()
        safeTarget.writeText(ProjectFileCacheRepository.normalizeNewlines(content))
    }

    suspend fun snapshotBeforeWrite(
        projectId: String,
        relativePath: String,
        content: String,
        reason: String
    ): VfsSnapshotRecord = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val historyDir = File(root, ".history").apply { mkdirs() }
        val now = System.currentTimeMillis()
        val snapId = "snap_${now}_${UUID.randomUUID().toString().take(6)}"
        val safeName = relativePath.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val backupName = "${snapId}_${safeName}.bak"
        val normalized = ProjectFileCacheRepository.normalizeNewlines(content)
        File(historyDir, backupName).writeText(normalized)

        val hash = ProjectFileCacheRepository.sha256Hex(normalized)
        val rec = VfsSnapshotRecord(
            id = snapId,
            relativePath = normalizeToVfsRelativePath(relativePath),
            backupFileName = backupName,
            contentHash = hash,
            reason = reason.take(180),
            createdAtMillis = now
        )
        val indexFile = File(historyDir, "history.json")
        val arr = runCatching {
            if (indexFile.exists()) JSONArray(indexFile.readText()) else JSONArray()
        }.getOrElse { JSONArray() }
        val updated = JSONArray()
        updated.put(rec.toJson())
        for (i in 0 until minOf(arr.length(), 49)) {
            updated.put(arr.get(i))
        }
        indexFile.writeText(updated.toString(2))
        rec
    }

    suspend fun listHistory(projectId: String, limit: Int = 20): List<VfsSnapshotRecord> = withContext(Dispatchers.IO) {
        val historyFile = File(projectDir(projectId), ".history/history.json")
        if (!historyFile.exists()) return@withContext emptyList()
        val arr = runCatching { JSONArray(historyFile.readText()) }.getOrElse { return@withContext emptyList() }
        buildList {
            for (i in 0 until minOf(arr.length(), limit)) {
                VfsSnapshotRecord.fromJson(arr.optJSONObject(i))?.let { add(it) }
            }
        }
    }

    suspend fun readSnapshotContent(projectId: String, snapshotId: String): Pair<VfsSnapshotRecord, String>? = withContext(Dispatchers.IO) {
        val history = listHistory(projectId, 50)
        val rec = if (snapshotId.isBlank() || snapshotId == "latest") {
            history.firstOrNull()
        } else {
            history.firstOrNull { it.id == snapshotId || it.id.endsWith(snapshotId) }
        } ?: return@withContext null
        val backupFile = File(projectDir(projectId), ".history/${rec.backupFileName}")
        if (!backupFile.exists()) return@withContext null
        rec to backupFile.readText()
    }

    suspend fun syncSourceFileToVfs(
        projectId: String,
        rawPath: String,
        content: String,
        titleHint: String = "",
        advancePatchCounter: Boolean = false,
        advanceRevision: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val norm = ProjectFileCacheRepository.normalizeNewlines(content)
        val quota = computeQuotaStatus(pruneIfNeeded = true)
        val incomingBytes = norm.toByteArray(Charsets.UTF_8).size.toLong()
        if (quota.usedBytes + incomingBytes > DUSK_MAX_CONTAINER_BYTES) {
            throw IllegalStateException("Dusk 4.00 GB sparse container quota reached (${quota.formattedUsed()} / 4.00 GB). Delete unused projects or snapshots.")
        }

        val inferredTitle = titleHint.ifBlank {
            Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE).find(norm)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }
        val relPath = normalizeToVfsRelativePath(rawPath, RepoMapBuilder.inferLanguage(rawPath, norm))
        val existingManifest = readManifest(projectId)
        val preferredEntry = when {
            existingManifest?.entryPath?.endsWith(".html", true) == true && !relPath.endsWith(".html", true) ->
                existingManifest.entryPath
            relPath.endsWith(".html", true) || relPath.endsWith(".aio", true) || existingManifest == null ->
                relPath
            else -> existingManifest.entryPath
        }
        val manifest = ensureProjectWorkspace(
            projectId = projectId,
            title = inferredTitle.ifBlank { existingManifest?.title ?: "AIO Project" },
            entryPath = preferredEntry
        )
        val root = projectDir(projectId, inferredTitle)
        val target = resolveSafePath(root, relPath) ?: File(root, "src/index.html")
        target.parentFile?.mkdirs()

        val tempFile = File(target.parentFile, ".${target.name}.${UUID.randomUUID().toString().take(6)}.tmp")
        try {
            tempFile.writeText(norm)
            if (!tempFile.renameTo(target)) {
                target.writeText(norm)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }

        val hash = ProjectFileCacheRepository.sha256Hex(norm)
        val updatedManifest = manifest.copy(
            currentRevision = if (advanceRevision) manifest.currentRevision + 1 else manifest.currentRevision,
            patchCount = if (advancePatchCounter) manifest.patchCount + 1 else manifest.patchCount,
            activeHash = hash,
            entryPath = preferredEntry,
            updatedAtMillis = System.currentTimeMillis()
        )
        File(root, "aio.json").writeText(updatedManifest.toJson().toString(2))

        runCatching {
            val summary = RepoMapBuilder.extractStructure(relPath, norm)
            File(root, "index.json").writeText(RepoMapBuilder.toStructureJson(summary))
        }
        computeQuotaStatus(pruneIfNeeded = false)
        relPath
    }

    suspend fun writeTransactional(
        projectId: String,
        rawPath: String,
        newContent: String,
        rewriteReason: String? = null,
        validator: ((String, String) -> List<String>)? = null
    ): VfsWriteOutcome = withContext(Dispatchers.IO) {
        val quota = computeQuotaStatus(pruneIfNeeded = true)
        val normalizedNew = ProjectFileCacheRepository.normalizeNewlines(newContent)
        val incomingBytes = normalizedNew.toByteArray(Charsets.UTF_8).size.toLong()
        if (quota.usedBytes + incomingBytes > DUSK_MAX_CONTAINER_BYTES) {
            return@withContext VfsWriteOutcome(
                success = false,
                relativePath = rawPath,
                errorCode = "quota_exceeded",
                message = "Dusk 4.00 GB sparse limit exceeded (${quota.formattedUsed()} used). Clear older drafts first."
            )
        }

        val root = projectDir(projectId)
        ensureProjectWorkspace(projectId)
        val relPath = normalizeToVfsRelativePath(rawPath, RepoMapBuilder.inferLanguage(rawPath, normalizedNew))
        val target = resolveSafePath(root, relPath)
            ?: return@withContext VfsWriteOutcome(
                success = false,
                relativePath = relPath,
                errorCode = "invalid_path",
                message = "Refused path outside project sandbox: $rawPath"
            )
        val existingContent = if (target.exists()) ProjectFileCacheRepository.normalizeNewlines(target.readText()) else ""

        if (existingContent.length > 400 && normalizedNew != existingContent) {
            val diffRatio = kotlin.math.abs(normalizedNew.length - existingContent.length).toDouble() / existingContent.length.toDouble()
            val commonLines = existingContent.lines().toSet().intersect(normalizedNew.lines().toSet()).size
            val totalLines = existingContent.lines().size.coerceAtLeast(1)
            val replacedFraction = 1.0 - (commonLines.toDouble() / totalLines.toDouble())
            if ((replacedFraction > 0.45 || diffRatio > 0.45) && rewriteReason.isNullOrBlank()) {
                return@withContext VfsWriteOutcome(
                    success = false,
                    relativePath = relPath,
                    errorCode = "rewrite_guard",
                    message = "Full overwrite guard: replacing >45% of $relPath requires an explicit rewrite_reason (`--rewrite \"<reason>\"`). Use apply_patch / patch_symbol for surgical edits."
                )
            }
        }

        val errors = validator?.invoke(relPath, normalizedNew).orEmpty()
        if (errors.isNotEmpty()) {
            return@withContext VfsWriteOutcome(
                success = false,
                relativePath = relPath,
                errorCode = "syntax_error",
                message = "Write rolled back — syntax check failed: ${errors.first()}"
            )
        }

        val snapId = if (existingContent.isNotBlank()) {
            snapshotBeforeWrite(
                projectId = projectId,
                relativePath = relPath,
                content = existingContent,
                reason = rewriteReason?.takeIf { it.isNotBlank() } ?: "write_file:$relPath"
            ).id
        } else ""

        syncSourceFileToVfs(
            projectId = projectId,
            rawPath = relPath,
            content = normalizedNew,
            advancePatchCounter = true,
            advanceRevision = true
        )
        val manifest = readManifest(projectId)
        VfsWriteOutcome(
            success = true,
            relativePath = relPath,
            newHash = ProjectFileCacheRepository.sha256Hex(normalizedNew),
            snapshotId = snapId,
            revision = manifest?.currentRevision ?: 1,
            message = "Committed $relPath (${normalizedNew.lines().size} lines, snapshot=${snapId.ifBlank { "initial" }})."
        )
    }

    /**
     * Scaffolds a Clean Architecture multi-file project inside `/dusk/home/projects/<slug>/`
     * so models edit small modular files instead of giant fragile monoliths.
     */
    suspend fun scaffoldCleanProject(
        projectId: String,
        title: String,
        templateType: String,
        storageBackend: String = "github"
    ): List<String> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "AIO Project" }
        val normalizedType = templateType.trim().lowercase()
        val slug = resolveProjectSlug(projectId, cleanTitle)
        val packageSegment = slug.replace(Regex("[^a-z0-9]"), "").take(16).ifBlank { "aioapp" }

        val files: Map<String, String>
        val entryPath: String
        val category: String

        when (normalizedType) {
            "android", "android_app", "kotlin", "compose" -> {
                category = "android_app"
                entryPath = "preview/index.html"
                files = buildAndroidCleanArchTemplate(cleanTitle, packageSegment)
            }
            "game", "game_engine", "engine", "3d" -> {
                category = "game_engine"
                entryPath = "src/index.html"
                files = buildGameEngineTemplate(cleanTitle)
            }
            "alarm", "alarm_system" -> {
                category = "alarm_system"
                entryPath = "src/index.html"
                files = buildAlarmSystemTemplate(cleanTitle)
            }
            else -> {
                category = "web_app"
                entryPath = "src/index.html"
                files = buildModularWebAppTemplate(cleanTitle)
            }
        }

        ensureProjectWorkspace(
            projectId = projectId,
            title = cleanTitle,
            category = category,
            entryPath = entryPath,
            storageBackend = storageBackend
        )

        val createdPaths = mutableListOf<String>()
        files.forEach { (rel, content) ->
            syncSourceFileToVfs(
                projectId = projectId,
                rawPath = rel,
                content = content,
                titleHint = cleanTitle
            )
            createdPaths += rel
        }
        createdPaths
    }

    suspend fun deleteProjectDirectory(projectId: String) = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        if (root.exists()) {
            root.deleteRecursively()
        }
        // Also prune any legacy work directory if present
        val legacyDir = File(legacyWorkRoot, root.name)
        if (legacyDir.exists()) {
            legacyDir.deleteRecursively()
        }
        val mapFile = slugFileMapFile()
        if (mapFile.exists()) {
            runCatching {
                val obj = JSONObject(mapFile.readText())
                obj.remove(projectId)
                mapFile.writeText(obj.toString(2))
            }
        }
        computeQuotaStatus(pruneIfNeeded = false)
    }

    private fun buildAndroidCleanArchTemplate(title: String, pkg: String): Map<String, String> = linkedMapOf(
        "settings.gradle.kts" to """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "${title.replace("\"", "")}"
            include(":app")
        """.trimIndent(),
        "gradle.properties" to """
            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
            android.useAndroidX=true
            kotlin.code.style=official
            android.nonTransitiveRClass=true
        """.trimIndent(),
        "build.gradle.kts" to """
            plugins {
                id("com.android.application") version "8.7.2" apply false
                id("org.jetbrains.kotlin.android") version "2.0.21" apply false
                id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
            }
        """.trimIndent(),
        "app/build.gradle.kts" to """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
                id("org.jetbrains.kotlin.plugin.compose")
            }
            android {
                namespace = "com.dusk.$pkg"
                compileSdk = 35
                defaultConfig {
                    applicationId = "com.dusk.$pkg"
                    minSdk = 26
                    targetSdk = 35
                    versionCode = 1
                    versionName = "1.0.0"
                }
                buildFeatures { compose = true }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                kotlinOptions { jvmTarget = "17" }
            }
            dependencies {
                implementation(platform("androidx.compose:compose-bom:2025.01.00"))
                implementation("androidx.activity:activity-compose:1.10.0")
                implementation("androidx.compose.material3:material3")
                implementation("androidx.compose.ui:ui")
                implementation("androidx.compose.ui:ui-tooling-preview")
                implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
                implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
            }
        """.trimIndent(),
        "app/src/main/AndroidManifest.xml" to """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application
                    android:allowBackup="true"
                    android:label="$title"
                    android:supportsRtl="true"
                    android:theme="@android:style/Theme.Material.Light.NoActionBar">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/domain/AppModels.kt" to """
            package com.dusk.$pkg.domain

            data class WorkspaceItem(
                val id: String,
                val title: String,
                val detail: String,
                val active: Boolean = true
            )
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/viewmodel/AppViewModel.kt" to """
            package com.dusk.$pkg.viewmodel

            import androidx.lifecycle.ViewModel
            import com.dusk.$pkg.domain.WorkspaceItem
            import kotlinx.coroutines.flow.MutableStateFlow
            import kotlinx.coroutines.flow.StateFlow
            import kotlinx.coroutines.flow.asStateFlow
            import kotlinx.coroutines.flow.update
            import java.util.UUID

            data class AppUiState(
                val headline: String = "$title",
                val items: List<WorkspaceItem> = emptyList()
            )

            class AppViewModel : ViewModel() {
                private val _uiState = MutableStateFlow(AppUiState())
                val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

                fun addItem(title: String, detail: String) {
                    if (title.isBlank()) return
                    _uiState.update { state ->
                        state.copy(items = listOf(WorkspaceItem(UUID.randomUUID().toString(), title.trim(), detail.trim())) + state.items)
                    }
                }
            }
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/ui/theme/Theme.kt" to """
            package com.dusk.$pkg.ui.theme

            import androidx.compose.foundation.isSystemInDarkTheme
            import androidx.compose.material3.MaterialTheme
            import androidx.compose.material3.darkColorScheme
            import androidx.compose.material3.lightColorScheme
            import androidx.compose.runtime.Composable
            import androidx.compose.ui.graphics.Color

            private val LightColors = lightColorScheme(
                primary = Color(0xFF1A73E8),
                background = Color(0xFFFAFAFA),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF1F1F1F)
            )
            private val DarkColors = darkColorScheme(
                primary = Color(0xFF8AB4F8),
                background = Color(0xFF111315),
                surface = Color(0xFF191C20),
                onSurface = Color(0xFFE3E3E3)
            )

            @Composable
            fun DuskAppTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
                MaterialTheme(
                    colorScheme = if (darkTheme) DarkColors else LightColors,
                    content = content
                )
            }
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/ui/screens/HomeScreen.kt" to """
            package com.dusk.$pkg.ui.screens

            import androidx.compose.foundation.layout.*
            import androidx.compose.foundation.lazy.LazyColumn
            import androidx.compose.foundation.lazy.items
            import androidx.compose.material3.*
            import androidx.compose.runtime.*
            import androidx.compose.ui.Modifier
            import androidx.compose.ui.unit.dp
            import com.dusk.$pkg.viewmodel.AppUiState

            @OptIn(ExperimentalMaterial3Api::class)
            @Composable
            fun HomeScreen(
                state: AppUiState,
                onAddItem: (String, String) -> Unit
            ) {
                var input by remember { mutableStateOf("") }
                Scaffold(
                    topBar = { TopAppBar(title = { Text(state.headline) }) }
                ) { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("Add item") },
                                singleLine = true
                            )
                            Button(
                                onClick = {
                                    onAddItem(input, "Created in Android app")
                                    input = ""
                                }
                            ) { Text("Add") }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.items, key = { it.id }) { item ->
                                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp)) {
                                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                                        Text(item.detail, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/MainActivity.kt" to """
            package com.dusk.$pkg

            import android.os.Bundle
            import androidx.activity.ComponentActivity
            import androidx.activity.compose.setContent
            import androidx.activity.enableEdgeToEdge
            import androidx.compose.runtime.getValue
            import androidx.lifecycle.compose.collectAsStateWithLifecycle
            import androidx.lifecycle.viewmodel.compose.viewModel
            import com.dusk.$pkg.ui.screens.HomeScreen
            import com.dusk.$pkg.ui.theme.DuskAppTheme
            import com.dusk.$pkg.viewmodel.AppViewModel

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    enableEdgeToEdge()
                    setContent {
                        val vm: AppViewModel = viewModel()
                        val state by vm.uiState.collectAsStateWithLifecycle()
                        DuskAppTheme {
                            HomeScreen(state = state, onAddItem = vm::addItem)
                        }
                    }
                }
            }
        """.trimIndent(),
        ".github/workflows/aio-android-build.yml" to WorkspaceTemplates.ANDROID_BUILD_WORKFLOW_YML,
        "preview/index.html" to """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
              <title>$title — Android Sandbox Preview</title>
              <style>
                :root { color-scheme: dark; font-family: system-ui, -apple-system, sans-serif; }
                body { margin: 0; background: #111315; color: #e3e3e3; padding: 20px; }
                .card { background: #191c20; border: 1px solid #2b3036; border-radius: 16px; padding: 16px; max-width: 520px; margin: 0 auto; }
                .tag { display: inline-block; padding: 4px 10px; border-radius: 999px; font-size: 12px; background: #1e2a3a; color: #8ab4f8; margin-bottom: 10px; }
              </style>
            </head>
            <body>
              <div class="card">
                <div class="tag">Android Jetpack Compose · Clean Architecture</div>
                <h2 style="margin:0 0 8px 0;">$title</h2>
                <p style="margin:0;opacity:.8;font-size:14px;">Interactive preview module ready. Edit <code>preview/index.html</code> alongside Kotlin files in <code>app/src/main/java/</code> and trigger GitHub Actions to compile the signed APK.</p>
              </div>
            </body>
            </html>
        """.trimIndent()
    )

    private fun buildGameEngineTemplate(title: String): Map<String, String> = linkedMapOf(
        "src/styles/main.css" to """
            * { box-sizing: border-box; user-select: none; -webkit-tap-highlight-color: transparent; }
            html, body { margin: 0; width: 100%; height: 100%; overflow: hidden; background: #0d1117; color: #e6edf3; font-family: system-ui, sans-serif; }
            #game-canvas { display: block; width: 100%; height: 100%; touch-action: none; }
            #hud { position: fixed; top: max(12px, env(safe-area-inset-top)); left: 12px; right: 12px; display: flex; justify-content: space-between; pointer-events: none; font-size: 14px; font-weight: 600; }
            .pill { background: rgba(17,20,26,.78); border: 1px solid rgba(255,255,255,.12); padding: 6px 12px; border-radius: 999px; pointer-events: auto; }
        """.trimIndent(),
        "src/engine/physics.js" to """
            export class PhysicsWorld {
              constructor() { this.gravity = 920; this.bodies = []; }
              step(dt) {
                const clamped = Math.min(dt, 0.05);
                for (const b of this.bodies) {
                  b.vy += (b.gravityScale ?? 1) * this.gravity * clamped;
                  b.x += b.vx * clamped;
                  b.y += b.vy * clamped;
                }
              }
            }
        """.trimIndent(),
        "src/engine/renderer.js" to """
            export class CanvasRenderer {
              constructor(canvas) { this.canvas = canvas; this.ctx = canvas.getContext('2d'); this.resize(); }
              resize() {
                const dpr = Math.min(window.devicePixelRatio || 1, 2);
                this.canvas.width = Math.floor(window.innerWidth * dpr);
                this.canvas.height = Math.floor(window.innerHeight * dpr);
                this.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
              }
              clear() {
                this.ctx.fillStyle = '#0d1117';
                this.ctx.fillRect(0, 0, window.innerWidth, window.innerHeight);
              }
            }
        """.trimIndent(),
        "src/engine/input.js" to """
            export class InputController {
              constructor(target) {
                this.pointer = { down: false, x: 0, y: 0 };
                this.keys = new Set();
                target.addEventListener('pointerdown', (e) => { this.pointer.down = true; this.pointer.x = e.clientX; this.pointer.y = e.clientY; });
                target.addEventListener('pointermove', (e) => { this.pointer.x = e.clientX; this.pointer.y = e.clientY; });
                window.addEventListener('pointerup', () => { this.pointer.down = false; });
                window.addEventListener('keydown', (e) => this.keys.add(e.code));
                window.addEventListener('keyup', (e) => this.keys.delete(e.code));
              }
            }
        """.trimIndent(),
        "src/engine/audio.js" to """
            export class SynthAudio {
              constructor() { this.ctx = null; }
              ping(freq = 440, dur = 0.09) {
                const Ctx = window.AudioContext || window.webkitAudioContext;
                if (!Ctx) return;
                if (!this.ctx) this.ctx = new Ctx();
                const osc = this.ctx.createOscillator();
                const gain = this.ctx.createGain();
                osc.frequency.value = freq;
                gain.gain.setValueAtTime(0.08, this.ctx.currentTime);
                gain.gain.exponentialRampToValueAtTime(0.001, this.ctx.currentTime + dur);
                osc.connect(gain); gain.connect(this.ctx.destination);
                osc.start(); osc.stop(this.ctx.currentTime + dur);
              }
            }
        """.trimIndent(),
        "src/game/world.js" to """
            import { CanvasRenderer } from '../engine/renderer.js';
            import { PhysicsWorld } from '../engine/physics.js';
            import { InputController } from '../engine/input.js';
            import { SynthAudio } from '../engine/audio.js';

            const canvas = document.getElementById('game-canvas');
            const renderer = new CanvasRenderer(canvas);
            const physics = new PhysicsWorld();
            const input = new InputController(canvas);
            const audio = new SynthAudio();
            const hudScore = document.getElementById('hud-score');
            let score = 0;

            const player = { x: window.innerWidth * 0.5, y: window.innerHeight * 0.4, vx: 0, vy: 0, gravityScale: 0.45 };
            physics.bodies.push(player);
            window.addEventListener('resize', () => renderer.resize());
            canvas.addEventListener('pointerdown', () => { player.vy = -320; score += 1; hudScore.textContent = 'Score: ' + score; audio.ping(520); });

            let last = performance.now();
            function frame(now) {
              const dt = (now - last) / 1000;
              last = now;
              physics.step(dt);
              if (player.y > window.innerHeight - 28) { player.y = window.innerHeight - 28; player.vy = -Math.abs(player.vy) * 0.65; }
              if (input.pointer.down) { player.x += (input.pointer.x - player.x) * 0.14; }
              renderer.clear();
              const ctx = renderer.ctx;
              ctx.fillStyle = '#8ab4f8';
              ctx.beginPath();
              ctx.arc(player.x, player.y, 18, 0, Math.PI * 2);
              ctx.fill();
              requestAnimationFrame(frame);
            }
            requestAnimationFrame(frame);
        """.trimIndent(),
        "src/index.html" to """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover" />
              <title>$title</title>
              <link rel="stylesheet" href="./styles/main.css" />
            </head>
            <body>
              <div id="hud">
                <div class="pill">$title</div>
                <div class="pill" id="hud-score">Score: 0</div>
              </div>
              <canvas id="game-canvas"></canvas>
              <script type="module" src="./game/world.js"></script>
            </body>
            </html>
        """.trimIndent()
    )

    private fun buildAlarmSystemTemplate(title: String): Map<String, String> = linkedMapOf(
        "src/domain/alarmStore.js" to """
            export class AlarmStore {
              constructor(key = 'dusk_alarms_v1') { this.key = key; }
              list() { try { return JSON.parse(localStorage.getItem(this.key) || '[]'); } catch { return []; } }
              save(alarms) { localStorage.setItem(this.key, JSON.stringify(alarms)); }
            }
        """.trimIndent(),
        "src/ui/alarmView.js" to """
            export function renderAlarms(container, alarms, onToggle, onDelete) {
              container.innerHTML = alarms.length ? '' : '<p style="opacity:.65">No alarms scheduled yet.</p>';
              for (const a of alarms) {
                const row = document.createElement('div');
                row.className = 'alarm-row';
                row.innerHTML = '<div><strong>' + a.time + '</strong><div style="font-size:12px;opacity:.75">' + a.label + '</div></div>';
                const actions = document.createElement('div');
                const tog = document.createElement('button');
                tog.textContent = a.enabled ? 'On' : 'Off';
                tog.onclick = () => onToggle(a.id);
                const del = document.createElement('button');
                del.textContent = 'Delete';
                del.onclick = () => onDelete(a.id);
                actions.append(tog, del);
                row.append(actions);
                container.append(row);
              }
            }
        """.trimIndent(),
        "src/index.html" to """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
              <title>$title</title>
              <style>
                :root { color-scheme: dark; font-family: system-ui, sans-serif; }
                body { margin: 0; background: #111315; color: #e3e3e3; padding: max(16px, env(safe-area-inset-top)) 16px 24px; max-width: 560px; margin-inline: auto; }
                .card { background: #191c20; border: 1px solid #2b3036; border-radius: 14px; padding: 14px; margin-bottom: 12px; }
                .alarm-row { display: flex; justify-content: space-between; align-items: center; padding: 10px 0; border-bottom: 1px solid #252a30; }
                button { min-height: 40px; border-radius: 10px; border: 1px solid #353b42; background: #23282e; color: #fff; padding: 0 12px; margin-left: 6px; }
                input { min-height: 40px; border-radius: 10px; border: 1px solid #353b42; background: #111315; color: #fff; padding: 0 10px; }
              </style>
            </head>
            <body>
              <div class="card">
                <h2 style="margin:0 0 10px 0;">$title</h2>
                <div style="display:flex;gap:8px;flex-wrap:wrap;">
                  <input id="alarm-time" type="time" value="07:00" />
                  <input id="alarm-label" type="text" placeholder="Wake up / Reminder" style="flex:1" />
                  <button id="alarm-add">Add</button>
                </div>
              </div>
              <div class="card" id="alarm-list"></div>
              <script type="module">
                import { AlarmStore } from './domain/alarmStore.js';
                import { renderAlarms } from './ui/alarmView.js';
                const store = new AlarmStore();
                const listEl = document.getElementById('alarm-list');
                const refresh = () => renderAlarms(listEl, store.list(), (id) => {
                  store.save(store.list().map(a => a.id === id ? { ...a, enabled: !a.enabled } : a));
                  refresh();
                }, (id) => {
                  store.save(store.list().filter(a => a.id !== id));
                  refresh();
                });
                document.getElementById('alarm-add').onclick = () => {
                  const t = document.getElementById('alarm-time').value || '07:00';
                  const l = document.getElementById('alarm-label').value.trim() || 'Alarm';
                  store.save([{ id: String(Date.now()), time: t, label: l, enabled: true }, ...store.list()]);
                  document.getElementById('alarm-label').value = '';
                  refresh();
                };
                refresh();
              </script>
            </body>
            </html>
        """.trimIndent()
    )

    private fun buildModularWebAppTemplate(title: String): Map<String, String> = linkedMapOf(
        "src/styles/app.css" to """
            :root { color-scheme: dark; font-family: system-ui, -apple-system, sans-serif; }
            body { margin: 0; background: #111315; color: #e3e3e3; padding: max(16px, env(safe-area-inset-top)) 16px 24px; }
            .shell { max-width: 680px; margin: 0 auto; background: #191c20; border: 1px solid #2b3036; border-radius: 16px; padding: 18px; }
        """.trimIndent(),
        "src/state/store.js" to """
            export const createStore = (initial) => {
              let state = { ...initial };
              const listeners = new Set();
              return {
                get: () => state,
                set: (patch) => { state = { ...state, ...patch }; listeners.forEach((fn) => fn(state)); },
                subscribe: (fn) => { listeners.add(fn); return () => listeners.delete(fn); }
              };
            };
        """.trimIndent(),
        "src/index.html" to """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
              <title>$title</title>
              <link rel="stylesheet" href="./styles/app.css" />
            </head>
            <body>
              <main class="shell" id="app-root">
                <h2 style="margin-top:0">$title</h2>
                <p style="opacity:.8">Clean Architecture Dusk Workspace ready.</p>
              </main>
              <script type="module">
                import { createStore } from './state/store.js';
                window.__duskStore = createStore({ title: "$title" });
              </script>
            </body>
            </html>
        """.trimIndent()
    )
}
