package com.example.engine

import com.example.data.local.AioDatabase
import com.example.data.local.CreationCheckpointEntity
import com.example.data.local.DevFileEntity
import com.example.data.local.PatchRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class PatchHunk(
    val contextBefore: List<String> = emptyList(),
    val oldLines: List<String>,
    val newLines: List<String>,
    val contextAfter: List<String> = emptyList()
)

data class PatchOutcome(
    val success: Boolean,
    val status: String, // applied | applied_with_syntax_error | dry_run | no_op | error
    val errorCode: String? = null, // not_found | ambiguous | stale_hash | invalid_input
    val filePath: String,
    val oldHash: String = "",
    val newHash: String = "",
    val unifiedDiff: String = "",
    val syntaxOk: Boolean = true,
    val syntaxErrors: List<String> = emptyList(),
    val message: String = "",
    val updatedContent: String = ""
) {
    fun toModelText(): String = buildString {
        if (!success) {
            append("[PATCH_").append(if (status == "rolled_back") "ROLLED_BACK" else "ERROR")
                .append(" code=").append(errorCode ?: "error")
                .append(" file=\"").append(filePath).append("\"")
            if (newHash.isNotBlank()) append(" current_hash=").append(newHash)
            append("]: ").append(message)
            if (!syntaxOk && syntaxErrors.isNotEmpty()) {
                append("\nPOST-PATCH SYNTAX ERRORS (fix immediately with apply_patch):\n")
                syntaxErrors.forEach { append("- ").append(it).append('\n') }
            }
            if (unifiedDiff.isNotBlank()) {
                append("\nRecent diff since your hash:\n```diff\n").append(unifiedDiff).append("\n```")
            }
            return@buildString
        }
        append("[PATCH_").append(status.uppercase())
            .append(" file=\"").append(filePath).append("\"")
            .append(" old_hash=").append(oldHash.take(12))
            .append(" new_hash=").append(newHash.take(12))
            .append(" syntax_ok=").append(syntaxOk)
            .append("]: ").append(message)
        if (!syntaxOk && syntaxErrors.isNotEmpty()) {
            append("\nPOST-PATCH SYNTAX ERRORS (fix immediately with apply_patch):\n")
            syntaxErrors.forEach { append("- ").append(it).append('\n') }
        }
        if (unifiedDiff.isNotBlank()) {
            append("\n```diff\n").append(unifiedDiff).append("\n```")
        }
    }
}

/**
 * Ticket M3: Atomic Incremental Patch Engine.
 * Enforces exact/unique string matching, optimistic concurrency via `expected_hash`, edit
 * deduplication, mandatory pre-commit syntax verification (rolls back on failure instead of leaving
 * broken syntax on disk), VFS `.history/` snapshots, and PatchRecordEntity journaling.
 */
