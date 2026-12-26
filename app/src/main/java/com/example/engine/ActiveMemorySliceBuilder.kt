package com.example.engine

import com.example.data.local.AioDatabase
import com.example.data.local.FileCacheEntity
import com.example.data.local.PatchRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ActiveMemorySlice(
    val projectId: String,
    val constitution: String,
    val memoryIndex: String,
    val repoMap: String,
    val activeFilesXml: String,
    val lastError: String,
    val recentActions: String,
    val activeFilePath: String?,
    val activeFileHash: String?,
    val projectAnchor: String = ""
) {
    fun toXmlBlock(): String = buildString {
        if (projectAnchor.isNotBlank()) {
            append("<project_anchor>\n").append(projectAnchor.trim()).append("\n</project_anchor>\n\n")
        }
        append("<project_constitution>\n").append(constitution.trim()).append("\n</project_constitution>\n\n")
        if (memoryIndex.isNotBlank()) {
            append("<memory_index>\n").append(memoryIndex.trim()).append("\n</memory_index>\n\n")
        }
        if (repoMap.isNotBlank()) {
            append("<repo_map>\n").append(repoMap.trim()).append("\n</repo_map>\n\n")
        }
        if (activeFilesXml.isNotBlank()) {
            append("<active_files>\n").append(activeFilesXml.trim()).append("\n</active_files>\n\n")
        }
        if (lastError.isNotBlank()) {
            append("<last_error>\n").append(lastError.trim()).append("\n</last_error>\n\n")
        }
        if (recentActions.isNotBlank()) {
            append("<recent_actions>\n").append(recentActions.trim()).append("\n</recent_actions>")
        }
    }.trim()
}

/**
 * Ticket M6: Sliceagent "Active Memory Slice" builder.
 * Rebuilds a bounded working set per turn from ground truth (AIO.md, bounded MEMORY.md,
 * token-budgeted repo_map, relevant file line slices/diffs with SHA-256 hashes, verbatim
 * last error, and recent patch journal actions) instead of blowing up the context window.
 */
