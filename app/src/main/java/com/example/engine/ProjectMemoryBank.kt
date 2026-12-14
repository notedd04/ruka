package com.example.engine

import android.content.Context
import com.example.data.local.AioDatabase
import com.example.data.local.ProjectMemoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Ticket M4: Tiered Project Memory Bank.
 *
 * Manages:
 * - `project_memory/<projectId>/AIO.md` (Project Constitution)
 * - `project_memory/<projectId>/MEMORY.md` (Compact index capped at 200 lines / 25 KB)
 * - `project_memory/<projectId>/memory/<topic>.md` (Durable topic files)
 * - `project_memory/<projectId>/repo_map.json` (Persisted symbol skeleton snapshot)
 * - Room table `project_memory` for fast query/search and Dreaming consolidation.
 */
class ProjectMemoryBank(
    private val context: Context,
    private val db: AioDatabase
) {
    companion object {
        val VALID_TYPES = setOf("fact", "research", "architecture", "draft", "file_tree", "decision")
        const val MEMORY_INDEX_MAX_LINES = 200
        const val MEMORY_INDEX_MAX_BYTES = 25_600

        private val DEFAULT_CONSTITUTION = """
            # AIO Project Constitution
            - NEVER rewrite an entire existing file for a small or targeted change; use `apply_patch` (exact `old_string`) or `apply_patch_hunks`.
            - Consult `<repo_map>` and `<memory_index>` before inspecting code; call `read_file` with `known_hash`, `start_line`/`end_line`, or `symbol`.
            - Do NOT invent external frameworks; use only injected `aio.*`, `window.AIOBridge`, bundled Three.js vendor assets, and standard browser APIs.
            - Always honor syntax feedback returned by post-patch verification and repair issues incrementally.
        """.trimIndent()
    }

    private fun projectRoot(projectId: String): File {
        val safeId = projectId.replace(Regex("[^A-Za-z0-9_.-]"), "_").ifBlank { "default" }
        return File(context.filesDir, "project_memory/$safeId").apply { mkdirs() }
    }

    private fun memoryTopicsDir(projectId: String): File =
        File(projectRoot(projectId), "memory").apply { mkdirs() }

    private fun slugify(text: String): String =
        text.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(48)
            .ifBlank { "entry" }

    suspend fun ensureConstitution(projectId: String): File = withContext(Dispatchers.IO) {
        val file = File(projectRoot(projectId), "AIO.md")
        if (!file.exists() || file.readText().isBlank()) {
            file.writeText(DEFAULT_CONSTITUTION)
        }
        file
    }

    suspend fun loadConstitutionExcerpt(projectId: String, maxChars: Int = 1_100): String =
        withContext(Dispatchers.IO) {
            val file = ensureConstitution(projectId)
            file.readText().trim().take(maxChars)
        }

    suspend fun saveConstitution(projectId: String, markdownText: String): String =
        withContext(Dispatchers.IO) {
            val cleaned = markdownText.trim().ifBlank { DEFAULT_CONSTITUTION }
            val file = File(projectRoot(projectId), "AIO.md")
            file.writeText(cleaned)
            cleaned
        }

    suspend fun resetConstitution(projectId: String): String =
        saveConstitution(projectId, DEFAULT_CONSTITUTION)

    suspend fun deleteMemoryEntry(projectId: String, entryId: String, title: String) =
        withContext(Dispatchers.IO) {
            db.projectMemoryDao().deleteById(entryId)
            val topicFile = File(memoryTopicsDir(projectId), "${slugify(title)}.md")
            if (topicFile.exists()) topicFile.delete()
            regenerateMemoryIndex(projectId)
        }

    suspend fun clearProjectMemory(projectId: String) =
        withContext(Dispatchers.IO) {
            db.projectMemoryDao().deleteByProject(projectId)
            db.patchJournalDao().deleteByProject(projectId)
            db.fileCacheDao().deleteByProject(projectId)
            projectRoot(projectId).deleteRecursively()
            ensureConstitution(projectId)
            regenerateMemoryIndex(projectId)
        }

    suspend fun saveRepoMapSnapshot(projectId: String, renderedMap: String, fileCount: Int) =
        withContext(Dispatchers.IO) {
            val root = projectRoot(projectId)
            val json = JSONObject().apply {
                put("projectId", projectId)
                put("updatedAt", System.currentTimeMillis())
                put("fileCount", fileCount)
                put("map", renderedMap)
            }.toString(2)
            File(root, "repo_map.json").writeText(json)
        }

    suspend fun saveMemory(
        projectId: String,
        title: String,
        content: String,
        type: String,
        tags: List<String> = emptyList()
    ): ProjectMemoryEntity = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "Untitled Note" }
        val cleanType = type.trim().lowercase().takeIf { it in VALID_TYPES } ?: "fact"
        val cleanContent = content.trim()
        val cleanTags = tags.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(",")
        val now = System.currentTimeMillis()

        val existing = db.projectMemoryDao().getByTitle(projectId, cleanTitle)
        val entity = if (existing != null) {
            existing.copy(
                content = cleanContent,
                type = cleanType,
                tags = cleanTags.ifBlank { existing.tags },
                updatedAt = now,
                stale = false
            )
        } else {
            ProjectMemoryEntity(
                id = "mem_${UUID.randomUUID().toString().take(10)}",
                projectId = projectId,
                title = cleanTitle,
                content = cleanContent,
                type = cleanType,
                tags = cleanTags,
                updatedAt = now,
                stale = false
            )
        }
        db.projectMemoryDao().upsert(entity)

        // Persist detailed topic markdown file on disk
        val topicFile = File(memoryTopicsDir(projectId), "${slugify(cleanTitle)}.md")
        val mdBody = buildString {
            append("# ").append(cleanTitle).append("\n\n")
            append("- **Type**: ").append(cleanType).append("\n")
            if (entity.tags.isNotBlank()) append("- **Tags**: ").append(entity.tags).append("\n")
            append("- **Updated**: ").append(now).append("\n\n")
            append(cleanContent).append("\n")
        }
        topicFile.writeText(mdBody)

        regenerateMemoryIndex(projectId)
        entity
    }

    suspend fun readMemory(
        projectId: String,
        title: String? = null,
        type: String? = null
    ): String = withContext(Dispatchers.IO) {
        if (!title.isNullOrBlank()) {
            val match = db.projectMemoryDao().getByTitle(projectId, title.trim())
                ?: db.projectMemoryDao().listActiveByProject(projectId).firstOrNull {
                    it.title.contains(title.trim(), ignoreCase = true)
                }
            if (match != null) {
                val topicFile = File(memoryTopicsDir(projectId), "${slugify(match.title)}.md")
                val body = if (topicFile.exists()) topicFile.readText() else match.content
                return@withContext "[MEMORY_ENTRY title=\"${match.title}\" type=${match.type} tags=\"${match.tags}\"]:\n$body"
            }
            return@withContext "[MEMORY_ENTRY NOT_FOUND]: No memory entry matching \"$title\"."
        }

        if (!type.isNullOrBlank()) {
            val cleanType = type.trim().lowercase()
            val list = db.projectMemoryDao().listByType(projectId, cleanType)
            if (list.isEmpty()) {
                return@withContext "[MEMORY_LIST type=$cleanType]: No active memory entries of type '$cleanType'."
            }
            return@withContext buildString {
                append("[MEMORY_LIST type=").append(cleanType).append(" count=").append(list.size).append("]:\n")
                list.take(30).forEach { m ->
                    append("- ").append(m.title)
                    if (m.tags.isNotBlank()) append(" [").append(m.tags).append("]")
                    append(": ").append(m.content.replace('\n', ' ').take(160)).append('\n')
                }
            }
        }

        val indexText = loadMemoryIndexBounded(projectId)
        "[MEMORY_INDEX]:\n$indexText"
    }

    suspend fun searchMemory(
        projectId: String,
        query: String,
        topK: Int = 5
    ): String = withContext(Dispatchers.IO) {
        val all = db.projectMemoryDao().listActiveByProject(projectId)
        if (all.isEmpty()) return@withContext "[MEMORY_SEARCH]: Project Memory Bank is currently empty."

        val terms = query.lowercase().split(Regex("[^a-z0-9_]+")).filter { it.length >= 2 }.distinct()
        val scored = all.map { entry ->
            val titleL = entry.title.lowercase()
            val tagsL = entry.tags.lowercase()
            val bodyL = entry.content.lowercase()
            var score = 0
            if (titleL.contains(query.lowercase())) score += 20
            if (bodyL.contains(query.lowercase())) score += 10
            terms.forEach { t ->
                if (titleL.contains(t)) score += 8
                if (tagsL.contains(t)) score += 6
                if (bodyL.contains(t)) score += 3
            }
            entry to score
        }
            .filter { it.second > 0 || terms.isEmpty() }
            .sortedWith(compareByDescending<Pair<ProjectMemoryEntity, Int>> { it.second }.thenByDescending { it.first.updatedAt })
            .take(topK.coerceIn(1, 15))

        if (scored.isEmpty()) {
            return@withContext "[MEMORY_SEARCH \"$query\"]: No matching memory entries found."
        }

        buildString {
            append("[MEMORY_SEARCH \"$query\" (${scored.size} hit(s))]:\n")
            scored.forEach { (m, _) ->
                append("- [").append(m.type).append("] ").append(m.title)
                if (m.tags.isNotBlank()) append(" (tags: ").append(m.tags).append(")")
                append("\n  ").append(m.content.replace('\n', ' ').take(320)).append('\n')
            }
        }
    }

    /**
     * Regenerates `MEMORY.md` index with one concise line per active entry pointing to its topic file,
     * keeping the index fast and strictly bounded when loaded at session start.
     */
    suspend fun regenerateMemoryIndex(projectId: String): File = withContext(Dispatchers.IO) {
        val active = db.projectMemoryDao().listActiveByProject(projectId)
        val indexFile = File(projectRoot(projectId), "MEMORY.md")
        val content = buildString {
            append("# Project Memory Index\n")
            if (active.isEmpty()) {
                append("- (no saved entries yet)\n")
            } else {
                active.take(MEMORY_INDEX_MAX_LINES - 2).forEach { entry ->
                    val slug = slugify(entry.title)
                    val summarySnippet = entry.content.replace('\n', ' ').replace(Regex("\\s+"), " ").trim().take(100)
                    val tagPart = if (entry.tags.isNotBlank()) " [${entry.tags}]" else ""
                    append("- [").append(entry.type).append("] **").append(entry.title).append("**")
                        .append(tagPart).append(" — ").append(summarySnippet)
                        .append(" (`memory/").append(slug).append(".md`)\n")
                }
            }
        }
        indexFile.writeText(content)
        indexFile
    }

    /**
     * Loads `MEMORY.md` enforcing Claude Code's 200-line / 25 KB session-start ceiling.
     */
    suspend fun loadMemoryIndexBounded(
        projectId: String,
        maxLines: Int = MEMORY_INDEX_MAX_LINES,
        maxBytes: Int = MEMORY_INDEX_MAX_BYTES
    ): String = withContext(Dispatchers.IO) {
        val indexFile = File(projectRoot(projectId), "MEMORY.md")
        if (!indexFile.exists()) {
            regenerateMemoryIndex(projectId)
        }
        val raw = runCatching { indexFile.readText() }.getOrDefault("")
        if (raw.isBlank()) return@withContext "(empty memory index)"

        val out = StringBuilder()
        var byteCount = 0
        val lines = raw.lines()
        for ((idx, line) in lines.withIndex()) {
            if (idx >= maxLines) break
            val bytes = line.toByteArray(Charsets.UTF_8).size + 1
            if (byteCount + bytes > maxBytes) break
            if (out.isNotEmpty()) out.append('\n')
            out.append(line)
            byteCount += bytes
        }
        out.toString()
    }
}