class AioPatchEngine(
    private val db: AioDatabase,
    private val fileCache: ProjectFileCacheRepository,
    private val memoryBank: ProjectMemoryBank? = null,
    private val vfs: AioSandboxVfs? = null
) {
    private val lineOnlyRegex = Regex("""^\s*(?:L?\d+\s*[-–:,]\s*L?\d+|line\s+\d+(?:\s+to\s+\d+)?)\s*$""", RegexOption.IGNORE_CASE)

    suspend fun applyPatch(
        projectId: String,
        filePath: String,
        oldString: String,
        newString: String,
        replaceAll: Boolean = false,
        expectedHash: String? = null,
        reason: String? = null,
        allowIdentityChange: Boolean = false,
        allowContractDrop: Boolean = false
    ): PatchOutcome = withContext(Dispatchers.IO) {
        val normOld = ProjectFileCacheRepository.normalizeNewlines(oldString)
        val normNew = ProjectFileCacheRepository.normalizeNewlines(newString)

        if (normOld.isBlank()) {
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "invalid_input",
                filePath = filePath,
                message = "old_string must not be blank. Provide the exact existing code snippet to replace."
            )
        }
        if (lineOnlyRegex.matches(normOld.trim())) {
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "invalid_input",
                filePath = filePath,
                message = "Line-number-only edits are rejected. Supply exact old_string text."
            )
        }

        val current = fileCache.getCached(projectId, filePath)
            ?: return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "not_found",
                filePath = filePath,
                message = "File \"$filePath\" not found in project cache. Check get_repo_map or creations_list."
            )

        // Optimistic concurrency check
        if (!expectedHash.isNullOrBlank()) {
            val exp = expectedHash.trim()
            val matches = current.contentHash.equals(exp, ignoreCase = true) ||
                (exp.length >= 8 && current.contentHash.startsWith(exp, ignoreCase = true))
            if (!matches) {
                val priorPatch = db.patchJournalDao().findByFileAndOldHash(current.path, exp)
                    ?: db.patchJournalDao().listRecentForFile(current.path, 1).firstOrNull()
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "stale_hash",
                    filePath = current.path,
                    oldHash = exp,
                    newHash = current.contentHash,
                    unifiedDiff = priorPatch?.unifiedDiff.orEmpty(),
                    message = "409_STALE_HASH (stale_hash): expected $exp but current hash is ${current.contentHash}. Call read_file/read_region(path=\"${current.path}\", known_hash=\"$exp\") before retrying."
                )
            }
        }

        val content = current.content
        val matchPositions = findAllOccurrences(content, normOld)
        var usedWhitespaceFallback = false
        val updatedContent = if (matchPositions.isNotEmpty()) {
            if (matchPositions.size > 1 && !replaceAll) {
                val lineNums = matchPositions.map { pos ->
                    content.substring(0, pos).count { it == '\n' } + 1
                }
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "ambiguous",
                    filePath = current.path,
                    newHash = current.contentHash,
                    message = "ambiguous: old_string matched ${matchPositions.size} locations (lines ${lineNums.joinToString(", ")}). Include more surrounding context lines to make old_string unique, or pass replace_all=true."
                )
            }
            if (replaceAll) {
                content.replace(normOld, normNew)
            } else {
                val idx = matchPositions.first()
                buildString(content.length + normNew.length) {
                    append(content, 0, idx)
                    append(normNew)
                    append(content, idx + normOld.length, content.length)
                }
            }
        } else if (!replaceAll) {
            val wsMatches = findWhitespaceTolerantLineMatches(content, normOld)
            when {
                wsMatches.isEmpty() -> {
                    val hint = findBestLineHint(content, normOld)
                    return@withContext PatchOutcome(
                        success = false,
                        status = "error",
                        errorCode = "not_found",
                        filePath = current.path,
                        newHash = current.contentHash,
                        message = "not_found: exact old_string did not match in \"${current.path}\".$hint Request read_file with a bounded line range and retry."
                    )
                }
                wsMatches.size > 1 -> {
                    val lineNums = wsMatches.map { it.first + 1 }
                    return@withContext PatchOutcome(
                        success = false,
                        status = "error",
                        errorCode = "ambiguous",
                        filePath = current.path,
                        newHash = current.contentHash,
                        message = "ambiguous: whitespace-normalized old_string matched ${wsMatches.size} locations (lines ${lineNums.joinToString(", ")}). Include more surrounding context lines."
                    )
                }
                else -> {
                    usedWhitespaceFallback = true
                    val (startLineIdx, endLineExclusive) = wsMatches.first()
                    replaceLineSpanPreservingNewlines(content, startLineIdx, endLineExclusive, normNew)
                }
            }
        } else {
            val hint = findBestLineHint(content, normOld)
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "not_found",
                filePath = current.path,
                newHash = current.contentHash,
                message = "not_found: exact old_string did not match in \"${current.path}\".$hint Request read_file with a bounded line range and retry."
            )
        }

        // Deduplicate equivalent / no-op edits
        val newHash = ProjectFileCacheRepository.sha256Hex(updatedContent)
        if (newHash == current.contentHash || updatedContent == content) {
            return@withContext PatchOutcome(
                success = true,
                status = "no_op",
                filePath = current.path,
                oldHash = current.contentHash,
                newHash = current.contentHash,
                message = "Equivalent edit already applied (no-op); content hash unchanged (${current.contentHash.take(12)})."
            )
        }

        if (!allowContractDrop) {
            AioIndexEngine.validateFeatureContract(content, updatedContent)?.let { contractErr ->
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "feature_contract_violation",
                    filePath = current.path,
                    oldHash = current.contentHash,
                    newHash = current.contentHash,
                    message = contractErr
                )
            }
        }
        AioIndexEngine.validateIdentityLock(content, updatedContent, allowIdentityChange = allowIdentityChange)?.let { idErr ->
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "identity_locked",
                filePath = current.path,
                oldHash = current.contentHash,
                newHash = current.contentHash,
                message = idErr
            )
        }

        commitPostPatch(
            projectId = projectId,
            filePath = current.path,
            oldContent = content,
            oldHash = current.contentHash,
            newContent = updatedContent,
            newHash = newHash,
            oldSnippet = normOld,
            newSnippet = normNew,
            reason = if (usedWhitespaceFallback && !reason.isNullOrBlank()) {
                "$reason [indent-normalized]"
            } else {
                reason ?: if (usedWhitespaceFallback) "apply_patch [indent-normalized]" else null
            }
        )
    }

    suspend fun patchSymbol(
        projectId: String,
        filePath: String,
        symbolName: String,
        oldString: String = "",
        newString: String,
        expectedHash: String? = null,
        reason: String? = null,
        allowIdentityChange: Boolean = false,
        allowContractDrop: Boolean = false
    ): PatchOutcome = withContext(Dispatchers.IO) {
        val current = fileCache.getCached(projectId, filePath)
            ?: return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "not_found",
                filePath = filePath,
                message = "File \"$filePath\" not found in project cache."
            )

        if (!expectedHash.isNullOrBlank()) {
            val exp = expectedHash.trim()
            val matches = current.contentHash.equals(exp, ignoreCase = true) ||
                (exp.length >= 8 && current.contentHash.startsWith(exp, ignoreCase = true))
            if (!matches) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "stale_hash",
                    filePath = current.path,
                    oldHash = exp,
                    newHash = current.contentHash,
                    message = "409_STALE_HASH (stale_hash): expected $exp but current hash is ${current.contentHash}."
                )
            }
        }

        val indexDoc = AioIndexEngine.loadIndexForFile(db, projectId, current.path, current.content)
        val matchedEntry = indexDoc?.entries?.firstOrNull {
            it.name.equals(symbolName, ignoreCase = true) ||
                it.id.equals(symbolName, ignoreCase = true)
        } ?: indexDoc?.entries?.firstOrNull {
            it.name.contains(symbolName, ignoreCase = true)
        }

        val range = if (matchedEntry != null) {
            matchedEntry.startLine..matchedEntry.endLine
        } else {
            RepoMapBuilder.findSymbolRange(current.content, symbolName, current.path)
        }

        if (range == null) {
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "not_found",
                filePath = current.path,
                newHash = current.contentHash,
                message = "Symbol \"$symbolName\" not found in AIO_INDEX v2 or AST for ${current.path}."
            )
        }

        patchRegion(
            projectId = projectId,
            filePath = current.path,
            startLine = range.first,
            endLine = range.last,
            oldString = oldString,
            newString = newString,
            expectedHash = expectedHash,
            reason = reason ?: "patch_symbol:$symbolName",
            allowIdentityChange = allowIdentityChange,
            allowContractDrop = allowContractDrop
        )
    }

    suspend fun patchRegion(
        projectId: String,
        filePath: String,
        startLine: Int,
        endLine: Int,
        oldString: String = "",
        newString: String,
        expectedHash: String? = null,
        reason: String? = null,
        allowIdentityChange: Boolean = false,
        allowContractDrop: Boolean = false
    ): PatchOutcome = withContext(Dispatchers.IO) {
        val current = fileCache.getCached(projectId, filePath)
            ?: return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "not_found",
                filePath = filePath,
                message = "File \"$filePath\" not found in project cache."
            )

        if (!expectedHash.isNullOrBlank()) {
            val exp = expectedHash.trim()
            val matches = current.contentHash.equals(exp, ignoreCase = true) ||
                (exp.length >= 8 && current.contentHash.startsWith(exp, ignoreCase = true))
            if (!matches) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "stale_hash",
                    filePath = current.path,
                    oldHash = exp,
                    newHash = current.contentHash,
                    message = "409_STALE_HASH (stale_hash): expected $exp but current hash is ${current.contentHash}."
                )
            }
        }

        val lines = current.content.lines()
        val totalLines = lines.size.coerceAtLeast(1)
        val s = startLine.coerceIn(1, totalLines)
        val e = endLine.coerceIn(s, totalLines)
        val regionSlice = lines.subList(s - 1, e).joinToString("\n")
        val normOld = ProjectFileCacheRepository.normalizeNewlines(oldString)
        val normNew = ProjectFileCacheRepository.normalizeNewlines(newString)

        val replacedRegion = if (normOld.isBlank()) {
            normNew
        } else {
            val hits = findAllOccurrences(regionSlice, normOld)
            if (hits.isNotEmpty()) {
                if (hits.size > 1) {
                    return@withContext PatchOutcome(
                        success = false,
                        status = "error",
                        errorCode = "ambiguous",
                        filePath = current.path,
                        newHash = current.contentHash,
                        message = "ambiguous: old_string matched ${hits.size} locations inside region L$s-L$e."
                    )
                }
                val idx = hits.first()
                buildString {
                    append(regionSlice, 0, idx)
                    append(normNew)
                    append(regionSlice, idx + normOld.length, regionSlice.length)
                }
            } else {
                val wsHits = findWhitespaceTolerantLineMatches(regionSlice, normOld)
                if (wsHits.isEmpty()) {
                    return@withContext PatchOutcome(
                        success = false,
                        status = "error",
                        errorCode = "not_found",
                        filePath = current.path,
                        newHash = current.contentHash,
                        message = "not_found: old_string did not match inside region L$s-L$e of ${current.path}."
                    )
                }
                if (wsHits.size > 1) {
                    return@withContext PatchOutcome(
                        success = false,
                        status = "error",
                        errorCode = "ambiguous",
                        filePath = current.path,
                        newHash = current.contentHash,
                        message = "ambiguous: whitespace-normalized old_string matched ${wsHits.size} locations inside region L$s-L$e."
                    )
                }
                val (wsStart, wsEnd) = wsHits.first()
                replaceLineSpanPreservingNewlines(regionSlice, wsStart, wsEnd, normNew)
            }
        }

        val prefix = if (s > 1) lines.subList(0, s - 1).joinToString("\n") + "\n" else ""
        val suffix = if (e < totalLines) "\n" + lines.subList(e, totalLines).joinToString("\n") else ""
        val updatedContent = prefix + replacedRegion + suffix

        if (!allowContractDrop) {
            AioIndexEngine.validateFeatureContract(current.content, updatedContent)?.let { contractErr ->
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "feature_contract_violation",
                    filePath = current.path,
                    oldHash = current.contentHash,
                    newHash = current.contentHash,
                    message = contractErr
                )
            }
        }
        AioIndexEngine.validateIdentityLock(current.content, updatedContent, allowIdentityChange = allowIdentityChange)?.let { idErr ->
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "identity_locked",
                filePath = current.path,
                oldHash = current.contentHash,
                newHash = current.contentHash,
                message = idErr
            )
        }

        val newHash = ProjectFileCacheRepository.sha256Hex(updatedContent)
        if (newHash == current.contentHash || updatedContent == current.content) {
            return@withContext PatchOutcome(
                success = true,
                status = "no_op",
                filePath = current.path,
                oldHash = current.contentHash,
                newHash = current.contentHash,
                message = "Region L$s-L$e unchanged (no-op)."
            )
        }

        commitPostPatch(
            projectId = projectId,
            filePath = current.path,
            oldContent = current.content,
            oldHash = current.contentHash,
            newContent = updatedContent,
            newHash = newHash,
            oldSnippet = if (normOld.isNotBlank()) normOld else regionSlice,
            newSnippet = normNew,
            reason = reason ?: "patch_region:L$s-$e"
        )
    }

    suspend fun applyPatchHunks(
        projectId: String,
        filePath: String,
        hunks: List<PatchHunk>,
        expectedHash: String? = null,
        dryRun: Boolean = false,
        reason: String? = null
    ): PatchOutcome = withContext(Dispatchers.IO) {
        if (hunks.isEmpty()) {
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "invalid_input",
                filePath = filePath,
                message = "hunks array must contain at least one hunk."
            )
        }

        val current = fileCache.getCached(projectId, filePath)
            ?: return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "not_found",
                filePath = filePath,
                message = "File \"$filePath\" not found in project cache."
            )

        if (!expectedHash.isNullOrBlank()) {
            val exp = expectedHash.trim()
            val matches = current.contentHash.equals(exp, ignoreCase = true) ||
                (exp.length >= 8 && current.contentHash.startsWith(exp, ignoreCase = true))
            if (!matches) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "stale_hash",
                    filePath = current.path,
                    oldHash = exp,
                    newHash = current.contentHash,
                    message = "stale_hash: expected $exp but current hash is ${current.contentHash}."
                )
            }
        }

        val lines = current.content.lines().toMutableList()
        for ((hunkIdx, hunk) in hunks.withIndex()) {
            if (hunk.oldLines.isEmpty() && hunk.contextBefore.isEmpty() && hunk.contextAfter.isEmpty()) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "invalid_input",
                    filePath = current.path,
                    newHash = current.contentHash,
                    message = "Hunk #${hunkIdx + 1} has empty old_lines and empty context; cannot anchor blindly."
                )
            }

            val pattern = hunk.contextBefore + hunk.oldLines + hunk.contextAfter
            var hits = findLineSublistMatches(lines, pattern)
            var matchedStartOffset = hunk.contextBefore.size
            if (hits.isEmpty() && hunk.oldLines.isNotEmpty() && (hunk.contextBefore.isNotEmpty() || hunk.contextAfter.isNotEmpty())) {
                // Retry matching oldLines directly if context drifted slightly, provided oldLines is unique
                hits = findLineSublistMatches(lines, hunk.oldLines)
                matchedStartOffset = 0
            }
            if (hits.isEmpty()) {
                // Unique trimmed-line fallback when weaker models drift indentation or trailing spaces
                hits = findLineSublistMatchesTrimmed(lines, pattern)
                matchedStartOffset = hunk.contextBefore.size
            }
            if (hits.isEmpty() && hunk.oldLines.isNotEmpty() && (hunk.contextBefore.isNotEmpty() || hunk.contextAfter.isNotEmpty())) {
                hits = findLineSublistMatchesTrimmed(lines, hunk.oldLines)
                matchedStartOffset = 0
            }

            if (hits.isEmpty()) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "not_found",
                    filePath = current.path,
                    newHash = current.contentHash,
                    message = "not_found: Hunk #${hunkIdx + 1} failed to match in \"${current.path}\"."
                )
            }
            if (hits.size > 1) {
                val humanLines = hits.map { it + 1 }.joinToString(", ")
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "ambiguous",
                    filePath = current.path,
                    newHash = current.contentHash,
                    message = "ambiguous: Hunk #${hunkIdx + 1} matched ${hits.size} locations (lines $humanLines). Add more context_before/context_after lines."
                )
            }

            val replaceStart = hits.first() + matchedStartOffset
            val replaceEndExclusive = replaceStart + hunk.oldLines.size
            val updated = mutableListOf<String>()
            updated.addAll(lines.subList(0, replaceStart))
            updated.addAll(hunk.newLines)
            updated.addAll(lines.subList(replaceEndExclusive, lines.size))
            lines.clear()
            lines.addAll(updated)
        }

        val updatedContent = lines.joinToString("\n")
        val newHash = ProjectFileCacheRepository.sha256Hex(updatedContent)
        val diff = ProjectFileCacheRepository.computeUnifiedDiff(current.path, current.content, updatedContent)
        val syntaxErrors = validateSyntax(current.path, updatedContent)

        if (dryRun) {
            return@withContext PatchOutcome(
                success = true,
                status = "dry_run",
                filePath = current.path,
                oldHash = current.contentHash,
                newHash = newHash,
                unifiedDiff = diff,
                syntaxOk = syntaxErrors.isEmpty(),
                syntaxErrors = syntaxErrors,
                message = "Dry run succeeded (${hunks.size} hunk(s), syntaxOk=${syntaxErrors.isEmpty()}).",
                updatedContent = updatedContent
            )
        }

        if (newHash == current.contentHash) {
            return@withContext PatchOutcome(
                success = true,
                status = "no_op",
                filePath = current.path,
                oldHash = current.contentHash,
                newHash = current.contentHash,
                message = "Equivalent multi-hunk edit already applied (no-op)."
            )
        }

        commitPostPatch(
            projectId = projectId,
            filePath = current.path,
            oldContent = current.content,
            oldHash = current.contentHash,
            newContent = updatedContent,
            newHash = newHash,
            oldSnippet = hunks.joinToString("\n---\n") { it.oldLines.joinToString("\n") },
            newSnippet = hunks.joinToString("\n---\n") { it.newLines.joinToString("\n") },
            reason = reason ?: "Multi-hunk patch (${hunks.size} hunks)"
        )
    }

    suspend fun writeFile(
        projectId: String,
        filePath: String,
        newContent: String,
        expectedHash: String? = null,
        rewriteReason: String? = null
    ): PatchOutcome = withContext(Dispatchers.IO) {
        val normNew = ProjectFileCacheRepository.normalizeNewlines(newContent)
        val current = fileCache.getCached(projectId, filePath)
        if (current != null && !expectedHash.isNullOrBlank()) {
            val exp = expectedHash.trim()
            val matches = current.contentHash.equals(exp, ignoreCase = true) ||
                (exp.length >= 8 && current.contentHash.startsWith(exp, ignoreCase = true))
            if (!matches) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "stale_hash",
                    filePath = current.path,
                    oldHash = exp,
                    newHash = current.contentHash,
                    message = "409_STALE_HASH (stale_hash): expected $exp but current hash is ${current.contentHash}."
                )
            }
        }
        val targetPath = current?.path ?: filePath.trim().ifBlank { "creations/app.html" }
        val existingContent = current?.content.orEmpty()
        if (existingContent.length > 400 && normNew != existingContent) {
            val diffRatio = kotlin.math.abs(normNew.length - existingContent.length).toDouble() / existingContent.length.toDouble()
            val commonLines = existingContent.lines().toSet().intersect(normNew.lines().toSet()).size
            val totalLines = existingContent.lines().size.coerceAtLeast(1)
            val replacedFraction = 1.0 - (commonLines.toDouble() / totalLines.toDouble())
            if ((replacedFraction > 0.45 || diffRatio > 0.45) && rewriteReason.isNullOrBlank()) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "rewrite_guard",
                    filePath = targetPath,
                    oldHash = current?.contentHash.orEmpty(),
                    newHash = current?.contentHash.orEmpty(),
                    message = "Full overwrite guard: replacing >45% of \"$targetPath\" requires rewrite_reason (`--rewrite \"<reason>\"`). Use apply_patch or patch_symbol for surgical edits."
                )
            }
        }
        val newHash = ProjectFileCacheRepository.sha256Hex(normNew)
        if (current != null && newHash == current.contentHash) {
            return@withContext PatchOutcome(
                success = true,
                status = "no_op",
                filePath = targetPath,
                oldHash = current.contentHash,
                newHash = current.contentHash,
                message = "File unchanged (no-op)."
            )
        }
        commitPostPatch(
            projectId = projectId,
            filePath = targetPath,
            oldContent = existingContent,
            oldHash = current?.contentHash.orEmpty(),
            newContent = normNew,
            newHash = newHash,
            oldSnippet = existingContent.take(800),
            newSnippet = normNew.take(800),
            reason = rewriteReason?.takeIf { it.isNotBlank() } ?: "write_file:$targetPath"
        )
    }

    suspend fun rollbackFile(
        projectId: String,
        snapshotId: String = "latest"
    ): PatchOutcome = withContext(Dispatchers.IO) {
        val snap = vfs?.readSnapshotContent(projectId, snapshotId)
            ?: return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "not_found",
                filePath = "",
                message = "No snapshot found matching '$snapshotId' in .history/."
            )
        val (rec, oldContent) = snap
        val current = fileCache.listProjectFiles(projectId).firstOrNull {
            vfs.normalizeToVfsRelativePath(it.path) == rec.relativePath || it.path == rec.relativePath
        }
        val targetPath = current?.path ?: rec.relativePath
        val oldHash = current?.contentHash.orEmpty()
        val newHash = ProjectFileCacheRepository.sha256Hex(oldContent)
        commitPostPatch(
            projectId = projectId,
            filePath = targetPath,
            oldContent = current?.content.orEmpty(),
            oldHash = oldHash,
            newContent = oldContent,
            newHash = newHash,
            oldSnippet = "",
            newSnippet = "",
            reason = "rollback:${rec.id}"
        )
    }

    suspend fun deleteFile(
        projectId: String,
        filePath: String,
        reason: String? = null
    ): PatchOutcome = withContext(Dispatchers.IO) {
        val cleanPath = filePath.trim()
        if (cleanPath.isBlank() || cleanPath.contains("..")) {
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "invalid_path",
                filePath = filePath,
                message = "Refused unsafe or empty delete path: \"$filePath\"."
            )
        }
        val cached = fileCache.getCached(projectId, cleanPath)
        val effectivePath = cached?.path ?: vfs?.normalizeToVfsRelativePath(cleanPath) ?: cleanPath
        if (vfs != null) {
            val vfsOutcome = vfs.deleteFileInVfs(projectId, effectivePath, reason)
            if (!vfsOutcome.success && cached == null) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = vfsOutcome.errorCode ?: "not_found",
                    filePath = effectivePath,
                    message = vfsOutcome.message
                )
            }
            if (!vfsOutcome.success && vfsOutcome.errorCode != "not_found") {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = vfsOutcome.errorCode ?: "delete_failed",
                    filePath = effectivePath,
                    message = vfsOutcome.message
                )
            }
            if (vfsOutcome.errorCode == "not_found" && cached != null && cached.content.isNotEmpty()) {
                runCatching {
                    vfs.snapshotBeforeWrite(
                        projectId = projectId,
                        relativePath = effectivePath,
                        content = cached.content,
                        reason = reason?.takeIf { it.isNotBlank() } ?: "delete_file:$effectivePath"
                    )
                }
            }
        }
        if (cached == null && vfs == null) {
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "not_found",
                filePath = effectivePath,
                message = "File \"$effectivePath\" not found."
            )
        }

        val now = System.currentTimeMillis()
        db.fileCacheDao().deleteByProjectAndPath(projectId, effectivePath)
        if (cleanPath != effectivePath) {
            db.fileCacheDao().deleteByProjectAndPath(projectId, cleanPath)
        }
        val oldHash = cached?.contentHash.orEmpty()
        db.patchJournalDao().insert(
            PatchRecordEntity(
                id = "patch_${UUID.randomUUID().toString().take(10)}",
                projectId = projectId,
                filePath = effectivePath,
                oldHash = oldHash,
                newHash = "",
                oldString = cached?.content?.take(1_000).orEmpty(),
                newString = "",
                unifiedDiff = "",
                reason = reason?.takeIf { it.isNotBlank() }?.take(240) ?: "delete_file:$effectivePath",
                syntaxOk = true,
                createdAt = now
            )
        )
        runCatching {
            val allFiles = db.fileCacheDao().listByProject(projectId)
            val renderedMap = RepoMapBuilder.renderRepoMap(allFiles)
            memoryBank?.saveRepoMapSnapshot(projectId, renderedMap, allFiles.size)
        }
        PatchOutcome(
            success = true,
            status = "deleted",
            filePath = effectivePath,
            oldHash = oldHash,
            newHash = "",
            syntaxOk = true,
            message = "Deleted \"$effectivePath\" atomically (prior content snapshotted to .history/)."
        )
    }

    suspend fun moveFile(
        projectId: String,
        sourcePath: String,
        destPath: String,
        overwrite: Boolean = false,
        reason: String? = null
    ): PatchOutcome = withContext(Dispatchers.IO) {
        val cleanSrc = sourcePath.trim()
        val cleanDst = destPath.trim()
        if (cleanSrc.isBlank() || cleanSrc.contains("..") || cleanDst.isBlank() || cleanDst.contains("..")) {
            return@withContext PatchOutcome(
                success = false,
                status = "error",
                errorCode = "invalid_path",
                filePath = sourcePath,
                message = "Refused unsafe or empty move path (\"$sourcePath\" -> \"$destPath\")."
            )
        }
        val cachedSrc = fileCache.getCached(projectId, cleanSrc)
        val srcEffective = cachedSrc?.path ?: vfs?.normalizeToVfsRelativePath(cleanSrc) ?: cleanSrc
        var movedContent = cachedSrc?.content.orEmpty()
        var dstEffective = vfs?.normalizeToVfsRelativePath(cleanDst) ?: cleanDst

        if (vfs != null) {
            val vfsOutcome = vfs.moveFileInVfs(
                projectId = projectId,
                rawSource = srcEffective,
                rawDest = cleanDst,
                overwrite = overwrite,
                reason = reason
            )
            if (!vfsOutcome.success && (vfsOutcome.errorCode != "not_found" || cachedSrc == null)) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = vfsOutcome.errorCode ?: "move_failed",
                    filePath = srcEffective,
                    message = vfsOutcome.message
                )
            }
            dstEffective = vfsOutcome.relativePath.ifBlank { dstEffective }
            if (vfsOutcome.errorCode == "not_found" && cachedSrc != null) {
                val existingDst = fileCache.getCached(projectId, dstEffective)
                if (existingDst != null && !overwrite) {
                    return@withContext PatchOutcome(
                        success = false,
                        status = "error",
                        errorCode = "already_exists",
                        filePath = dstEffective,
                        message = "Destination \"$dstEffective\" already exists. Pass overwrite=true to replace it."
                    )
                }
                if (cachedSrc.content.isNotEmpty()) {
                    runCatching {
                        vfs.snapshotBeforeWrite(projectId, srcEffective, cachedSrc.content, reason ?: "move_file:$srcEffective->$dstEffective")
                    }
                }
                vfs.syncSourceFileToVfs(projectId, dstEffective, cachedSrc.content, advancePatchCounter = true, advanceRevision = true)
            } else {
                movedContent = vfs.readFileContent(projectId, dstEffective) ?: movedContent
            }
        } else {
            if (cachedSrc == null) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "not_found",
                    filePath = srcEffective,
                    message = "Source file \"$srcEffective\" not found."
                )
            }
            val existingDst = fileCache.getCached(projectId, dstEffective)
            if (existingDst != null && !overwrite) {
                return@withContext PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "already_exists",
                    filePath = dstEffective,
                    message = "Destination \"$dstEffective\" already exists. Pass overwrite=true to replace it."
                )
            }
        }

        val now = System.currentTimeMillis()
        val oldHash = cachedSrc?.contentHash ?: ProjectFileCacheRepository.sha256Hex(movedContent)
        db.fileCacheDao().deleteByProjectAndPath(projectId, srcEffective)
        if (cleanSrc != srcEffective) {
            db.fileCacheDao().deleteByProjectAndPath(projectId, cleanSrc)
        }
        val cachedDest = fileCache.cacheFile(projectId, dstEffective, movedContent, markRead = true, nowMillis = now)
        db.patchJournalDao().insert(
            PatchRecordEntity(
                id = "patch_${UUID.randomUUID().toString().take(10)}",
                projectId = projectId,
                filePath = dstEffective,
                oldHash = oldHash,
                newHash = cachedDest.contentHash,
                oldString = "MOVED_FROM:$srcEffective",
                newString = "MOVED_TO:$dstEffective",
                unifiedDiff = "",
                reason = reason?.takeIf { it.isNotBlank() }?.take(240) ?: "move_file:$srcEffective->$dstEffective",
                syntaxOk = true,
                createdAt = now
            )
        )
        runCatching {
            syncDevFileAndCheckpoint(projectId, dstEffective, movedContent, movedContent, reason ?: "move_file:$srcEffective->$dstEffective", now)
        }
        runCatching {
            val allFiles = db.fileCacheDao().listByProject(projectId)
            val renderedMap = RepoMapBuilder.renderRepoMap(allFiles, focusPath = dstEffective)
            memoryBank?.saveRepoMapSnapshot(projectId, renderedMap, allFiles.size)
        }
        PatchOutcome(
            success = true,
            status = "moved",
            filePath = dstEffective,
            oldHash = oldHash,
            newHash = cachedDest.contentHash,
            syntaxOk = true,
            message = "Moved \"$srcEffective\" -> \"$dstEffective\" cleanly (snapshot preserved in .history/).",
            updatedContent = movedContent
        )
    }

    private suspend fun commitPostPatch(
        projectId: String,
        filePath: String,
        oldContent: String,
        oldHash: String,
        newContent: String,
        newHash: String,
        oldSnippet: String,
        newSnippet: String,
        reason: String?
    ): PatchOutcome {
        val now = System.currentTimeMillis()
        val syntaxErrors = validateSyntax(filePath, newContent)
        val syntaxOk = syntaxErrors.isEmpty()
        val unifiedDiff = ProjectFileCacheRepository.computeUnifiedDiff(filePath, oldContent, newContent)

        // Transactional Atomic Guard: refuse to leave invalid syntax on disk/cache; roll back before committing
        if (!syntaxOk) {
            return PatchOutcome(
                success = false,
                status = "rolled_back",
                errorCode = "syntax_error",
                filePath = filePath,
                oldHash = oldHash,
                newHash = oldHash,
                unifiedDiff = unifiedDiff,
                syntaxOk = false,
                syntaxErrors = syntaxErrors,
                message = "Patch rolled back atomically: post-patch syntax check reported ${syntaxErrors.size} error(s). File remains untouched at ${oldHash.take(12)}.",
                updatedContent = oldContent
            )
        }

        val warnings = mutableListOf<String>()

        // 0. Snapshot prior content to VFS .history/ before overwriting
        if (oldContent.isNotBlank() && vfs != null) {
            try {
                vfs.snapshotBeforeWrite(
                    projectId = projectId,
                    relativePath = filePath,
                    content = oldContent,
                    reason = reason?.take(120) ?: "patch"
                )
            } catch (e: Exception) {
                return PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "snapshot_failed",
                    filePath = filePath,
                    oldHash = oldHash,
                    newHash = oldHash,
                    message = "Aborted write: failed to snapshot prior content to .history/: ${e.message ?: "unknown error"}",
                    updatedContent = oldContent
                )
            }
        }

        // 1. Update FileCacheEntity + sync VFS /work/<slug>/ atomically via temp-stage + index.json
        fileCache.cacheFile(projectId, filePath, newContent, markRead = true, nowMillis = now)
        if (vfs != null) {
            try {
                vfs.syncSourceFileToVfs(
                    projectId = projectId,
                    rawPath = filePath,
                    content = newContent,
                    advancePatchCounter = true,
                    advanceRevision = true
                )
            } catch (e: Exception) {
                if (oldContent.isNotBlank()) {
                    runCatching { fileCache.cacheFile(projectId, filePath, oldContent, markRead = true, nowMillis = now) }
                }
                return PatchOutcome(
                    success = false,
                    status = "error",
                    errorCode = "vfs_sync_failed",
                    filePath = filePath,
                    oldHash = oldHash,
                    newHash = oldHash,
                    message = "Aborted write: VFS disk sync failed and cache was rolled back: ${e.message ?: "unknown error"}",
                    updatedContent = oldContent
                )
            }
        }

        // 2. Append to PatchRecordEntity journal
        db.patchJournalDao().insert(
            PatchRecordEntity(
                id = "patch_${UUID.randomUUID().toString().take(10)}",
                projectId = projectId,
                filePath = filePath,
                oldHash = oldHash,
                newHash = newHash,
                oldString = oldSnippet.take(4_000),
                newString = newSnippet.take(4_000),
                unifiedDiff = unifiedDiff.take(8_000),
                reason = reason?.take(240),
                syntaxOk = true,
                createdAt = now
            )
        )

        // 3. Synchronize canonical DevFileEntity + CreationCheckpointEntity (strictly scoped to projectId)
        try {
            syncDevFileAndCheckpoint(projectId, filePath, oldContent, newContent, reason, now)
        } catch (e: Exception) {
            warnings += "checkpoint_sync: ${e.message ?: "failed"}"
        }

        // 4. Refresh repo_map snapshot & AIO_INDEX v2 cache automatically
        try {
            val allFiles = db.fileCacheDao().listByProject(projectId)
            val renderedMap = RepoMapBuilder.renderRepoMap(allFiles, focusPath = filePath)
            memoryBank?.saveRepoMapSnapshot(projectId, renderedMap, allFiles.size)
        } catch (e: Exception) {
            warnings += "repo_map: ${e.message ?: "failed"}"
        }
        try {
            val prevIndex = AioIndexEngine.loadIndexForFile(db, projectId, filePath, oldContent)
            val updatedIndex = AioIndexEngine.buildIndex(
                filePath = filePath,
                rawContent = newContent,
                existingContract = prevIndex?.featureContract.orEmpty(),
                existingIdentity = prevIndex?.identityLock
            )
            AioIndexEngine.persistIndexToCache(db, projectId, updatedIndex)
        } catch (e: Exception) {
            warnings += "aio_index: ${e.message ?: "failed"}"
        }

        val outcomeStatus = if (warnings.isEmpty()) "applied" else "partial_warning"
        val warningSuffix = if (warnings.isEmpty()) "" else " Warnings: ${warnings.joinToString("; ")}"
        return PatchOutcome(
            success = true,
            status = outcomeStatus,
            filePath = filePath,
            oldHash = oldHash,
            newHash = newHash,
            unifiedDiff = unifiedDiff,
            syntaxOk = true,
            syntaxErrors = emptyList(),
            message = "Patched $filePath cleanly (atomic commit + syntax verified).$warningSuffix",
            updatedContent = newContent
        )
    }

    private suspend fun syncDevFileAndCheckpoint(
        projectId: String,
        filePath: String,
        oldContent: String,
        newContent: String,
        reason: String?,
        nowMillis: Long
    ) {
        val devDao = db.devFileDao()
        val cpDao = db.creationCheckpointDao()
        val allDev = devDao.listAll()
        val matchedDev = if (projectId.isNotBlank()) {
            allDev.firstOrNull { it.projectId == projectId }
                ?: allDev.firstOrNull { it.projectId.isBlank() && it.path.equals(filePath, ignoreCase = true) }
        } else {
            allDev.firstOrNull { it.path.equals(filePath, ignoreCase = true) }
        }
            val allCached = db.fileCacheDao().listByProject(projectId)
            val entryCached = allCached.firstOrNull { it.path.equals("src/index.html", ignoreCase = true) }
                ?: allCached.firstOrNull { it.path.equals("index.html", ignoreCase = true) }
                ?: allCached.firstOrNull { it.path.endsWith("/index.html", ignoreCase = true) }
                ?: allCached.firstOrNull {
                    it.path.endsWith(".html", ignoreCase = true) || it.path.endsWith(".aio", ignoreCase = true)
                }
            val effectiveContent = when {
                filePath.endsWith(".html", ignoreCase = true) || filePath.endsWith(".aio", ignoreCase = true) -> newContent
                entryCached != null -> entryCached.content
                matchedDev != null && (matchedDev.language.equals("html", true) || matchedDev.language.equals("aio", true)) ->
                    matchedDev.content
                else -> newContent
            }
            val effectivePath = when {
                filePath.endsWith(".html", ignoreCase = true) || filePath.endsWith(".aio", ignoreCase = true) -> filePath
                entryCached != null -> entryCached.path
                matchedDev != null -> matchedDev.path
                else -> filePath
            }
            val fileTreeArr = JSONArray().apply {
                allCached.take(64).forEach { fc ->
                    put(
                        JSONObject().apply {
                            put("path", fc.path)
                            put("lang", RepoMapBuilder.inferLanguage(fc.path, fc.content))
                            put("lines", fc.content.lines().size)
                            put("hash", fc.contentHash.take(12))
                        }
                    )
                }
            }
            val lang = RepoMapBuilder.inferLanguage(effectivePath, effectiveContent)
            val targetId = matchedDev?.id ?: "creation_${CreationLibraryHelper.sha256Short(projectId.ifBlank { effectiveContent })}"
            val latestVer = cpDao.latestVersion(targetId)
            val nextVer = (latestVer + 1).coerceAtLeast(1)
            devDao.upsert(
                DevFileEntity(
                    id = targetId,
                    workspaceId = matchedDev?.workspaceId ?: projectId,
                    path = effectivePath,
                    language = lang,
                    content = effectiveContent,
                    updatedAtMillis = nowMillis,
                    isStarred = matchedDev?.isStarred ?: false,
                    isPinned = matchedDev?.isPinned ?: false,
                    approvalState = matchedDev?.approvalState ?: "APPROVED",
                    thumbnailPath = matchedDev?.thumbnailPath.orEmpty(),
                    identityHash = matchedDev?.identityHash.orEmpty(),
                    projectId = matchedDev?.projectId?.ifBlank { projectId } ?: projectId,
                    versionNumber = nextVer,
                    fileTreeJson = fileTreeArr.toString()
                )
            )
            cpDao.insert(
                CreationCheckpointEntity(
                    id = "cp_${UUID.randomUUID().toString().take(10)}",
                    creationId = targetId,
                    versionNumber = nextVer,
                    title = effectivePath.substringAfterLast('/').substringBeforeLast('.'),
                    language = lang,
                    rawSource = effectiveContent,
                    note = reason?.take(80)?.ifBlank { "Incremental patch ($filePath)" } ?: "Incremental patch ($filePath)",
                    createdAtMillis = nowMillis
                )
            )
            cpDao.pruneOldVersions(targetId, keepCount = 12)
    }

    fun validateSyntax(filePath: String, content: String): List<String> {
        val lang = RepoMapBuilder.inferLanguage(filePath, content)
        val errors = mutableListOf<String>()
        when (lang) {
            "aio" -> {
                val res = AioFormat.compile(content)
                res.lint.filter { it.severity == LintSeverity.ERROR }.forEach { errors += it.message }
            }
            "html" -> {
                AioLint.checkHtml(content)
                    .filter { it.severity == LintSeverity.ERROR }
                    .forEach { errors += it.message }
                checkHtmlTagBalance(content)?.let { errors += it }
            }
            "js", "css", "kt", "kts", "java" -> {
                val isKt = lang == "kt" || lang == "kts"
                DuskProjectCompiler.checkCodeDelimiters(filePath, content, isCss = lang == "css", isKotlin = isKt)
                    .filter { it.severity == FindingSeverity.ERROR }
                    .forEach { errors += "L${it.line}: ${it.message}" }
            }
            "json" -> {
                val trimmed = content.trim()
                val ok = runCatching {
                    if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
                }.isSuccess
                if (!ok) errors += "Invalid JSON syntax."
            }
        }
        return errors.distinct()
    }

    private fun checkHtmlTagBalance(html: String): String? {
        val stripped = AioIndexEngine.stripEmbeddedIndex(html)
            .replace(Regex("""<!--[\s\S]*?-->"""), " ")
        val withoutScripts = stripped
            .replace(Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), "<script></script>")
        val withoutStyles = stripped
            .replace(Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), "<style></style>")
        val outerOnly = withoutScripts
            .replace(Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), "<style></style>")
            .replace(Regex("""<textarea\b[^>]*>[\s\S]*?</textarea>""", RegexOption.IGNORE_CASE), "<textarea></textarea>")
        val pairedContainers = listOf("html", "head", "body", "style", "script", "ui", "logic")
        for (tag in pairedContainers) {
            val scanTarget = when (tag) {
                "script" -> withoutStyles
                "style" -> withoutScripts
                else -> outerOnly
            }
            val selfClosing = Regex("""<$tag\b[^>]*/\s*>""", RegexOption.IGNORE_CASE).findAll(scanTarget).count()
            val opens = (Regex("""<$tag\b(?![^>]*\bsrc\s*=)[^>]*>""", RegexOption.IGNORE_CASE).findAll(scanTarget).count() - selfClosing)
                .coerceAtLeast(0)
            val closes = Regex("""</$tag\s*>""", RegexOption.IGNORE_CASE).findAll(scanTarget).count()
            if (opens > closes) {
                return "Unclosed <$tag> tag ($opens opened, $closes closed)."
            }
        }
        return null
    }

    private fun findAllOccurrences(haystack: String, needle: String): List<Int> {
        val positions = mutableListOf<Int>()
        var idx = haystack.indexOf(needle)
        while (idx >= 0) {
            positions += idx
            idx = haystack.indexOf(needle, idx + needle.length.coerceAtLeast(1))
        }
        return positions
    }

    private fun findLineSublistMatches(lines: List<String>, pattern: List<String>): List<Int> {
        if (pattern.isEmpty() || pattern.size > lines.size) return emptyList()
        val matches = mutableListOf<Int>()
        for (i in 0..(lines.size - pattern.size)) {
            var ok = true
            for (j in pattern.indices) {
                if (lines[i + j] != pattern[j]) {
                    ok = false
                    break
                }
            }
            if (ok) matches += i
        }
        return matches
    }

    private fun findLineSublistMatchesTrimmed(lines: List<String>, pattern: List<String>): List<Int> {
        if (pattern.isEmpty() || pattern.size > lines.size) return emptyList()
        val normPattern = pattern.map { it.trim() }
        // Reject trivial all-blank patterns from matching arbitrarily
        if (normPattern.all { it.isEmpty() }) return emptyList()
        val matches = mutableListOf<Int>()
        for (i in 0..(lines.size - normPattern.size)) {
            var ok = true
            for (j in normPattern.indices) {
                if (lines[i + j].trim() != normPattern[j]) {
                    ok = false
                    break
                }
            }
            if (ok) matches += i
        }
        return matches
    }

    /**
     * Whitespace- and indentation-tolerant unique span finder for [needle] inside [content].
     * Returns 0-based inclusive-start / exclusive-end line indices.
     */
    private fun findWhitespaceTolerantLineMatches(content: String, needle: String): List<Pair<Int, Int>> {
        val needleRawLines = needle.lines().let { raw ->
            val firstNonBlank = raw.indexOfFirst { it.isNotBlank() }
            val lastNonBlank = raw.indexOfLast { it.isNotBlank() }
            if (firstNonBlank < 0 || lastNonBlank < firstNonBlank) emptyList()
            else raw.subList(firstNonBlank, lastNonBlank + 1)
        }
        if (needleRawLines.isEmpty()) return emptyList()
        val normNeedle = needleRawLines.map { it.trim().replace(Regex("\\s+"), " ") }
        // Require at least some non-trivial token content (>= 6 non-whitespace chars) to avoid accidental hits
        if (normNeedle.sumOf { it.length } < 6) return emptyList()

        val docLines = content.lines()
        if (normNeedle.size > docLines.size) return emptyList()
        val matches = mutableListOf<Pair<Int, Int>>()
        for (start in 0..(docLines.size - normNeedle.size)) {
            var ok = true
            for (offset in normNeedle.indices) {
                val docNorm = docLines[start + offset].trim().replace(Regex("\\s+"), " ")
                if (docNorm != normNeedle[offset]) {
                    ok = false
                    break
                }
            }
            if (ok) matches += start to (start + normNeedle.size)
        }
        return matches
    }

    private fun replaceLineSpanPreservingNewlines(
        content: String,
        startLineIdx: Int,
        endLineExclusive: Int,
        replacement: String
    ): String {
        val lines = content.lines().toMutableList()
        val repLines = replacement.lines()
        val updated = ArrayList<String>(lines.size - (endLineExclusive - startLineIdx) + repLines.size)
        for (i in 0 until startLineIdx) updated.add(lines[i])
        updated.addAll(repLines)
        for (i in endLineExclusive until lines.size) updated.add(lines[i])
        return updated.joinToString("\n")
    }

    private fun findBestLineHint(content: String, needle: String): String {
        val needleFirst = needle.lines().firstOrNull { it.trim().length >= 6 }?.trim() ?: return ""
        val tokens = needleFirst.split(Regex("\\s+")).filter { it.length >= 3 }.take(4)
        if (tokens.isEmpty()) return ""
        val lines = content.lines()
        val candidateLine = lines.indexOfFirst { line -> tokens.count { line.contains(it, ignoreCase = true) } >= (tokens.size + 1) / 2 }
        return if (candidateLine >= 0) " Closest region appears near line ${candidateLine + 1}." else ""
    }

    companion object {
        fun parseHunksJson(arr: JSONArray?): List<PatchHunk> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        PatchHunk(
                            contextBefore = readStringArray(obj.optJSONArray("context_before")),
                            oldLines = readStringArray(obj.optJSONArray("old_lines")),
                            newLines = readStringArray(obj.optJSONArray("new_lines")),
                            contextAfter = readStringArray(obj.optJSONArray("context_after"))
                        )
                    )
                }
            }
        }

        private fun readStringArray(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    add(arr.optString(i))
                }
            }
        }
    }
}
