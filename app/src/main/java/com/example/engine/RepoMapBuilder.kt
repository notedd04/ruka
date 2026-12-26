package com.example.engine

import com.example.ai.ConversationContextCompactor
import com.example.data.local.FileCacheEntity
import org.json.JSONArray
import org.json.JSONObject

data class RepoSymbol(
    val name: String,
    val kind: String,       // directive | section | css_var | css_sel | dom_id | function | class | state | handler
    val signature: String,
    val startLine: Int,     // 1-based inclusive
    val endLine: Int,       // 1-based inclusive
    val referenceCount: Int = 1
)

data class FileStructureSummary(
    val path: String,
    val language: String,
    val lineCount: Int,
    val symbols: List<RepoSymbol>
)

/**
 * Aider-style repository & single-file symbol map builder adapted for AIO creations (AIO Script,
 * HTML/CSS/JS, Kotlin, Python, Markdown). Extracts declarations with line ranges, ranks symbols by
 * reference frequency + chat focus + recency, and renders strictly inside a token budget.
 */
object RepoMapBuilder {

    private val DIRECTIVE_REGEX = Regex("""^\s*(@(?:kind|title|subtitle|use|theme|palette|orientation)\b.*)$""")
    private val BLOCK_TAG_OPEN_REGEX = Regex("""^\s*<(ui|style|logic|script|data|head|body|main|header|footer|nav|section|dialog)\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val ID_ATTR_REGEX = Regex("""\bid\s*=\s*["']([A-Za-z_][A-Za-z0-9_-]{1,})["']""")
    private val CSS_VAR_REGEX = Regex("""(?:^|[{;\s])(--[A-Za-z0-9_-]+)\s*:""")
    private val CSS_SELECTOR_REGEX = Regex("""^\s*([.#][A-Za-z_][A-Za-z0-9_.,:\s>+~-]{1,48})\s*\{""")
    private val KEYFRAMES_REGEX = Regex("""^\s*@keyframes\s+([A-Za-z0-9_-]+)""")
    private val JS_FUNCTION_REGEX = Regex("""^\s*(?:export\s+)?(?:async\s+)?function\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*\(([^)]*)\)""")
    private val JS_ARROW_FN_REGEX = Regex("""^\s*(?:export\s+)?(?:const|let|var)\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*=\s*(?:async\s*)?(?:\([^)]*\)|[A-Za-z_$][A-Za-z0-9_$]*)\s*=>""")
    private val JS_CLASS_REGEX = Regex("""^\s*(?:export\s+)?class\s+([A-Za-z_$][A-Za-z0-9_$]*)(?:\s+extends\s+[A-Za-z0-9_$.]+)?""")
    private val JS_STATE_REGEX = Regex("""^\s*(?:export\s+)?(?:const|let|var)\s+([A-Z_][A-Z0-9_]{2,}|state|config|settings|store|game|world|player|scene|camera|renderer)\b\s*=""")
    private val WINDOW_EXPORT_REGEX = Regex("""^\s*window\.([A-Za-z_$][A-Za-z0-9_$]*)\s*=""")
    private val KT_OR_PY_REGEX = Regex("""^\s*(?:(?:public|private|internal|suspend|override|open|data|sealed)\s+)*(fun|class|interface|object|def)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val TS_TYPE_OR_IFACE_REGEX = Regex("""^\s*(?:export\s+)?(interface|type|enum)\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val CS_OR_CPP_TYPE_REGEX = Regex("""^\s*(?:(?:public|private|protected|internal|sealed|abstract|partial|static|template\s*<[^>]*>)\s+)*(class|struct|interface|enum|namespace)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val GD_REGEX = Regex("""^\s*(?:static\s+)?(func|class_name|class|signal|enum)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val LUA_FN_REGEX = Regex("""^\s*(?:local\s+)?function\s+([A-Za-z_][A-Za-z0-9_.:]*)""")
    private val RUST_ITEM_REGEX = Regex("""^\s*(?:pub(?:\([^)]*\))?\s+)?(?:async\s+)?(fn|struct|enum|trait|impl|mod)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    private val SHADER_FN_REGEX = Regex("""^\s*(?:void|float|vec[234]|mat[234]|int|bool|fn)\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(""")
    private val MD_HEADING_REGEX = Regex("""^\s*(#{1,3})\s+(.+)$""")

    fun inferLanguage(path: String, content: String): String {
        val ext = path.substringAfterLast('.', "").lowercase()
        return when {
            ext == "aio" || AioFormat.isAioSource(content) -> "aio"
            ext in setOf("html", "htm") -> "html"
            ext == "js" || ext == "mjs" -> "js"
            ext == "ts" || ext == "tsx" || ext == "mts" -> "ts"
            ext == "jsx" -> "jsx"
            ext == "css" -> "css"
            ext == "kt" || ext == "kts" -> "kt"
            ext == "py" -> "py"
            ext == "cs" -> "cs"
            ext == "gd" -> "gd"
            ext == "lua" -> "lua"
            ext in setOf("cpp", "cc", "cxx", "hpp", "hh", "h", "c") -> "cpp"
            ext == "rs" -> "rs"
            ext in setOf("glsl", "vert", "frag", "wgsl", "hlsl") -> "shader"
            ext == "md" -> "md"
            ext == "json" -> "json"
            content.contains("<!doctype html", true) || content.contains("<html", true) -> "html"
            else -> ext.ifBlank { "txt" }
        }
    }

    fun extractStructure(path: String, rawContent: String): FileStructureSummary {
        val content = rawContent.replace("\r\n", "\n")
        val lines = content.lines()
        val lang = inferLanguage(path, content)
        val rawSymbols = mutableListOf<RepoSymbol>()

        var inStyle = lang == "css"
        var inScript = lang in setOf("js", "ts", "jsx")

        for (idx in lines.indices) {
            val lineNum = idx + 1
            val line = lines[idx]
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            if (lang == "md") {
                MD_HEADING_REGEX.find(line)?.let { m ->
                    val title = m.groupValues[2].trim().take(48)
                    rawSymbols += RepoSymbol(title, "section", "${m.groupValues[1]} $title", lineNum, lineNum, 1)
                }
                continue
            }

            if (lang == "aio" && lineNum <= 35) {
                DIRECTIVE_REGEX.find(line)?.let { m ->
                    val sig = m.groupValues[1].trim().take(54)
                    val key = sig.substringBefore(' ').ifBlank { "@directive" }
                    rawSymbols += RepoSymbol(key, "directive", sig, lineNum, lineNum, 1)
                }
            }

            BLOCK_TAG_OPEN_REGEX.find(line)?.let { m ->
                val tag = m.groupValues[1].lowercase()
                val attrs = m.groupValues[2]
                val endTag = findClosingTagLine(lines, idx, tag)
                val idAttr = ID_ATTR_REGEX.find(attrs)?.groupValues?.get(1)
                val sig = if (idAttr != null) "<$tag #$idAttr>" else "<$tag>"
                rawSymbols += RepoSymbol(
                    name = idAttr ?: tag,
                    kind = "section",
                    signature = sig,
                    startLine = lineNum,
                    endLine = endTag,
                    referenceCount = 1
                )
                if (tag == "style") inStyle = true
                if (tag == "script" || tag == "logic") inScript = true
            }

            if (trimmed.contains("</style>", ignoreCase = true)) inStyle = lang == "css"
            if (trimmed.contains("</script>", ignoreCase = true) || trimmed.contains("</logic>", ignoreCase = true)) {
                inScript = lang in setOf("js", "ts", "jsx")
            }

            // Capture key DOM IDs inside HTML / <ui>
            if (!inStyle && !inScript && (lang == "html" || lang == "aio")) {
                ID_ATTR_REGEX.findAll(line).forEach { m ->
                    val idVal = m.groupValues[1]
                    if (rawSymbols.none { it.name == "#$idVal" || (it.name == idVal && it.startLine == lineNum) }) {
                        rawSymbols += RepoSymbol("#$idVal", "dom_id", "#$idVal", lineNum, lineNum, 1)
                    }
                }
            }

            // Capture CSS custom properties & selectors inside <style> or .css
            if (inStyle) {
                CSS_VAR_REGEX.findAll(line).forEach { m ->
                    val v = m.groupValues[1]
                    rawSymbols += RepoSymbol(v, "css_var", v, lineNum, lineNum, 1)
                }
                KEYFRAMES_REGEX.find(line)?.let { m ->
                    val kf = m.groupValues[1]
                    val end = findBraceBlockEndLine(lines, idx)
                    rawSymbols += RepoSymbol("@keyframes $kf", "css_sel", "@keyframes $kf", lineNum, end, 1)
                }
                CSS_SELECTOR_REGEX.find(line)?.let { m ->
                    val sel = m.groupValues[1].trim().replace(Regex("\\s+"), " ").take(40)
                    val end = findBraceBlockEndLine(lines, idx)
                    rawSymbols += RepoSymbol(sel, "css_sel", sel, lineNum, end, 1)
                }
            }

            // Capture JS/TS functions, types, classes & state inside <script>, <logic>, .js, .ts, .jsx
            if (inScript || lang == "aio" || lang == "html") {
                if (lang == "ts" || lang == "jsx") {
                    TS_TYPE_OR_IFACE_REGEX.find(line)?.let { m ->
                        val kw = m.groupValues[1]
                        val name = m.groupValues[2]
                        val end = if (trimmed.contains("{")) findBraceBlockEndLine(lines, idx) else lineNum
                        rawSymbols += RepoSymbol(name, "class", "$kw $name", lineNum, end, 1)
                    }
                }
                JS_FUNCTION_REGEX.find(line)?.let { m ->
                    val name = m.groupValues[1]
                    val params = m.groupValues[2].trim().take(28)
                    val end = findBraceBlockEndLine(lines, idx)
                    rawSymbols += RepoSymbol(name, "function", "function $name($params)", lineNum, end, 1)
                } ?: JS_ARROW_FN_REGEX.find(line)?.let { m ->
                    val name = m.groupValues[1]
                    val end = if (trimmed.endsWith("{") || trimmed.contains("=> {")) findBraceBlockEndLine(lines, idx) else lineNum
                    rawSymbols += RepoSymbol(name, "function", "const $name = () =>", lineNum, end, 1)
                } ?: JS_CLASS_REGEX.find(line)?.let { m ->
                    val name = m.groupValues[1]
                    val end = findBraceBlockEndLine(lines, idx)
                    rawSymbols += RepoSymbol(name, "class", "class $name", lineNum, end, 1)
                } ?: WINDOW_EXPORT_REGEX.find(line)?.let { m ->
                    val name = m.groupValues[1]
                    val end = if (trimmed.contains("function") || trimmed.endsWith("{")) findBraceBlockEndLine(lines, idx) else lineNum
                    rawSymbols += RepoSymbol(name, "handler", "window.$name", lineNum, end, 1)
                } ?: JS_STATE_REGEX.find(line)?.let { m ->
                    val name = m.groupValues[1]
                    val end = if (trimmed.endsWith("{") || trimmed.endsWith("[")) findBraceBlockEndLine(lines, idx) else lineNum
                    rawSymbols += RepoSymbol(name, "state", name, lineNum, end, 1)
                }
            }

            if (lang == "kt" || lang == "py") {
                KT_OR_PY_REGEX.find(line)?.let { m ->
                    val kw = m.groupValues[1]
                    val name = m.groupValues[2]
                    val end = if (lang == "kt") findBraceBlockEndLine(lines, idx) else (lineNum + 15).coerceAtMost(lines.size)
                    val kind = if (kw == "class" || kw == "interface" || kw == "object") "class" else "function"
                    rawSymbols += RepoSymbol(name, kind, "$kw $name", lineNum, end, 1)
                }
            }

            if (lang == "cs" || lang == "cpp") {
                CS_OR_CPP_TYPE_REGEX.find(line)?.let { m ->
                    val kw = m.groupValues[1]
                    val name = m.groupValues[2]
                    val end = findBraceBlockEndLine(lines, idx)
                    rawSymbols += RepoSymbol(name, "class", "$kw $name", lineNum, end, 1)
                }
            }

            if (lang == "gd") {
                GD_REGEX.find(line)?.let { m ->
                    val kw = m.groupValues[1]
                    val name = m.groupValues[2]
                    val kind = when (kw) {
                        "func" -> "function"
                        "signal" -> "handler"
                        else -> "class"
                    }
                    val end = if (kw == "func") (lineNum + 20).coerceAtMost(lines.size) else lineNum
                    rawSymbols += RepoSymbol(name, kind, "$kw $name", lineNum, end, 1)
                }
            }

            if (lang == "lua") {
                LUA_FN_REGEX.find(line)?.let { m ->
                    val name = m.groupValues[1]
                    val end = (lineNum + 20).coerceAtMost(lines.size)
                    rawSymbols += RepoSymbol(name, "function", "function $name()", lineNum, end, 1)
                }
            }

            if (lang == "rs") {
                RUST_ITEM_REGEX.find(line)?.let { m ->
                    val kw = m.groupValues[1]
                    val name = m.groupValues[2]
                    val kind = if (kw == "fn") "function" else "class"
                    val end = findBraceBlockEndLine(lines, idx)
                    rawSymbols += RepoSymbol(name, kind, "$kw $name", lineNum, end, 1)
                }
            }

            if (lang == "shader") {
                SHADER_FN_REGEX.find(line)?.let { m ->
                    val name = m.groupValues[1]
                    val end = findBraceBlockEndLine(lines, idx)
                    rawSymbols += RepoSymbol(name, "function", "$name()", lineNum, end, 1)
                }
            }
        }

        // Deduplicate & score references across file
        val wordCounts = HashMap<String, Int>()
        Regex("""[A-Za-z_#.-][A-Za-z0-9_$-]{1,}""").findAll(content).forEach { m ->
            val token = m.value
            wordCounts[token] = (wordCounts[token] ?: 0) + 1
        }

        val enriched = rawSymbols
            .distinctBy { "${it.kind}:${it.name}:${it.startLine}" }
            .map { sym ->
                val lookupKey = sym.name.removePrefix("#").removePrefix(".")
                val refs = ((wordCounts[sym.name] ?: 1) + (wordCounts[lookupKey] ?: 0)).coerceAtLeast(1)
                sym.copy(referenceCount = refs)
            }

        return FileStructureSummary(
            path = path,
            language = lang,
            lineCount = lines.size,
            symbols = enriched
        )
    }

    fun toStructureJson(summary: FileStructureSummary): String {
        val obj = JSONObject().apply {
            put("path", summary.path)
            put("language", summary.language)
            put("lineCount", summary.lineCount)
            put("symbols", JSONArray().apply {
                summary.symbols.take(180).forEach { s ->
                    put(JSONObject().apply {
                        put("name", s.name)
                        put("kind", s.kind)
                        put("sig", s.signature)
                        put("start", s.startLine)
                        put("end", s.endLine)
                        put("refs", s.referenceCount)
                    })
                }
            })
        }
        return obj.toString()
    }

    fun fromStructureJson(rawJson: String): FileStructureSummary? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val obj = JSONObject(rawJson)
            val arr = obj.optJSONArray("symbols") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    add(
                        RepoSymbol(
                            name = item.optString("name"),
                            kind = item.optString("kind", "function"),
                            signature = item.optString("sig", item.optString("name")),
                            startLine = item.optInt("start", 1).coerceAtLeast(1),
                            endLine = item.optInt("end", 1).coerceAtLeast(1),
                            referenceCount = item.optInt("refs", 1).coerceAtLeast(1)
                        )
                    )
                }
            }
            FileStructureSummary(
                path = obj.optString("path"),
                language = obj.optString("language", "html"),
                lineCount = obj.optInt("lineCount", 0),
                symbols = list
            )
        }.getOrNull()
    }

    fun findSymbolRange(content: String, symbolQuery: String, path: String = "source.html"): IntRange? {
        val clean = symbolQuery.trim()
        if (clean.isBlank()) return null
        val summary = extractStructure(path, content)
        val exact = summary.symbols.firstOrNull {
            it.name.equals(clean, ignoreCase = true) ||
                it.name.removePrefix("#").equals(clean.removePrefix("#"), ignoreCase = true)
        }
        val partial = exact ?: summary.symbols.firstOrNull {
            it.name.contains(clean, ignoreCase = true) || it.signature.contains(clean, ignoreCase = true)
        }
        if (partial != null) {
            val end = if (partial.endLine > partial.startLine) partial.endLine else (partial.startLine + 35).coerceAtMost(summary.lineCount)
            return partial.startLine..end
        }
        // Fallback literal grep in lines
        val lines = content.replace("\r\n", "\n").lines()
        val hitIdx = lines.indexOfFirst { it.contains(clean, ignoreCase = true) }
        if (hitIdx >= 0) {
            val start = (hitIdx + 1 - 5).coerceAtLeast(1)
            val end = (hitIdx + 1 + 45).coerceAtMost(lines.size.coerceAtLeast(1))
            return start..end
        }
        return null
    }

    /**
     * Renders a compact, Aider-style token-budgeted symbol skeleton across all cached project files.
     * Expands when no specific files are open; shrinks gracefully when active file ranges are already in context.
     */
    fun renderRepoMap(
        files: List<FileCacheEntity>,
        tokenBudget: Int = 1024,
        focusPath: String? = null,
        focusKeywords: Set<String> = emptySet(),
        openFilePaths: Set<String> = emptySet()
    ): String {
        if (files.isEmpty()) return "(no cached project files yet)"

        val effectiveBudget = when {
            openFilePaths.isEmpty() -> (tokenBudget * 1.4).toInt().coerceAtMost(1536)
            openFilePaths.size >= 2 -> (tokenBudget * 0.85).toInt().coerceAtLeast(480)
            else -> tokenBudget.coerceIn(256, 2048)
        }

        val parsedFiles = files.map { entity ->
            val summary = fromStructureJson(entity.structureSummary)
                ?: extractStructure(entity.path, entity.content)
            entity to summary
        }

        // Build ranked list of (fileIndex, symbol, score)
        data class RankedEntry(
            val fileIdx: Int,
            val symbol: RepoSymbol,
            val score: Double
        )

        val now = System.currentTimeMillis()
        val rankedAll = mutableListOf<RankedEntry>()
        parsedFiles.forEachIndexed { fileIdx, (entity, summary) ->
            val isFocusFile = !focusPath.isNullOrBlank() && entity.path.equals(focusPath, ignoreCase = true)
            val isOpenFile = entity.path in openFilePaths
            val ageMinutes = ((now - entity.lastModifiedAt).coerceAtLeast(0L)) / 60_000.0
            val recencyBoost = (25.0 / (1.0 + ageMinutes / 10.0))

            summary.symbols.forEach { sym ->
                var score = sym.referenceCount.coerceAtMost(25).toDouble() * 1.8
                score += recencyBoost
                if (isFocusFile) score += 45.0
                if (isOpenFile) score += 20.0
                when (sym.kind) {
                    "function", "class", "handler" -> score += 16.0
                    "section", "state" -> score += 12.0
                    "dom_id" -> score += 8.0
                    "directive" -> score += 10.0
                    else -> score += 4.0
                }
                val symLower = "${sym.name} ${sym.signature}".lowercase()
                focusKeywords.forEach { kw ->
                    if (kw.length >= 3 && symLower.contains(kw)) score += 28.0
                }
                rankedAll += RankedEntry(fileIdx, sym, score)
            }
        }

        val sortedByRank = rankedAll.sortedByDescending { it.score }

        fun renderSubset(limit: Int): String {
            val chosenByFile = sortedByRank.take(limit).groupBy { it.fileIdx }
            return buildString {
                parsedFiles.forEachIndexed { fileIdx, (entity, summary) ->
                    val shortHash = entity.contentHash.take(8)
                    append(entity.path).append(" (").append(entity.lineCount).append("L, hash=").append(shortHash).append("):\n")
                    val syms = chosenByFile[fileIdx].orEmpty()
                        .map { it.symbol }
                        .sortedBy { it.startLine }
                    if (syms.isEmpty()) {
                        append("  (file header only; call read_file for symbols)\n")
                    } else {
                        syms.forEach { s ->
                            val rangeLabel = if (s.endLine > s.startLine) "L${s.startLine}-${s.endLine}" else "L${s.startLine}"
                            append("  ").append(s.signature).append(" (").append(rangeLabel).append(")\n")
                        }
                    }
                }
            }.trim()
        }

        // Binary search the maximum number of ranked symbols that fit within effectiveBudget
        if (sortedByRank.isEmpty()) {
            return renderSubset(0)
        }
        var lo = 0
        var hi = sortedByRank.size
        var bestText = renderSubset(0)
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            val candidate = renderSubset(mid)
            val estTokens = ConversationContextCompactor.estimateTokens(candidate)
            if (estTokens <= effectiveBudget) {
                bestText = candidate
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return bestText
    }

    private fun findClosingTagLine(lines: List<String>, openIdx: Int, tag: String): Int {
        val closeToken = "</$tag>"
        for (j in openIdx until minOf(lines.size, openIdx + 1200)) {
            if (lines[j].contains(closeToken, ignoreCase = true)) {
                return j + 1
            }
        }
        return (openIdx + 1).coerceAtLeast(1)
    }

    private fun findBraceBlockEndLine(lines: List<String>, startIdx: Int): Int {
        var depth = 0
        var seenOpen = false
        for (j in startIdx until minOf(lines.size, startIdx + 400)) {
            val line = lines[j]
            for (ch in line) {
                if (ch == '{') {
                    depth++
                    seenOpen = true
                } else if (ch == '}') {
                    depth--
                    if (seenOpen && depth <= 0) {
                        return j + 1
                    }
                }
            }
        }
        return (startIdx + 1).coerceAtLeast(1)
    }
}
