package com.example.engine

import com.example.data.local.AioDatabase
import com.example.data.local.CodeIndexCacheEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class AioIndexEntry(
    val id: String,
    val name: String,
    val category: String,
    val startLine: Int,
    val endLine: Int,
    val anchor: String,
    val anchorHash: String,
    val summary: String,
    val dependencies: List<String> = emptyList()
)

data class AioIdentityLock(
    val appName: String = "",
    val packageName: String = "",
    val iconHash: String = "",
    val visualPalette: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("appName", appName)
        put("packageName", packageName)
        put("iconHash", iconHash)
        put("visualPalette", JSONArray(visualPalette))
    }

    companion object {
        fun fromJson(obj: JSONObject?): AioIdentityLock {
            if (obj == null) return AioIdentityLock()
            val pal = obj.optJSONArray("visualPalette")
            val palette = buildList {
                if (pal != null) {
                    for (i in 0 until pal.length()) {
                        pal.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }
            return AioIdentityLock(
                appName = obj.optString("appName").trim(),
                packageName = obj.optString("packageName").trim(),
                iconHash = obj.optString("iconHash").trim(),
                visualPalette = palette
            )
        }
    }
}

data class AioIndexDocument(
    val version: Int = 2,
    val filePath: String,
    val fileHash: String,
    val lineCount: Int,
    val coveragePercent: Int,
    val entries: List<AioIndexEntry>,
    val featureContract: List<String> = emptyList(),
    val identityLock: AioIdentityLock = AioIdentityLock(),
    val generatedAtMillis: Long = System.currentTimeMillis()
) {
    fun toJsonString(pretty: Boolean = true): String {
        val root = JSONObject().apply {
            put("schema", "AIO_INDEX")
            put("version", version)
            put("filePath", filePath)
            put("fileHash", fileHash)
            put("lineCount", lineCount)
            put("coveragePercent", coveragePercent)
            put("generatedAtMillis", generatedAtMillis)
            put("featureContract", JSONArray(featureContract))
            put("identityLock", identityLock.toJson())
            put("entries", JSONArray().apply {
                entries.forEach { e ->
                    put(JSONObject().apply {
                        put("id", e.id)
                        put("name", e.name)
                        put("category", e.category)
                        put("startLine", e.startLine)
                        put("endLine", e.endLine)
                        put("anchor", e.anchor)
                        put("anchorHash", e.anchorHash)
                        put("summary", e.summary)
                        if (e.dependencies.isNotEmpty()) {
                            put("dependencies", JSONArray(e.dependencies))
                        }
                    })
                }
            })
        }
        return if (pretty) root.toString(2) else root.toString()
    }

    companion object {
        fun fromJsonString(raw: String): AioIndexDocument? {
            if (raw.isBlank()) return null
            return runCatching {
                val obj = JSONObject(raw.trim())
                val arr = obj.optJSONArray("entries") ?: JSONArray()
                val entries = buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val depsArr = item.optJSONArray("dependencies")
                        val deps = buildList {
                            if (depsArr != null) {
                                for (j in 0 until depsArr.length()) {
                                    depsArr.optString(j).takeIf { it.isNotBlank() }?.let { add(it) }
                                }
                            }
                        }
                        add(
                            AioIndexEntry(
                                id = item.optString("id").ifBlank { "sym_$i" },
                                name = item.optString("name").ifBlank { "region_$i" },
                                category = item.optString("category"),
                                startLine = item.optInt("startLine", 1).coerceAtLeast(1),
                                endLine = item.optInt("endLine", 1).coerceAtLeast(1),
                                anchor = item.optString("anchor"),
                                anchorHash = item.optString("anchorHash"),
                                summary = item.optString("summary"),
                                dependencies = deps
                            )
                        )
                    }
                }
                val fcArr = obj.optJSONArray("featureContract")
                val contract = buildList {
                    if (fcArr != null) {
                        for (i in 0 until fcArr.length()) {
                            fcArr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }
                AioIndexDocument(
                    version = obj.optInt("version", 2),
                    filePath = obj.optString("filePath"),
                    fileHash = obj.optString("fileHash"),
                    lineCount = obj.optInt("lineCount", 0),
                    coveragePercent = obj.optInt("coveragePercent", 0),
                    entries = entries,
                    featureContract = contract,
                    identityLock = AioIdentityLock.fromJson(obj.optJSONObject("identityLock")),
                    generatedAtMillis = obj.optLong("generatedAtMillis", System.currentTimeMillis())
                )
            }.getOrNull()
        }
    }
}

data class IndexValidationIssue(
    val code: String, // INDEX_MISSING | INDEX_COVERAGE_LOW | CATEGORY_UNKNOWN | INDEX_STALE
    val message: String,
    val detail: String = ""
)

data class IndexValidationReport(
    val valid: Boolean,
    val filePath: String,
    val coveragePercent: Int,
    val entryCount: Int,
    val issues: List<IndexValidationIssue> = emptyList()
) {
    fun toModelText(): String = buildString {
        if (valid) {
            append("[VALIDATE_INDEX VALID path=\"").append(filePath)
                .append("\" coverage=").append(coveragePercent)
                .append("% entries=").append(entryCount).append("]: Index is complete and synchronized.")
        } else {
            append("[VALIDATE_INDEX INVALID path=\"").append(filePath)
                .append("\" coverage=").append(coveragePercent)
                .append("% issues=").append(issues.size).append("]:\n")
            issues.forEach { issue ->
                append("- ").append(issue.code).append(": ").append(issue.message)
                if (issue.detail.isNotBlank()) append(" (").append(issue.detail).append(')')
                append('\n')
            }
        }
    }
}

/**
 * Enforced AIO_INDEX v2 Engine (TRD v22 Tickets 3 & 4).
 *
 * - Builds 100%-coverage symbol/region indexes for HTML, AIO Script, JS, CSS, and Kotlin files.
 * - Embeds `<script type="application/aio-index+json" id="aio-index">...</script>` in HTML/AIO or
 *   persists cleanly in Room `code_index_cache`.
 * - Enforces strict category taxonomy (`app.*`, `ui.*`, `domain.*`, `data.*`, `service.*`,
 *   `bridge.*`, `security.*`, `asset.*`, `test.*`, `config.*`, `docs.*`, `generated.*`, `custom.*`).
 * - Enforces Feature Contract & Identity Lock invariants across targeted patches & repairs.
 */
object AioIndexEngine {

    val VALID_CATEGORY_ROOTS: Set<String> = setOf(
        "app", "ui", "domain", "data", "service", "bridge",
        "security", "asset", "test", "config", "docs", "generated", "custom"
    )

    private val EMBEDDED_INDEX_REGEX = Regex(
        """<script\b[^>]*\bid\s*=\s*["']aio-index["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val EMBEDDED_TYPE_INDEX_REGEX = Regex(
        """<script\b[^>]*\btype\s*=\s*["']application/aio-index\+json["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val TITLE_TAG_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val AIO_TITLE_REGEX = Regex("""^\s*@title\s+(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
    private val INLINE_SVG_REGEX = Regex("""<svg\b[\s\S]*?</svg>""", RegexOption.IGNORE_CASE)
    private val HEX_COLOR_REGEX = Regex("""#[0-9A-Fa-f]{6}\b""")

    fun isValidCategory(category: String): Boolean {
        val clean = category.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return false
        val root = clean.substringBefore('.')
        return root in VALID_CATEGORY_ROOTS && !clean.endsWith('.')
    }

    fun extractEmbeddedIndex(content: String): AioIndexDocument? {
        val m = EMBEDDED_INDEX_REGEX.find(content) ?: EMBEDDED_TYPE_INDEX_REGEX.find(content) ?: return null
        return AioIndexDocument.fromJsonString(m.groupValues[1])
    }

    fun stripEmbeddedIndex(content: String): String {
        var cleaned = EMBEDDED_INDEX_REGEX.replace(content, "")
        cleaned = EMBEDDED_TYPE_INDEX_REGEX.replace(cleaned, "")
        return cleaned
    }

    fun buildIndex(
        filePath: String,
        rawContent: String,
        existingContract: List<String> = emptyList(),
        existingIdentity: AioIdentityLock? = null
    ): AioIndexDocument {
        val normalized = ProjectFileCacheRepository.normalizeNewlines(rawContent)
        val lines = normalized.lines()
        val totalLines = lines.size.coerceAtLeast(1)
        val fileHash = ProjectFileCacheRepository.sha256Hex(normalized)

        val summary = RepoMapBuilder.extractStructure(filePath, normalized)
        val entries = mutableListOf<AioIndexEntry>()

        // Identify the embedded aio-index script range so we label it cleanly as docs.index / config.index
        val indexBlockRange = findEmbeddedIndexLineRange(lines)
        if (indexBlockRange != null) {
            entries += createEntry(
                id = "config_aio_index",
                name = "aio-index",
                category = "config.index",
                startLine = indexBlockRange.first,
                endLine = indexBlockRange.last,
                lines = lines,
                summary = "Embedded AIO_INDEX v2 manifest block"
            )
        }

        // Convert RepoMap symbols into typed AIO_INDEX v2 entries
        summary.symbols.forEachIndexed { i, sym ->
            if (sym.name.equals("aio-index", ignoreCase = true)) return@forEachIndexed
            val s = sym.startLine.coerceIn(1, totalLines)
            val e = sym.endLine.coerceIn(s, totalLines)
            val category = mapSymbolToCategory(sym, lines.subList(s - 1, e).joinToString("\n"))
            entries += createEntry(
                id = "${category.replace('.', '_')}_${sanitizeSymId(sym.name)}_$i",
                name = sym.name,
                category = category,
                startLine = s,
                endLine = e,
                lines = lines,
                summary = "${sym.kind}: ${sym.signature}"
            )
        }

        // Fill every uncovered non-blank line range so coverage reaches 100% deterministically
        val covered = BooleanArray(totalLines + 1)
        entries.forEach { entry ->
            for (ln in entry.startLine.coerceIn(1, totalLines)..entry.endLine.coerceIn(1, totalLines)) {
                covered[ln] = true
            }
        }
        var gapStart = -1
        var gapIndex = 0
        for (ln in 1..totalLines) {
            val isBlankLine = lines[ln - 1].isBlank()
            if (!covered[ln] && !isBlankLine) {
                if (gapStart < 0) gapStart = ln
            } else {
                if (!covered[ln] && isBlankLine) {
                    covered[ln] = true
                }
                if (gapStart > 0) {
                    gapIndex++
                    val gapEnd = ln - 1
                    val snippet = lines.subList(gapStart - 1, gapEnd).joinToString("\n")
                    val gapCat = inferSnippetCategory(filePath, snippet)
                    val gapName = inferRegionName(lines, gapStart, gapEnd, gapIndex)
                    entries += createEntry(
                        id = "region_${gapIndex}_${gapStart}_${gapEnd}",
                        name = gapName,
                        category = gapCat,
                        startLine = gapStart,
                        endLine = gapEnd,
                        lines = lines,
                        summary = "Indexed region L$gapStart-L$gapEnd ($gapCat)"
                    )
                    for (k in gapStart..gapEnd) covered[k] = true
                    gapStart = -1
                }
            }
        }
        if (gapStart > 0) {
            gapIndex++
            val snippet = lines.subList(gapStart - 1, totalLines).joinToString("\n")
            val gapCat = inferSnippetCategory(filePath, snippet)
            val gapName = inferRegionName(lines, gapStart, totalLines, gapIndex)
            entries += createEntry(
                id = "region_${gapIndex}_${gapStart}_${totalLines}",
                name = gapName,
                category = gapCat,
                startLine = gapStart,
                endLine = totalLines,
                lines = lines,
                summary = "Indexed region L$gapStart-L$totalLines ($gapCat)"
            )
            for (k in gapStart..totalLines) covered[k] = true
        }

        val sortedEntries = entries.sortedWith(compareBy<AioIndexEntry> { it.startLine }.thenBy { it.endLine })
        val coverage = computeLineCoveragePercent(totalLines, lines, sortedEntries)

        val inferredContract = (existingContract + extractFeatureTokens(normalized, summary.symbols))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(32)

        val identity = existingIdentity?.takeIf {
            it.appName.isNotBlank() || it.iconHash.isNotBlank()
        } ?: extractIdentityLock(normalized)

        return AioIndexDocument(
            version = 2,
            filePath = filePath,
            fileHash = fileHash,
            lineCount = totalLines,
            coveragePercent = coverage,
            entries = sortedEntries,
            featureContract = inferredContract,
            identityLock = identity,
            generatedAtMillis = System.currentTimeMillis()
        )
    }

    fun embedIndexInSource(filePath: String, rawContent: String, doc: AioIndexDocument): String {
        val normalized = ProjectFileCacheRepository.normalizeNewlines(rawContent)
        val lang = RepoMapBuilder.inferLanguage(filePath, normalized)
        if (lang != "html" && lang != "aio") {
            return normalized
        }

        // Place embedded AIO_INDEX v2 manifest at the end of the source (outside <body> / symbol
        // regions) so symbol anchorHashes never depend on manifest metadata.
        val stripped = stripEmbeddedIndex(normalized).trimEnd()
        var currentText = "$stripped\n<script type=\"application/aio-index+json\" id=\"aio-index\">\n${doc.toJsonString(pretty = true)}\n</script>\n"

        // Recompute in 2 fixed-point passes so config_aio_index line bounds + coveragePercent match 100%
        repeat(2) {
            val finalDoc = buildIndex(
                filePath = filePath,
                rawContent = currentText,
                existingContract = doc.featureContract,
                existingIdentity = doc.identityLock
            )
            val finalTag = "<script type=\"application/aio-index+json\" id=\"aio-index\">\n${finalDoc.toJsonString(pretty = true)}\n</script>"
            currentText = "$stripped\n$finalTag\n"
        }
        return currentText
    }

    fun validateIndex(
        filePath: String,
        rawContent: String,
        cachedDoc: AioIndexDocument? = null
    ): IndexValidationReport {
        val normalized = ProjectFileCacheRepository.normalizeNewlines(rawContent)
        val lines = normalized.lines()
        val totalLines = lines.size.coerceAtLeast(1)
        val currentHash = ProjectFileCacheRepository.sha256Hex(normalized)

        val embedded = extractEmbeddedIndex(normalized)
        val doc = embedded ?: cachedDoc
        if (doc == null) {
            return IndexValidationReport(
                valid = false,
                filePath = filePath,
                coveragePercent = 0,
                entryCount = 0,
                issues = listOf(
                    IndexValidationIssue(
                        code = "INDEX_MISSING",
                        message = "No AIO_INDEX v2 manifest found in $filePath or code_index_cache. Call bootstrap_index or update_index."
                    )
                )
            )
        }

        val issues = mutableListOf<IndexValidationIssue>()

        // Validate categories
        val unknownCats = doc.entries.filter { !isValidCategory(it.category) }
        if (unknownCats.isNotEmpty()) {
            issues += IndexValidationIssue(
                code = "CATEGORY_UNKNOWN",
                message = "Unsupported AIO_INDEX category prefix: ${unknownCats.joinToString { "${it.name}=${it.category}" }.take(120)}",
                detail = "Allowed roots: ${VALID_CATEGORY_ROOTS.joinToString()}"
            )
        }

        // Validate staleness & bounds
        // If embedded in HTML, embedded doc's own JSON holds the hash computed immediately before replacing the tag,
        // so allow either exact hash match OR content-without-index hash match + line bounds + anchorHashes.
        val strippedCurrentHash = ProjectFileCacheRepository.sha256Hex(stripEmbeddedIndex(normalized))
        val hashStale = doc.fileHash.isNotBlank() &&
            doc.fileHash != currentHash &&
            doc.fileHash != strippedCurrentHash &&
            embedded == null // cached doc from DB must match current hash exactly
        if (hashStale) {
            issues += IndexValidationIssue(
                code = "INDEX_STALE",
                message = "Index hash (${doc.fileHash.take(10)}) does not match file hash (${currentHash.take(10)})."
            )
        }

        val outOfBounds = doc.entries.filter { it.startLine < 1 || it.endLine < it.startLine || it.endLine > totalLines }
        if (outOfBounds.isNotEmpty()) {
            issues += IndexValidationIssue(
                code = "INDEX_STALE",
                message = "${outOfBounds.size} indexed region(s) exceed file bounds (lines=$totalLines)."
            )
        } else {
            val anchorMismatch = doc.entries.firstOrNull { entry ->
                if (entry.anchorHash.isBlank() || entry.category == "config.index") return@firstOrNull false
                val slice = lines.subList(entry.startLine - 1, entry.endLine).joinToString("\n")
                val actualHash = ProjectFileCacheRepository.sha256Hex(slice).take(12)
                actualHash != entry.anchorHash
            }
            if (anchorMismatch != null) {
                issues += IndexValidationIssue(
                    code = "INDEX_STALE",
                    message = "Anchor hash drifted for symbol '${anchorMismatch.name}' at L${anchorMismatch.startLine}-L${anchorMismatch.endLine}."
                )
            }
        }

        // Compute true coverage
        val computedCoverage = computeLineCoveragePercent(totalLines, lines, doc.entries)
        val effectiveCoverage = minOf(computedCoverage, doc.coveragePercent.coerceIn(0, 100))
        if (effectiveCoverage < 100) {
            issues += IndexValidationIssue(
                code = "INDEX_COVERAGE_LOW",
                message = "Index covers only $effectiveCoverage% of lines in $filePath (100% required)."
            )
        }

        return IndexValidationReport(
            valid = issues.isEmpty(),
            filePath = filePath,
            coveragePercent = effectiveCoverage,
            entryCount = doc.entries.size,
            issues = issues
        )
    }

    /**
     * Enforces Feature Contract Lock during repairs/patches: rejects edits that silently drop core
     * declared features or essential interactive widgets without explicit removal approval.
     */
    fun validateFeatureContract(
        oldContent: String,
        newContent: String,
        explicitContract: List<String> = emptyList()
    ): String? {
        val docContract = extractEmbeddedIndex(oldContent)?.featureContract.orEmpty()
        val contract = (explicitContract + docContract).distinct().filter { it.length >= 3 }
        if (contract.isEmpty()) return null

        val normalizedNew = newContent.lowercase(Locale.ROOT)
        val missing = contract.filter { feature ->
            val token = feature.lowercase(Locale.ROOT)
            val altId = "id=\"$token\""
            val altSingle = "id='$token'"
            !normalizedNew.contains(token) && !normalizedNew.contains(altId) && !normalizedNew.contains(altSingle)
        }
        if (missing.isEmpty()) return null
        return "FEATURE_CONTRACT_VIOLATION: Targeted edit dropped required feature(s): ${missing.joinToString(", ")}"
    }

    /**
     * Enforces Identity Lock during repairs: rejects accidental edits that overwrite app title/brand
     * or embedded SVG brand icon hash unless explicitly authorized.
     */
    fun validateIdentityLock(
        oldContent: String,
        newContent: String,
        allowIdentityChange: Boolean = false
    ): String? {
        if (allowIdentityChange) return null
        val oldIdentity = extractEmbeddedIndex(oldContent)?.identityLock?.takeIf {
            it.appName.isNotBlank() || it.iconHash.isNotBlank()
        } ?: extractIdentityLock(oldContent)
        if (oldIdentity.appName.isBlank() && oldIdentity.iconHash.isBlank()) return null

        val newIdentity = extractIdentityLock(newContent)
        if (oldIdentity.appName.isNotBlank() &&
            newIdentity.appName.isNotBlank() &&
            !oldIdentity.appName.equals(newIdentity.appName, ignoreCase = true)
        ) {
            return "IDENTITY_LOCKED: App title changed from '${oldIdentity.appName}' to '${newIdentity.appName}' during repair."
        }
        if (oldIdentity.iconHash.isNotBlank() &&
            newIdentity.iconHash.isNotBlank() &&
            oldIdentity.iconHash != newIdentity.iconHash
        ) {
            return "IDENTITY_LOCKED: Brand SVG icon hash changed (${oldIdentity.iconHash} -> ${newIdentity.iconHash}) during repair."
        }
        return null
    }

    fun extractIdentityLock(content: String): AioIdentityLock {
        val title = AIO_TITLE_REGEX.find(content)?.groupValues?.get(1)?.trim()
            ?: TITLE_TAG_REGEX.find(content)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()
            ?: ""
        val firstBrandSvg = INLINE_SVG_REGEX.find(content)?.value
        val iconHash = firstBrandSvg?.let { ProjectFileCacheRepository.sha256Hex(it).take(12) }.orEmpty()
        val palette = HEX_COLOR_REGEX.findAll(content).map { it.value.uppercase(Locale.ROOT) }.distinct().take(6).toList()
        return AioIdentityLock(
            appName = title,
            iconHash = iconHash,
            visualPalette = palette
        )
    }

    suspend fun persistIndexToCache(
        db: AioDatabase,
        projectId: String,
        doc: AioIndexDocument
    ) = withContext(Dispatchers.IO) {
        db.codeIndexCacheDao().upsert(
            CodeIndexCacheEntity(
                cacheKey = "${projectId}::${doc.filePath}",
                projectId = projectId,
                filePath = doc.filePath,
                fileHash = doc.fileHash,
                indexVersion = doc.version,
                coveragePercent = doc.coveragePercent,
                indexJson = doc.toJsonString(pretty = false),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun loadIndexForFile(
        db: AioDatabase,
        projectId: String,
        filePath: String,
        content: String? = null
    ): AioIndexDocument? = withContext(Dispatchers.IO) {
        if (!content.isNullOrBlank()) {
            extractEmbeddedIndex(content)?.let { return@withContext it }
        }
        val cached = db.codeIndexCacheDao().get(projectId, filePath) ?: return@withContext null
        AioIndexDocument.fromJsonString(cached.indexJson)
    }

    private fun extractFeatureTokens(content: String, symbols: List<RepoSymbol>): List<String> {
        val tokens = mutableListOf<String>()
        symbols.forEach { sym ->
            when (sym.kind) {
                "function", "handler", "class" -> if (sym.name.length >= 4 && !sym.name.startsWith("_")) {
                    tokens += sym.name
                }
                "dom_id" -> {
                    val clean = sym.name.removePrefix("#")
                    if (clean.length >= 4 && clean !in setOf("root", "app", "aio-index")) {
                        tokens += clean
                    }
                }
            }
        }
        return tokens.distinct().take(18)
    }

    private fun mapSymbolToCategory(sym: RepoSymbol, snippet: String): String {
        val lowerName = sym.name.lowercase(Locale.ROOT)
        val lowerSig = sym.signature.lowercase(Locale.ROOT)
        val lowerSnippet = snippet.lowercase(Locale.ROOT)
        return when (sym.kind) {
            "directive" -> when {
                lowerName in setOf("@theme", "@palette", "@orientation") -> "ui.theme"
                else -> "app.meta"
            }
            "css_var" -> "ui.tokens"
            "css_sel" -> if (lowerName.contains("@keyframes")) "ui.animation" else "ui.styles"
            "dom_id" -> "ui.element"
            "section" -> when {
                lowerName in setOf("head", "meta") -> "config.head"
                lowerName in setOf("style") -> "ui.styles"
                lowerName in setOf("script", "logic") -> when {
                    lowerSnippet.contains("aiobridge") || lowerSnippet.contains("aio.") -> "bridge.runtime"
                    else -> "domain.logic"
                }
                lowerName in setOf("ui", "body", "main", "header", "footer", "nav", "section", "dialog") -> "ui.layout"
                else -> "app.shell"
            }
            "state" -> "data.state"
            "handler" -> if (lowerSnippet.contains("aiobridge") || lowerSnippet.contains("aio.")) "bridge.handler" else "ui.handler"
            "class" -> when {
                lowerName.contains("test") -> "test.suite"
                lowerName.contains("auth") || lowerName.contains("security") || lowerName.contains("key") -> "security.module"
                lowerName.contains("audio") || lowerName.contains("synth") || lowerName.contains("render") -> "service.engine"
                lowerName.contains("store") || lowerName.contains("repo") || lowerName.contains("db") -> "data.store"
                else -> "domain.model"
            }
            "function" -> when {
                lowerName.contains("test") || lowerName.contains("assert") -> "test.case"
                lowerName.contains("auth") || lowerName.contains("token") || lowerName.contains("hash") -> "security.guard"
                lowerSnippet.contains("window.aiobridge") || lowerSnippet.contains("aio.") -> "bridge.call"
                lowerName.startsWith("render") || lowerName.startsWith("draw") || lowerName.startsWith("updateui") || lowerSig.contains("ui") -> "ui.render"
                lowerName.contains("save") || lowerName.contains("load") || lowerName.contains("fetch") || lowerName.contains("storage") -> "data.persistence"
                lowerName.contains("play") || lowerName.contains("audio") || lowerName.contains("synth") || lowerName.contains("tick") -> "service.runtime"
                else -> "domain.action"
            }
            else -> "custom.symbol"
        }
    }

    private fun inferSnippetCategory(filePath: String, snippet: String): String {
        val ext = filePath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val lower = snippet.lowercase(Locale.ROOT)
        return when {
            ext == "css" || lower.contains("<style") -> "ui.styles"
            ext == "md" -> "docs.notes"
            ext == "json" -> "config.json"
            lower.contains("<!doctype") || lower.contains("<html") || lower.contains("<meta") -> "app.entry"
            lower.contains("aiobridge") || lower.contains("aio.") -> "bridge.glue"
            lower.contains("<svg") -> "asset.vector"
            lower.contains("<canvas") || lower.contains("<button") || lower.contains("<div") -> "ui.markup"
            lower.contains("function") || lower.contains("=>") -> "domain.logic"
            else -> "custom.region"
        }
    }

    private fun inferRegionName(lines: List<String>, startLine: Int, endLine: Int, idx: Int): String {
        val firstNonBlank = (startLine..endLine)
            .map { lines[it - 1].trim() }
            .firstOrNull { it.isNotBlank() && !it.startsWith("//") && !it.startsWith("/*") }
            ?.take(36)
            ?: "region_$idx"
        return firstNonBlank.ifBlank { "region_$idx" }
    }

    private fun computeLineCoveragePercent(totalLines: Int, lines: List<String>, entries: List<AioIndexEntry>): Int {
        if (totalLines <= 0) return 100
        val covered = BooleanArray(totalLines + 1)
        entries.forEach { entry ->
            val s = entry.startLine.coerceIn(1, totalLines)
            val e = entry.endLine.coerceIn(s, totalLines)
            for (ln in s..e) covered[ln] = true
        }
        var nonBlankCount = 0
        var coveredNonBlank = 0
        for (ln in 1..totalLines) {
            if (lines[ln - 1].isNotBlank()) {
                nonBlankCount++
                if (covered[ln]) coveredNonBlank++
            }
        }
        if (nonBlankCount == 0) return 100
        return ((coveredNonBlank * 100) / nonBlankCount).coerceIn(0, 100)
    }

    private fun findEmbeddedIndexLineRange(lines: List<String>): IntRange? {
        val openIdx = lines.indexOfFirst {
            it.contains("aio-index", ignoreCase = true) && it.contains("<script", ignoreCase = true)
        }
        if (openIdx < 0) return null
        for (j in openIdx until lines.size) {
            if (lines[j].contains("</script>", ignoreCase = true)) {
                return (openIdx + 1)..(j + 1)
            }
        }
        return (openIdx + 1)..lines.size
    }

    private fun createEntry(
        id: String,
        name: String,
        category: String,
        startLine: Int,
        endLine: Int,
        lines: List<String>,
        summary: String
    ): AioIndexEntry {
        val s = startLine.coerceIn(1, lines.size.coerceAtLeast(1))
        val e = endLine.coerceIn(s, lines.size.coerceAtLeast(1))
        val sliceText = lines.subList(s - 1, e).joinToString("\n")
        val anchor = lines.subList(s - 1, e).firstOrNull { it.isNotBlank() }?.trim()?.take(80).orEmpty()
        val anchorHash = ProjectFileCacheRepository.sha256Hex(sliceText).take(12)
        return AioIndexEntry(
            id = id,
            name = name,
            category = category,
            startLine = s,
            endLine = e,
            anchor = anchor,
            anchorHash = anchorHash,
            summary = summary.take(120)
        )
    }

    private fun sanitizeSymId(name: String): String =
        name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]+"), "_").trim('_').take(24).ifBlank { "sym" }
}
