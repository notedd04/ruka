package com.example.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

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
    val updatedAtMillis: Long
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
                updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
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
 * App-local Virtual Filesystem (`/work/<slug>/`) with:
 * - Canonical per-project directory (`aio.json`, `spec.md`, `ROADMAP.md`, `PLAN.md`, `WALKTHROUGH.md`, `src/`, `assets/`, `.history/`, `index.json`)
 * - Pre-write `.history/` snapshots & instant restore
 * - Transactional temp-stage + verify + commit (no partial or invalid writes)
 * - Full-overwrite guard requiring an explicit `--rewrite "<reason>"` when replacing >45% of an existing file (>400 chars)
 */
class AioSandboxVfs(
    private val context: Context
) {
    val workRoot: File
        get() = File(context.filesDir, "work").apply { mkdirs() }

    private fun slugFileMapFile(): File = File(workRoot, ".project_slugs.json")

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
            clean in setOf("aio.json", "spec.md", "ROADMAP.md", "PLAN.md", "WALKTHROUGH.md", "index.json") -> clean
            clean.startsWith("src/") || clean.startsWith("assets/") || clean.startsWith(".history/") -> clean
            clean.startsWith("creations/") -> "src/" + clean.substringAfterLast('/')
            clean.startsWith("artifacts/") -> "assets/" + clean.substringAfterLast('/')
            clean.isBlank() -> if (languageHint.equals("aio", true)) "src/app.aio" else "src/index.html"
            clean.contains('/') -> clean
            else -> "src/$clean"
        }
    }

    suspend fun ensureProjectWorkspace(
        projectId: String,
        title: String = "AIO Project",
        category: String = "app",
        entryPath: String = "src/index.html",
        specSummary: String = ""
    ): VfsManifest = withContext(Dispatchers.IO) {
        val root = projectDir(projectId, title)
        val slug = root.name
        File(root, "src").mkdirs()
        File(root, "assets").mkdirs()
        File(root, ".history").mkdirs()

        val manifestFile = File(root, "aio.json")
        val now = System.currentTimeMillis()
        val current = if (manifestFile.exists()) VfsManifest.fromJson(manifestFile.readText()) else null
        val manifest = if (current != null) {
            current.copy(
                title = title.ifBlank { current.title },
                category = category.ifBlank { current.category },
                entryPath = entryPath.ifBlank { current.entryPath },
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
                updatedAtMillis = now
            )
        }
        manifestFile.writeText(manifest.toJson().toString(2))

        val specFile = File(root, "spec.md")
        if (!specFile.exists() || specFile.readText().isBlank()) {
            val initialSpec = buildString {
                append("# ").append(manifest.title).append("\n\n")
                append("- **Project ID**: `").append(projectId).append("`\n")
                append("- **Slug**: `").append(slug).append("`\n")
                append("- **Entry**: `").append(manifest.entryPath).append("`\n")
                if (specSummary.isNotBlank()) {
                    append("\n## Specification\n").append(specSummary.trim()).append('\n')
                }
            }
            specFile.writeText(initialSpec)
        }
        val roadmapFile = File(root, "ROADMAP.md")
        if (!roadmapFile.exists()) {
            roadmapFile.writeText("# Roadmap\n\n- [ ] Define core architecture & layout\n- [ ] Build interactive logic & styles\n- [ ] Verify static & runtime render\n")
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
        val inferredTitle = titleHint.ifBlank {
            Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE).find(norm)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }
        val relPath = normalizeToVfsRelativePath(rawPath, RepoMapBuilder.inferLanguage(rawPath, norm))
        val manifest = ensureProjectWorkspace(
            projectId = projectId,
            title = inferredTitle.ifBlank { "AIO Project" },
            entryPath = relPath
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
            entryPath = relPath,
            updatedAtMillis = System.currentTimeMillis()
        )
        File(root, "aio.json").writeText(updatedManifest.toJson().toString(2))

        // Persist lightweight symbol index (S1-S6) for fast zero-cost shell lookups
        runCatching {
            val summary = RepoMapBuilder.extractStructure(relPath, norm)
            File(root, "index.json").writeText(RepoMapBuilder.toStructureJson(summary))
        }
        relPath
    }

    suspend fun writeTransactional(
        projectId: String,
        rawPath: String,
        newContent: String,
        rewriteReason: String? = null,
        validator: ((String, String) -> List<String>)? = null
    ): VfsWriteOutcome = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        ensureProjectWorkspace(projectId)
        val relPath = normalizeToVfsRelativePath(rawPath, RepoMapBuilder.inferLanguage(rawPath, newContent))
        val target = resolveSafePath(root, relPath)
            ?: return@withContext VfsWriteOutcome(
                success = false,
                relativePath = relPath,
                errorCode = "invalid_path",
                message = "Refused path outside project sandbox: $rawPath"
            )
        val normalizedNew = ProjectFileCacheRepository.normalizeNewlines(newContent)
        val existingContent = if (target.exists()) ProjectFileCacheRepository.normalizeNewlines(target.readText()) else ""

        // Enforce --rewrite "<reason>" guard if replacing >45% of an existing file (>400 chars)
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

        // Validate staged content BEFORE committing anything to disk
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

    suspend fun deleteProjectDirectory(projectId: String) = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        if (root.exists()) {
            root.deleteRecursively()
        }
        val mapFile = slugFileMapFile()
        if (mapFile.exists()) {
            runCatching {
                val obj = JSONObject(mapFile.readText())
                obj.remove(projectId)
                mapFile.writeText(obj.toString(2))
            }
        }
    }
}
