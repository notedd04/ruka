package com.example.engine

import com.example.data.local.AioDatabase
import com.example.data.local.DevFileEntity
import com.example.data.local.FileCacheEntity
import com.example.data.local.LocalSourceArtifactEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class ReadFileResult(
    val status: String, // unchanged | diff | range | structure | full | not_found
    val path: String,
    val contentHash: String = "",
    val lineCount: Int = 0,
    val startLine: Int? = null,
    val endLine: Int? = null,
    val body: String = "",
    val unifiedDiff: String = "",
    val structureJson: String = "",
    val message: String = ""
) {
    fun toModelText(): String = when (status) {
        "unchanged" ->
            "[READ_FILE UNCHANGED path=\"$path\" hash=$contentHash lines=$lineCount]: File has not changed since hash $contentHash. Reuse your existing snippet/knowledge without rereading."
        "diff" ->
            "[READ_FILE DIFF path=\"$path\" new_hash=$contentHash lines=$lineCount]:\n$message\n```diff\n$unifiedDiff\n```"
        "range" ->
            "[READ_FILE RANGE path=\"$path\" hash=$contentHash lines=${startLine}-${endLine} of $lineCount]:\n$body"
        "structure" ->
            "[READ_FILE STRUCTURE path=\"$path\" hash=$contentHash lines=$lineCount]: File is large; showing symbol skeleton instead of full body. Call read_file(path=\"$path\", start_line=..., end_line=...) or read_file(path=\"$path\", symbol=\"...\") to inspect specific sections.\n$body"
        "full" ->
            "[READ_FILE FULL path=\"$path\" hash=$contentHash lines=$lineCount]:\n$body"
        else ->
            "[READ_FILE NOT_FOUND path=\"$path\"]: $message"
    }
}

/**
 * Ticket M1: Content-hashed File Cache & Semantic-Cache Read Contract.
 * Every cached file tracks its SHA-256 hash, line count, parsed structure summary, and read/write timestamps.
 */