class ActiveMemorySliceBuilder(
    private val db: AioDatabase,
    private val fileCache: ProjectFileCacheRepository,
    private val memoryBank: ProjectMemoryBank
) {
    suspend fun buildSlice(
        projectId: String,
        userPrompt: String,
        focusFilePath: String?,
        lastVerbatimError: String = "",
        repoMapTokenBudget: Int = 1280,
        profile: com.example.ai.ModelExecutionProfile? = null
    ): ActiveMemorySlice = withContext(Dispatchers.IO) {
        val effectiveBudget = profile?.repoMapTokenBudget ?: repoMapTokenBudget
        val effectiveConstChars = profile?.constitutionMaxChars ?: 2_000
        val effectiveMaxSecondary = profile?.maxSecondaryModules ?: 2

        val constitution = memoryBank.loadConstitutionExcerpt(projectId, maxChars = effectiveConstChars)
        val memoryIndex = memoryBank.loadMemoryIndexBounded(projectId)
        val projectFiles = fileCache.listProjectFiles(projectId)

        val focusKeywords = Regex("[A-Za-z0-9_]{3,}")
            .findAll(userPrompt.lowercase())
            .map { it.value }
            .distinct()
            .take(14)
            .toSet()

        val focusEntity: FileCacheEntity? = if (!focusFilePath.isNullOrBlank()) {
            projectFiles.firstOrNull { it.path.equals(focusFilePath, ignoreCase = true) }
                ?: fileCache.getCached(projectId, focusFilePath)
        } else null

        val secondaryMatchedFiles = projectFiles
            .filter { cand ->
                cand.path != focusEntity?.path &&
                    !cand.path.startsWith("docs/") &&
                    !cand.path.startsWith("artifacts/")
            }
            .mapNotNull { cand ->
                val lowerPath = cand.path.lowercase()
                val summaryLower = cand.structureSummary.lowercase()
                val pathScore = focusKeywords.count { kw -> lowerPath.contains(kw) } * 12
                val symScore = focusKeywords.count { kw -> summaryLower.contains(kw) } * 4
                val score = pathScore + symScore
                if (score > 0) cand to score else null
            }
            .sortedWith(compareByDescending<Pair<FileCacheEntity, Int>> { it.second }.thenByDescending { it.first.lastModifiedAt })
            .take(effectiveMaxSecondary)
            .map { it.first }

        val openPaths = (listOfNotNull(focusEntity?.path) + secondaryMatchedFiles.map { it.path }).toSet()
        val repoMap = RepoMapBuilder.renderRepoMap(
            files = projectFiles,
            tokenBudget = effectiveBudget,
            focusPath = focusEntity?.path,
            focusKeywords = focusKeywords,
            openFilePaths = openPaths
        )

        val recentPatches = db.patchJournalDao().listRecentForProject(projectId, limit = 10)

        val renderedActiveFiles = buildList {
            if (focusEntity != null) {
                add(renderActiveFileXml(focusEntity, focusKeywords, recentPatches, compactSecondary = false, profile = profile))
            }
            secondaryMatchedFiles.forEach { extra ->
                add(renderActiveFileXml(extra, focusKeywords, recentPatches, compactSecondary = true, profile = profile))
            }
        }
        val activeFilesXml = renderedActiveFiles.joinToString("\n\n")

        val recentActions = if (recentPatches.isEmpty()) {
            ""
        } else {
            buildString {
                recentPatches.forEach { p ->
                    append("- patch ").append(p.filePath)
                        .append(" (").append(p.oldHash.take(8)).append("->").append(p.newHash.take(8))
                        .append(", syntaxOk=").append(p.syntaxOk).append(")")
                    if (!p.reason.isNullOrBlank()) append(": ").append(p.reason)
                    append('\n')
                }
            }.trim()
        }

        val derivedError = lastVerbatimError.ifBlank {
            recentPatches.firstOrNull { !it.syntaxOk }?.let { bad ->
                "Last patch on ${bad.filePath} (${bad.newHash.take(8)}) failed syntax validation; inspect affected lines and patch immediately."
            }.orEmpty()
        }

        val entryFile = projectFiles.firstOrNull {
            val lower = it.path.lowercase()
            lower.endsWith("index.html") || lower.endsWith("main.html") || lower.endsWith("main.kt") || lower.endsWith("app.tsx")
        }?.path ?: focusEntity?.path ?: projectFiles.firstOrNull()?.path
        val projectAnchor = if (projectFiles.isNotEmpty()) {
            buildString {
                append("Project: ").append(projectId)
                    .append(" | Files: ").append(projectFiles.size)
                if (!entryFile.isNullOrBlank()) append(" | Entry: ").append(entryFile)
                append('\n')
                append("Canonical paths: ")
                append(projectFiles.take(16).joinToString(", ") { it.path })
                if (projectFiles.size > 16) append(" (+${projectFiles.size - 16} more)")
                append("\nAnti-drift rule: Preserve existing files, IDs, function names, visual style, and already-working features. Make surgical edits for the user's request instead of rewriting unrelated code or changing architecture unless explicitly asked.")
            }
        } else ""

        ActiveMemorySlice(
            projectId = projectId,
            constitution = constitution,
            memoryIndex = memoryIndex,
            repoMap = repoMap,
            activeFilesXml = activeFilesXml,
            lastError = derivedError,
            recentActions = recentActions,
            activeFilePath = focusEntity?.path,
            activeFileHash = focusEntity?.contentHash,
            projectAnchor = projectAnchor
        )
    }

    private fun renderActiveFileXml(
        file: FileCacheEntity,
        focusKeywords: Set<String>,
        recentPatches: List<PatchRecordEntity>,
        compactSecondary: Boolean = false,
        profile: com.example.ai.ModelExecutionProfile? = null
    ): String {
        val lines = file.content.lines()
        val smallLinesLimit = if (compactSecondary) {
            profile?.secondaryFileSmallLineThreshold ?: 45
        } else {
            profile?.focusFileSmallLineThreshold ?: 120
        }
        val smallCharLimit = if (compactSecondary) {
            smallLinesLimit * 42
        } else {
            smallLinesLimit * 45
        }
        val isSmall = lines.size <= smallLinesLimit && file.content.length <= smallCharLimit
        val roleAttr = if (compactSecondary) " role=\"matched_module\"" else ""
        return buildString {
            append("<file path=\"").append(file.path)
                .append("\" hash=\"").append(file.contentHash)
                .append("\" lines=\"").append(file.lineCount)
                .append("\" last_modified=\"").append(file.lastModifiedAt).append("\"").append(roleAttr).append(">\n")
            if (isSmall) {
                lines.forEachIndexed { idx, line ->
                    append(idx + 1).append(" | ").append(line).append('\n')
                }
            } else {
                // Find the most relevant symbol/range from structure summary instead of dumping 1,500 lines
                val summary = RepoMapBuilder.fromStructureJson(file.structureSummary)
                    ?: RepoMapBuilder.extractStructure(file.path, file.content)
                val matchedSymbol = summary.symbols
                    .filter { sym ->
                        val hay = "${sym.name} ${sym.signature}".lowercase()
                        focusKeywords.any { kw -> hay.contains(kw) }
                    }
                    .maxByOrNull { sym ->
                        val hay = "${sym.name} ${sym.signature}".lowercase()
                        focusKeywords.count { kw -> hay.contains(kw) } * 10 + sym.referenceCount
                    }

                val maxSliceSpan = if (compactSecondary) {
                    profile?.secondarySliceMaxLines ?: 38
                } else {
                    profile?.focusSliceMaxLines ?: 75
                }
                val minSliceSpan = if (compactSecondary) 20 else 35
                if (matchedSymbol != null) {
                    val s = (matchedSymbol.startLine - 3).coerceIn(1, lines.size)
                    val e = maxOf(matchedSymbol.endLine + 3, s + minSliceSpan).coerceIn(s, minOf(lines.size, s + maxSliceSpan))
                    append("[Relevant slice for '${matchedSymbol.name}' (L$s–$e of ${lines.size}); call read_file(path=\"${file.path}\", start_line=..., end_line=...) or symbol=... for other sections]:\n")
                    for (ln in s..e) {
                        append(ln).append(" | ").append(lines[ln - 1]).append('\n')
                    }
                } else {
                    val headEnd = minOf(lines.size, if (compactSecondary) 22 else 30)
                    append("[Opening lines 1–$headEnd of ${lines.size}; use repo_map above + read_file(path=\"${file.path}\", start_line=..., end_line=...) before patching]:\n")
                    for (ln in 1..headEnd) {
                        append(ln).append(" | ").append(lines[ln - 1]).append('\n')
                    }
                }

                if (!compactSecondary) {
                    val latestPatch = recentPatches.firstOrNull { it.filePath == file.path }
                    if (latestPatch != null && latestPatch.unifiedDiff.isNotBlank()) {
                        append("\n[Latest applied diff (${latestPatch.oldHash.take(8)}->${latestPatch.newHash.take(8)})]:\n")
                        append(latestPatch.unifiedDiff.take(1_200)).append('\n')
                    }
                }
            }
            append("</file>")
        }
    }
}