class ProjectFileCacheRepository(
    private val db: AioDatabase
) {
    companion object {
        const val LARGE_FILE_LINES_THRESHOLD = 180
        const val LARGE_FILE_CHARS_THRESHOLD = 7_500
        const val MAX_RANGE_LINES = 300

        fun sha256Hex(content: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(content.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun normalizeNewlines(text: String): String = text.replace("\r\n", "\n")

        fun canonicalCreationPath(title: String, language: String, shortId: String = ""): String {
            val slug = title.lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(36)
                .ifBlank { "creation" }
            val ext = if (language.equals("aio", true)) "aio" else "html"
            val suffix = if (shortId.isNotBlank()) "_${shortId.take(6)}" else ""
            return "creations/${slug}${suffix}.$ext"
        }

        fun computeUnifiedDiff(
            filePath: String,
            oldContent: String,
            newContent: String,
            contextLines: Int = 3
        ): String {
            val oldLines = normalizeNewlines(oldContent).lines()
            val newLines = normalizeNewlines(newContent).lines()
            if (oldLines == newLines) return ""

            // Find common prefix and suffix for fast, crisp hunk generation on single/multi-line patches
            var prefix = 0
            while (prefix < oldLines.size && prefix < newLines.size && oldLines[prefix] == newLines[prefix]) {
                prefix++
            }
            var oldEnd = oldLines.lastIndex
            var newEnd = newLines.lastIndex
            while (oldEnd >= prefix && newEnd >= prefix && oldLines[oldEnd] == newLines[newEnd]) {
                oldEnd--
                newEnd--
            }

            // If changes are localized, emit one tight hunk; otherwise run LCS over the bounded inner span
            val innerOldLen = (oldEnd - prefix + 1).coerceAtLeast(0)
            val innerNewLen = (newEnd - prefix + 1).coerceAtLeast(0)
            if (innerOldLen * innerNewLen > 90_000) {
                val ctxStart = (prefix - contextLines).coerceAtLeast(0)
                val ctxOldEnd = (oldEnd + contextLines).coerceAtMost(oldLines.lastIndex)
                val ctxNewEnd = (newEnd + contextLines).coerceAtMost(newLines.lastIndex)
                return buildString {
                    append("--- a/").append(filePath).append('\n')
                    append("+++ b/").append(filePath).append('\n')
                    append("@@ -").append(ctxStart + 1).append(',').append(ctxOldEnd - ctxStart + 1)
                        .append(" +").append(ctxStart + 1).append(',').append(ctxNewEnd - ctxStart + 1).append(" @@\n")
                    for (i in ctxStart until prefix) append(' ').append(oldLines[i]).append('\n')
                    for (i in prefix..oldEnd) append('-').append(oldLines[i]).append('\n')
                    for (i in prefix..newEnd) append('+').append(newLines[i]).append('\n')
                    for (i in (oldEnd + 1)..ctxOldEnd) append(' ').append(oldLines[i]).append('\n')
                }.trimEnd()
            }

            // Myers/DP LCS on trimmed inner slice
            val subOld = if (prefix <= oldEnd) oldLines.subList(prefix, oldEnd + 1) else emptyList()
            val subNew = if (prefix <= newEnd) newLines.subList(prefix, newEnd + 1) else emptyList()
            val m = subOld.size
            val n = subNew.size
            val dp = Array(m + 1) { IntArray(n + 1) }
            for (i in m - 1 downTo 0) {
                for (j in n - 1 downTo 0) {
                    dp[i][j] = if (subOld[i] == subNew[j]) 1 + dp[i + 1][j + 1]
                    else maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
            val ops = mutableListOf<Pair<Char, String>>()
            val ctxPreStart = (prefix - contextLines).coerceAtLeast(0)
            for (k in ctxPreStart until prefix) ops += ' ' to oldLines[k]
            var i = 0
            var j = 0
            while (i < m && j < n) {
                when {
                    subOld[i] == subNew[j] -> { ops += ' ' to subOld[i]; i++; j++ }
                    dp[i + 1][j] >= dp[i][j + 1] -> { ops += '-' to subOld[i]; i++ }
                    else -> { ops += '+' to subNew[j]; j++ }
                }
            }
            while (i < m) { ops += '-' to subOld[i]; i++ }
            while (j < n) { ops += '+' to subNew[j]; j++ }
            val ctxPostEnd = (oldEnd + contextLines).coerceAtMost(oldLines.lastIndex)
            for (k in (oldEnd + 1)..ctxPostEnd) ops += ' ' to oldLines[k]

            val oldCount = ops.count { it.first == ' ' || it.first == '-' }
            val newCount = ops.count { it.first == ' ' || it.first == '+' }
            return buildString {
                append("--- a/").append(filePath).append('\n')
                append("+++ b/").append(filePath).append('\n')
                append("@@ -").append(ctxPreStart + 1).append(',').append(oldCount)
                    .append(" +").append(ctxPreStart + 1).append(',').append(newCount).append(" @@\n")
                ops.forEach { (sign, line) ->
                    append(sign).append(line).append('\n')
                }
            }.trimEnd()
        }
    }

    suspend fun cacheFile(
        projectId: String,
        path: String,
        content: String,
        markRead: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): FileCacheEntity = withContext(Dispatchers.IO) {
        val cleanPath = path.trim().ifBlank { "creations/untitled.html" }
        val normalized = normalizeNewlines(content)
        val hash = sha256Hex(normalized)
        val lines = normalized.lines()
        val existing = db.fileCacheDao().getByProjectAndPath(projectId, cleanPath)

        if (existing != null && existing.contentHash == hash && existing.structureSummary.isNotBlank()) {
            val updated = existing.copy(
                projectId = projectId,
                lastReadAt = if (markRead) nowMillis else existing.lastReadAt
            )
            db.fileCacheDao().upsert(updated)
            return@withContext updated
        }

        val summary = RepoMapBuilder.extractStructure(cleanPath, normalized)
        val summaryJson = RepoMapBuilder.toStructureJson(summary)
        val entity = FileCacheEntity(
            path = cleanPath,
            projectId = projectId,
            content = normalized,
            contentHash = hash,
            lineCount = lines.size.coerceAtLeast(1),
            structureSummary = summaryJson,
            lastReadAt = if (markRead) nowMillis else (existing?.lastReadAt ?: nowMillis),
            lastModifiedAt = nowMillis
        )
        db.fileCacheDao().upsert(entity)
        entity
    }

    suspend fun getCached(projectId: String, path: String): FileCacheEntity? = withContext(Dispatchers.IO) {
        val clean = path.trim()
        db.fileCacheDao().getByProjectAndPath(projectId, clean)?.let { return@withContext it }

        val projectFiles = db.fileCacheDao().listByProject(projectId)
        projectFiles.firstOrNull {
            it.path.equals(clean, ignoreCase = true) ||
                it.path.substringAfterLast('/').equals(clean.substringAfterLast('/'), ignoreCase = true)
        }?.let { return@withContext it }

        // Fall back to DevFileEntity or LocalSourceArtifactEntity belonging to this project/workspace if not yet cached
        val allDev = db.devFileDao().listAll()
        val devMatch = allDev.filter {
            it.projectId == projectId || it.workspaceId == projectId || it.projectId.isBlank()
        }.firstOrNull {
            it.path.equals(clean, ignoreCase = true) ||
                it.id.equals(clean, ignoreCase = true) ||
                it.path.substringAfterLast('/').equals(clean.substringAfterLast('/'), ignoreCase = true)
        }
        if (devMatch != null) {
            return@withContext cacheFile(projectId, devMatch.path, devMatch.content, nowMillis = devMatch.updatedAtMillis)
        }

        val artifactMatch = db.localSourceArtifactDao().getById(clean)
        if (artifactMatch != null) {
            val artPath = "artifacts/${artifactMatch.id}_${artifactMatch.label}"
            return@withContext cacheFile(projectId, artPath, artifactMatch.content, nowMillis = artifactMatch.createdAtMillis)
        }
        null
    }

    suspend fun listProjectFiles(projectId: String): List<FileCacheEntity> = withContext(Dispatchers.IO) {
        db.fileCacheDao().listByProject(projectId)
    }

    suspend fun syncProjectSources(
        projectId: String,
        activeCreation: ActiveCreationSource?,
        savedDevFiles: List<DevFileEntity>,
        pastedArtifacts: List<LocalSourceArtifactEntity>,
        vfsFiles: Map<String, String> = emptyMap(),
        preferredEntryPath: String? = null
    ): String? = withContext(Dispatchers.IO) {
        var activePath: String? = null
        // Sync saved dev files belonging to this project/workspace or recently updated (bounded to avoid bloat)
        savedDevFiles
            .filter { it.projectId == projectId || it.workspaceId == projectId || it.path.startsWith("creations/") }
            .take(16)
            .forEach { dev ->
                val normalizedDev = normalizeNewlines(dev.content)
                val devHash = sha256Hex(normalizedDev)
                val existing = db.fileCacheDao().getByProjectAndPath(projectId, dev.path)
                if (existing == null || (existing.lastModifiedAt < dev.updatedAtMillis && existing.contentHash != devHash)) {
                    cacheFile(projectId, dev.path, normalizedDev, nowMillis = dev.updatedAtMillis)
                }
            }

        // Sync VFS source files on disk (ignoring boilerplate/bookkeeping folders)
        var firstVfsSourcePath: String? = null
        val filteredVfsEntries = vfsFiles.entries
            .filter { (rel, content) ->
                val cleanRel = rel.replace('\\', '/').trimStart('/')
                cleanRel.isNotBlank() &&
                    content.isNotBlank() &&
                    !cleanRel.startsWith(".history/") &&
                    !cleanRel.startsWith(".aio/") &&
                    !cleanRel.startsWith("logs/") &&
                    !cleanRel.startsWith("dist/") &&
                    cleanRel != "project.aio"
            }
            .sortedBy { it.key }
            .take(40)
        filteredVfsEntries.forEach { (rel, rawContent) ->
            val cleanRel = rel.replace('\\', '/').trimStart('/')
            val normalizedVfs = normalizeNewlines(rawContent)
            val vfsHash = sha256Hex(normalizedVfs)
            val existing = db.fileCacheDao().getByProjectAndPath(projectId, cleanRel)
            if (existing == null || existing.contentHash != vfsHash) {
                cacheFile(projectId, cleanRel, normalizedVfs)
            }
            if (firstVfsSourcePath == null && !cleanRel.startsWith("docs/")) {
                firstVfsSourcePath = cleanRel
            }
        }

        val seenArtifactHashes = linkedMapOf<String, String>()
        val existingArtifactsByHash = db.fileCacheDao().listByProject(projectId)
            .filter { it.path.startsWith("artifacts/") }
            .groupBy { it.contentHash }
        existingArtifactsByHash.forEach { (hash, group) ->
            val sorted = group.sortedBy { it.lastModifiedAt }
            sorted.firstOrNull()?.let { seenArtifactHashes.putIfAbsent(hash, it.path) }
            sorted.drop(1).forEach { dup ->
                db.fileCacheDao().deleteByProjectAndPath(projectId, dup.path)
            }
        }

        var latestArtifactPath: String? = null
        pastedArtifacts.take(6).forEach { art ->
            val normalizedArt = normalizeNewlines(art.content)
            val artHash = sha256Hex(normalizedArt)
            val existingCanonicalPath = seenArtifactHashes[artHash]
            if (existingCanonicalPath != null) {
                if (latestArtifactPath == null) latestArtifactPath = existingCanonicalPath
            } else {
                val path = "artifacts/${art.id}_${art.label}"
                cacheFile(projectId, path, normalizedArt, nowMillis = art.createdAtMillis)
                seenArtifactHashes[artHash] = path
                if (latestArtifactPath == null) latestArtifactPath = path
            }
        }

        if (activeCreation != null) {
            val normalizedActive = normalizeNewlines(activeCreation.rawSource)
            val activeHash = sha256Hex(normalizedActive)
            // Prefer matching an existing DevFile path if its title/hash matches
            val existingByHash = db.fileCacheDao().listByProject(projectId).firstOrNull { it.contentHash == activeHash }
            val matchingDev = savedDevFiles.firstOrNull {
                it.id == "creation_${activeCreation.contentHash}" ||
                    sha256Hex(normalizeNewlines(it.content)) == activeHash
            }
            val targetPath = existingByHash?.path
                ?: matchingDev?.path
                ?: canonicalCreationPath(activeCreation.title, activeCreation.language, activeCreation.contentHash)
            val existing = db.fileCacheDao().getByProjectAndPath(projectId, targetPath)
            // Only overwrite cache if cache doesn't already hold a newer patched version!
            if (existing == null) {
                cacheFile(projectId, targetPath, normalizedActive)
            }
            activePath = targetPath
        } else if (latestArtifactPath != null) {
            activePath = latestArtifactPath
        } else {
            val cleanPreferred = preferredEntryPath?.replace('\\', '/')?.trimStart('/')?.takeIf { it.isNotBlank() }
            val cachedList = db.fileCacheDao().listByProject(projectId)
            activePath = cleanPreferred?.takeIf { pref -> cachedList.any { it.path.equals(pref, ignoreCase = true) } }
                ?: cachedList.firstOrNull {
                    val l = it.path.lowercase()
                    !l.startsWith("docs/") && (
                        l.endsWith("index.html") || l.endsWith("main.ts") || l.endsWith("main.js") ||
                            l.endsWith("main.kt") || l.endsWith("app.tsx") || l.endsWith("app.aio") ||
                            l.endsWith("project.godot")
                        )
                }?.path
                ?: firstVfsSourcePath
                ?: cachedList.firstOrNull { !it.path.startsWith("docs/") }?.path
                ?: cachedList.firstOrNull()?.path
        }
        activePath
    }

    /**
     * Semantic-cache style read:
     * - knownHash == currentHash -> status="unchanged" (~0 tokens)
     * - knownHash != currentHash -> status="diff" (returns diff since knownHash if recorded)
     * - symbol / startLine / endLine -> status="range" (max 200 lines per call)
     * - large file without range -> status="structure" (symbol skeleton + line ranges)
     * - small file -> status="full"
     */
    suspend fun readFile(
        projectId: String,
        path: String,
        knownHash: String? = null,
        startLine: Int? = null,
        endLine: Int? = null,
        symbol: String? = null
    ): ReadFileResult = withContext(Dispatchers.IO) {
        val entity = getCached(projectId, path)
            ?: return@withContext ReadFileResult(
                status = "not_found",
                path = path,
                message = "No cached file matched \"$path\". Call get_repo_map or creations_list to inspect valid paths."
            )

        val now = System.currentTimeMillis()
        db.fileCacheDao().touchReadAt(projectId, entity.path, now)
        val lines = entity.content.lines()
        val totalLines = lines.size.coerceAtLeast(1)

        val hasExplicitSlice = startLine != null || endLine != null || !symbol.isNullOrBlank()
        if (!knownHash.isNullOrBlank() && !hasExplicitSlice) {
            if (knownHash.equals(entity.contentHash, ignoreCase = true) ||
                entity.contentHash.startsWith(knownHash, ignoreCase = true)
            ) {
                return@withContext ReadFileResult(
                    status = "unchanged",
                    path = entity.path,
                    contentHash = entity.contentHash,
                    lineCount = totalLines
                )
            }
            val matchingPatch = db.patchJournalDao().findByFileAndOldHash(entity.path, knownHash)
            val diffText = if (matchingPatch != null && matchingPatch.newHash == entity.contentHash) {
                matchingPatch.unifiedDiff
            } else {
                // Return recent patch diffs + structure notice
                val recent = db.patchJournalDao().listRecentForFile(entity.path, limit = 3)
                recent.joinToString("\n\n") { it.unifiedDiff }.ifBlank {
                    "(File changed from hash ${knownHash.take(10)} to ${entity.contentHash.take(10)}. Request specific line ranges or symbol.)"
                }
            }
            return@withContext ReadFileResult(
                status = "diff",
                path = entity.path,
                contentHash = entity.contentHash,
                lineCount = totalLines,
                unifiedDiff = diffText,
                message = "File changed since ${knownHash.take(10)} -> ${entity.contentHash.take(10)}"
            )
        }

        if (!symbol.isNullOrBlank()) {
            val range = RepoMapBuilder.findSymbolRange(entity.content, symbol, entity.path)
            if (range != null) {
                val s = (range.first - 2).coerceIn(1, totalLines)
                val e = (range.last + 2).coerceIn(s, minOf(totalLines, s + MAX_RANGE_LINES - 1))
                return@withContext ReadFileResult(
                    status = "range",
                    path = entity.path,
                    contentHash = entity.contentHash,
                    lineCount = totalLines,
                    startLine = s,
                    endLine = e,
                    body = formatNumberedLines(lines, s, e)
                )
            }
        }

        if (startLine != null || endLine != null) {
            val s = (startLine ?: 1).coerceIn(1, totalLines)
            val requestedEnd = endLine ?: (s + 119)
            val e = requestedEnd.coerceIn(s, minOf(totalLines, s + MAX_RANGE_LINES - 1))
            return@withContext ReadFileResult(
                status = "range",
                path = entity.path,
                contentHash = entity.contentHash,
                lineCount = totalLines,
                startLine = s,
                endLine = e,
                body = formatNumberedLines(lines, s, e)
            )
        }

        if (totalLines > LARGE_FILE_LINES_THRESHOLD || entity.content.length > LARGE_FILE_CHARS_THRESHOLD) {
            val skeleton = RepoMapBuilder.renderRepoMap(
                files = listOf(entity),
                tokenBudget = 900,
                focusPath = entity.path,
                openFilePaths = setOf(entity.path)
            )
            return@withContext ReadFileResult(
                status = "structure",
                path = entity.path,
                contentHash = entity.contentHash,
                lineCount = totalLines,
                body = skeleton,
                structureJson = entity.structureSummary
            )
        }

        ReadFileResult(
            status = "full",
            path = entity.path,
            contentHash = entity.contentHash,
            lineCount = totalLines,
            startLine = 1,
            endLine = totalLines,
            body = formatNumberedLines(lines, 1, totalLines)
        )
    }

    private fun formatNumberedLines(lines: List<String>, startLine: Int, endLine: Int): String = buildString {
        for (lineNum in startLine..endLine) {
            append(lineNum).append(" | ").append(lines[lineNum - 1]).append('\n')
        }
        if (endLine >= lines.size) {
            append("[EOF at line ").append(lines.size).append(']')
        } else {
            append("[More lines: L").append(endLine + 1).append('-').append(lines.size).append(']')
        }
    }
}
