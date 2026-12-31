package com.example.engine

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

enum class FindingSeverity {
    ERROR,
    WARNING,
    INFO
}

data class DuskCheckFinding(
    val file: String,
    val line: Int,
    val message: String,
    val severity: FindingSeverity = FindingSeverity.ERROR
)

data class DuskCompileReport(
    val passed: Boolean,
    val exitCode: Int,
    val durationMs: Long,
    val contentHash: String,
    val findings: List<DuskCheckFinding>,
    val bundleHtml: String = "",
    val retryBlockedReason: String? = null,
    val projectKind: String = "web"
) {
    fun toCompactSummary(): String = buildString {
        if (passed) {
            val warnCount = findings.count { it.severity == FindingSeverity.WARNING }
            append("Syntax / static checks passed ($projectKind, hash=${contentHash.take(8)}, warnings=$warnCount, ${durationMs}ms)")
            if (bundleHtml.isNotBlank()) append(" · preview bundle ready")
        } else {
            val errs = findings.filter { it.severity == FindingSeverity.ERROR }
            append("FAIL (static checks: $projectKind, ${errs.size} error(s), hash=${contentHash.take(8)}, ${durationMs}ms)")
            if (!retryBlockedReason.isNullOrBlank()) append(" [retry_guard=$retryBlockedReason]")
        }
        findings.take(12).forEach { f ->
            append("\n- [${f.severity}] ${f.file}:${f.line}: ${f.message}")
        }
        if (findings.size > 12) {
            append("\n- ... (${findings.size - 12} more finding(s))")
        }
        if (projectKind == "android") {
            append("\n- Note: Local dusk_check runs static syntax/structure/XML/JSON validation only (not full kotlinc compilation); run dusk_build_apk (Gradle CI) for full Kotlin/Compose build.")
        }
    }
}

/**
 * Structured Dusk project compiler & verifier (Spec v2 Sections 13.1 & 14):
 * - Supports both Web/Game HTML+CSS+JS projects and native Android/Kotlin/Gradle projects.
 * - Every check returns exact file, line, message, and severity (never vague counts).
 * - Blocks stub/placeholder previews automatically ("Clean Architecture Dusk Workspace ready.").
 * - Enforces retry-requires-hash-change cap (max 3 retries on changed hashes) with disk persistence.
 * - Keeps bookkeeping files (.aio/, .history/, logs/, ROADMAP.md, PLAN.md, AIO.md) out of code checks.
 */
object DuskProjectCompiler {
    private const val MAX_RETRIES = 3

    private val PLACEHOLDER_MARKERS = listOf(
        "clean architecture dusk workspace ready",
        "workspace ready.",
        "todo: implement",
        "placeholder preview"
    )

    private val lastFailedHashByProject = ConcurrentHashMap<String, String>()
    private val retryCountByProject = ConcurrentHashMap<String, Int>()
    @Volatile
    private var persistenceDir: File? = null
    @Volatile
    private var stateLoaded = false

    fun configureStateDir(dir: File) {
        synchronized(this) {
            persistenceDir = dir
            stateLoaded = false
            loadPersistedStateLocked()
        }
    }

    private fun ensureStateLoaded() {
        if (stateLoaded || persistenceDir == null) return
        synchronized(this) {
            if (!stateLoaded) {
                loadPersistedStateLocked()
            }
        }
    }

    private fun loadPersistedStateLocked() {
        val file = persistenceDir?.let { File(it, "compiler_state.json") } ?: run {
            stateLoaded = true
            return
        }
        if (file.exists()) {
            runCatching {
                val root = JSONObject(file.readText())
                val hashes = root.optJSONObject("lastFailedHashByProject")
                val counts = root.optJSONObject("retryCountByProject")
                if (hashes != null) {
                    val keys = hashes.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = hashes.optString(k)
                        if (v.isNotBlank()) lastFailedHashByProject[k] = v
                    }
                }
                if (counts != null) {
                    val keys = counts.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        retryCountByProject[k] = counts.optInt(k, 0)
                    }
                }
            }
        }
        stateLoaded = true
    }

    private fun persistStateLocked() {
        val dir = persistenceDir ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val root = JSONObject().apply {
                put("lastFailedHashByProject", JSONObject().apply {
                    lastFailedHashByProject.forEach { (k, v) -> put(k, v) }
                })
                put("retryCountByProject", JSONObject().apply {
                    retryCountByProject.forEach { (k, v) -> put(k, v) }
                })
            }
            val tmp = File(dir, "compiler_state.json.tmp")
            val target = File(dir, "compiler_state.json")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString())
                tmp.delete()
            }
        }
    }

    fun compileAndCheck(
        projectId: String,
        files: Map<String, String>,
        isExplicitUserRetry: Boolean = false,
        readOnly: Boolean = false
    ): DuskCompileReport {
        if (!readOnly) ensureStateLoaded()
        val start = System.currentTimeMillis()
        val codeFiles = files.filterKeys { path ->
            val lower = path.replace('\\', '/').lowercase()
            !lower.startsWith(".aio/") &&
                !lower.startsWith(".history/") &&
                !lower.startsWith("logs/") &&
                !lower.startsWith("dist/") &&
                !lower.endsWith("roadmap.md") &&
                !lower.endsWith("plan.md") &&
                !lower.endsWith("aio.md") &&
                !lower.endsWith("project.aio")
        }

        val canonicalHash = computeProjectHash(codeFiles)
        if (!readOnly && !isExplicitUserRetry) {
            val prevHash = lastFailedHashByProject[projectId]
            val prevRetries = retryCountByProject[projectId] ?: 0
            if (prevHash != null && prevHash == canonicalHash && prevRetries >= 1) {
                val blockedReason = if (prevRetries >= MAX_RETRIES) "max_retries_reached" else "unchanged_hash"
                val message = if (prevRetries >= MAX_RETRIES) {
                    "Stopped after $MAX_RETRIES retries. Fix manually, try a different approach, or skip this step."
                } else {
                    "No files changed since last failed check. Edit the reported file before retrying."
                }
                return DuskCompileReport(
                    passed = false,
                    exitCode = if (prevRetries >= MAX_RETRIES) 3 else 2,
                    durationMs = System.currentTimeMillis() - start,
                    contentHash = canonicalHash,
                    findings = listOf(
                        DuskCheckFinding(
                            file = "project",
                            line = 1,
                            message = message,
                            severity = FindingSeverity.ERROR
                        )
                    ),
                    retryBlockedReason = blockedReason
                )
            }
        }

        val isAndroidProject = codeFiles.keys.any { path ->
            val lower = path.replace('\\', '/').lowercase()
            lower.endsWith(".kt") ||
                lower.endsWith("androidmanifest.xml") ||
                lower.endsWith("build.gradle.kts") ||
                lower.endsWith("build.gradle")
        }
        val projectKind = if (isAndroidProject) "android" else "web"

        val findings = mutableListOf<DuskCheckFinding>()
        val htmlEntry = codeFiles.entries.firstOrNull {
            it.key.replace('\\', '/').equals("src/index.html", ignoreCase = true)
        } ?: codeFiles.entries.firstOrNull {
            it.key.replace('\\', '/').equals("preview/index.html", ignoreCase = true)
        } ?: codeFiles.entries.firstOrNull {
            it.key.endsWith("index.html", ignoreCase = true)
        } ?: codeFiles.entries.firstOrNull {
            it.key.endsWith(".html", ignoreCase = true) || it.key.endsWith(".aio", ignoreCase = true)
        }

        if (isAndroidProject) {
            val hasManifest = codeFiles.keys.any { it.endsWith("AndroidManifest.xml", ignoreCase = true) }
            val hasGradle = codeFiles.keys.any {
                it.endsWith("build.gradle.kts", ignoreCase = true) || it.endsWith("build.gradle", ignoreCase = true)
            }
            if (!hasManifest) {
                findings.add(
                    DuskCheckFinding(
                        file = "app/src/main/AndroidManifest.xml",
                        line = 1,
                        message = "Missing AndroidManifest.xml in Android project.",
                        severity = FindingSeverity.ERROR
                    )
                )
            }
            if (!hasGradle) {
                findings.add(
                    DuskCheckFinding(
                        file = "app/build.gradle.kts",
                        line = 1,
                        message = "Missing Gradle build file (build.gradle.kts).",
                        severity = FindingSeverity.ERROR
                    )
                )
            }
        } else if (htmlEntry == null) {
            findings.add(
                DuskCheckFinding(
                    file = "src/index.html",
                    line = 1,
                    message = "Missing entry HTML file (src/index.html).",
                    severity = FindingSeverity.ERROR
                )
            )
        }

        codeFiles.forEach { (path, content) ->
            val lowerPath = path.lowercase()
            val lines = content.lines()
            if (content.isBlank()) {
                findings.add(DuskCheckFinding(path, 1, "File is empty.", FindingSeverity.ERROR))
                return@forEach
            }
            // Placeholder detection (lexer-aware comment stripping so string literals containing /* do not desync)
            if (lowerPath.endsWith(".html") || lowerPath.endsWith(".htm") || lowerPath.endsWith(".js") ||
                lowerPath.endsWith(".mjs") || lowerPath.endsWith(".kt") || lowerPath.endsWith(".aio")
            ) {
                val isHtmlLike = lowerPath.endsWith(".html") || lowerPath.endsWith(".htm") || lowerPath.endsWith(".aio")
                val strippedLines = stripCommentsPreservingStringsAndLines(content, isHtmlLike, lowerPath.endsWith(".kt"))
                strippedLines.forEachIndexed { idx, strippedLine ->
                    val lLower = strippedLine.lowercase()
                    PLACEHOLDER_MARKERS.firstOrNull { it in lLower }?.let { marker ->
                        findings.add(
                            DuskCheckFinding(
                                file = path,
                                line = idx + 1,
                                message = "Unfinished placeholder content detected (\"$marker\").",
                                severity = FindingSeverity.ERROR
                            )
                        )
                    }
                }
            }
            // Comment/string/raw-string-aware balanced delimiter check for code files
            if (lowerPath.endsWith(".js") || lowerPath.endsWith(".mjs") || lowerPath.endsWith(".css") ||
                lowerPath.endsWith(".kt") || lowerPath.endsWith(".kts") || lowerPath.endsWith(".java")
            ) {
                val isKt = lowerPath.endsWith(".kt") || lowerPath.endsWith(".kts")
                checkCodeDelimiters(path, content, isCss = lowerPath.endsWith(".css"), isKotlin = isKt)
                    .forEach { findings.add(it) }
            }
            // JSON syntax validation
            if (lowerPath.endsWith(".json")) {
                val trimmed = content.trim()
                val jsonErr = validateJsonSyntax(trimmed)
                if (jsonErr != null) {
                    findings.add(
                        DuskCheckFinding(
                            file = path,
                            line = 1,
                            message = "Invalid JSON: $jsonErr",
                            severity = FindingSeverity.ERROR
                        )
                    )
                }
            }
            // Relative ES module import verification (static + dynamic) & WebGL/Three.js checks
            if (lowerPath.endsWith(".js") || lowerPath.endsWith(".mjs") || lowerPath.endsWith(".ts")) {
                checkRelativeEsImports(path, content, codeFiles.keys).forEach { findings.add(it) }
                checkWebGlAndThreeJsHealth(path, content, codeFiles, htmlEntry?.value).forEach { findings.add(it) }
            }
            if (lowerPath.endsWith(".glsl") || lowerPath.endsWith(".vert") || lowerPath.endsWith(".frag")) {
                checkGlslShaderSource(path, 1, content, isFrag = lowerPath.endsWith(".frag")).forEach { findings.add(it) }
            }
            // HTML structural check + inline <script type="module"> relative import & shader check
            if (lowerPath.endsWith(".html") || lowerPath.endsWith(".htm")) {
                if (!content.contains("<body", ignoreCase = true)) {
                    findings.add(DuskCheckFinding(path, 1, "Missing <body> tag.", FindingSeverity.WARNING))
                }
                checkInlineModuleImports(path, content, codeFiles.keys).forEach { findings.add(it) }
                checkHtmlWebGlAndShaderScripts(path, content).forEach { findings.add(it) }
            }
            // Full XML well-formedness check for AndroidManifest / resource XML (XXE-safe)
            if (lowerPath.endsWith(".xml")) {
                val xmlErr = validateXmlSyntax(content)
                if (xmlErr != null) {
                    findings.add(DuskCheckFinding(path, xmlErr.first, "Malformed XML: ${xmlErr.second}", FindingSeverity.ERROR))
                }
            }
        }

        // Inline CSS & JS into a runnable single preview bundle when entry exists
        val bundled = if (htmlEntry != null) {
            inlineLocalAssets(htmlEntry.key, htmlEntry.value, codeFiles)
        } else ""

        val errors = findings.filter { it.severity == FindingSeverity.ERROR }
        val passed = errors.isEmpty()
        if (!readOnly) {
            synchronized(this) {
                if (passed) {
                    lastFailedHashByProject.remove(projectId)
                    retryCountByProject.remove(projectId)
                } else {
                    val prevHash = lastFailedHashByProject[projectId]
                    lastFailedHashByProject[projectId] = canonicalHash
                    retryCountByProject[projectId] = if (prevHash == canonicalHash) {
                        (retryCountByProject[projectId] ?: 0) + 1
                    } else 1
                }
                persistStateLocked()
            }
        }

        return DuskCompileReport(
            passed = passed,
            exitCode = if (passed) 0 else 1,
            durationMs = System.currentTimeMillis() - start,
            contentHash = canonicalHash,
            findings = findings,
            bundleHtml = bundled,
            projectKind = projectKind
        )
    }

    fun resetRetryGuard(projectId: String) {
        ensureStateLoaded()
        synchronized(this) {
            lastFailedHashByProject.remove(projectId)
            retryCountByProject.remove(projectId)
            persistStateLocked()
        }
    }

    private sealed class LexFrame {
        data class StringLit(
            val delim: Char,
            val isTriple: Boolean,
            val isMultiline: Boolean,
            val allowsTemplate: Boolean,
            val backslashEscapes: Boolean,
            val startLine: Int
        ) : LexFrame()

        data class TemplateExpr(
            var braceDepth: Int,
            val startLine: Int
        ) : LexFrame()
    }

    private fun stripCommentsPreservingStringsAndLines(
        source: String,
        isHtmlLike: Boolean,
        isKotlin: Boolean
    ): List<String> {
        val out = StringBuilder(source.length)
        var i = 0
        var blockDepth = 0
        var inHtmlComment = false
        var inLineComment = false
        var quoteChar: Char? = null
        var inTriple = false
        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            val next2 = if (i + 2 < source.length) source[i + 2] else '\u0000'
            if (c == '\n') {
                inLineComment = false
                if (!inTriple && quoteChar != '`') quoteChar = null
                out.append('\n')
                i++
                continue
            }
            if (inLineComment) {
                i++
                continue
            }
            if (inHtmlComment) {
                if (c == '-' && next == '-' && next2 == '>') {
                    inHtmlComment = false
                    i += 3
                } else {
                    i++
                }
                continue
            }
            if (blockDepth > 0) {
                if (isKotlin && c == '/' && next == '*') {
                    blockDepth++
                    i += 2
                } else if (c == '*' && next == '/') {
                    blockDepth--
                    i += 2
                } else {
                    i++
                }
                continue
            }
            if (inTriple) {
                if (c == '"' && next == '"' && next2 == '"') {
                    var q = 0
                    while (i + q < source.length && source[i + q] == '"') q++
                    repeat(q) { out.append('"') }
                    inTriple = false
                    i += q
                } else {
                    out.append(c)
                    i++
                }
                continue
            }
            if (quoteChar != null) {
                out.append(c)
                if (c == '\\' && i + 1 < source.length) {
                    out.append(source[i + 1])
                    i += 2
                } else if (c == quoteChar) {
                    quoteChar = null
                    i++
                } else {
                    i++
                }
                continue
            }
            if (isHtmlLike && c == '<' && next == '!' && next2 == '-' && i + 3 < source.length && source[i + 3] == '-') {
                inHtmlComment = true
                i += 4
                continue
            }
            if (c == '/' && next == '/') {
                inLineComment = true
                i += 2
                continue
            }
            if (c == '/' && next == '*') {
                blockDepth = 1
                i += 2
                continue
            }
            if (isKotlin && c == '"' && next == '"' && next2 == '"') {
                inTriple = true
                out.append("\"\"\"")
                i += 3
                continue
            }
            if (c == '"' || c == '\'' || (!isKotlin && c == '`')) {
                quoteChar = c
            }
            out.append(c)
            i++
        }
        return out.toString().lines()
    }

    internal fun checkCodeDelimiters(
        filePath: String,
        source: String,
        isCss: Boolean,
        isKotlin: Boolean
    ): List<DuskCheckFinding> {
        val findings = mutableListOf<DuskCheckFinding>()
        val stack = ArrayDeque<LexFrame>()
        var braceBal = 0
        var braceLine = 1
        var parenBal = 0
        var parenLine = 1
        var bracketBal = 0
        var bracketLine = 1
        var line = 1
        var inLineComment = false
        var blockCommentDepth = 0
        var inBacktickIdent = false
        var backtickLine = 1
        var i = 0

        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            val next2 = if (i + 2 < source.length) source[i + 2] else '\u0000'

            if (c == '\n') {
                inLineComment = false
                if (inBacktickIdent) {
                    findings.add(DuskCheckFinding(filePath, backtickLine, "Unclosed '`' identifier literal.", FindingSeverity.ERROR))
                    inBacktickIdent = false
                }
                val top = stack.lastOrNull()
                if (top is LexFrame.StringLit && !top.isMultiline) {
                    findings.add(DuskCheckFinding(filePath, top.startLine, "Unclosed '${top.delim}' string literal.", FindingSeverity.ERROR))
                    stack.removeLast()
                }
                line++
                i++
                continue
            }

            if (inLineComment) {
                i++
                continue
            }

            if (blockCommentDepth > 0) {
                if (isKotlin && c == '/' && next == '*') {
                    blockCommentDepth++
                    i += 2
                    continue
                }
                if (c == '*' && next == '/') {
                    blockCommentDepth = (blockCommentDepth - 1).coerceAtLeast(0)
                    i += 2
                    continue
                }
                i++
                continue
            }

            if (inBacktickIdent) {
                if (c == '`') {
                    inBacktickIdent = false
                }
                i++
                continue
            }

            val topFrame = stack.lastOrNull()
            if (topFrame is LexFrame.StringLit) {
                if (topFrame.backslashEscapes && c == '\\') {
                    i += 2
                    continue
                }
                if (topFrame.isTriple) {
                    if (c == '"' && next == '"' && next2 == '"') {
                        var quoteRun = 0
                        while (i + quoteRun < source.length && source[i + quoteRun] == '"') {
                            quoteRun++
                        }
                        stack.removeLast()
                        i += quoteRun
                        continue
                    }
                    if (topFrame.allowsTemplate && c == '$' && next == '{') {
                        stack.addLast(LexFrame.TemplateExpr(braceDepth = 1, startLine = line))
                        i += 2
                        continue
                    }
                    i++
                    continue
                } else {
                    if (topFrame.allowsTemplate && c == '$' && next == '{') {
                        stack.addLast(LexFrame.TemplateExpr(braceDepth = 1, startLine = line))
                        i += 2
                        continue
                    }
                    if (c == topFrame.delim) {
                        stack.removeLast()
                    }
                    i++
                    continue
                }
            }

            if (!isCss && c == '/' && next == '/') {
                inLineComment = true
                i += 2
                continue
            }
            if (c == '/' && next == '*') {
                blockCommentDepth = 1
                i += 2
                continue
            }
            if (isKotlin && c == '"' && next == '"' && next2 == '"') {
                stack.addLast(
                    LexFrame.StringLit(
                        delim = '"',
                        isTriple = true,
                        isMultiline = true,
                        allowsTemplate = true,
                        backslashEscapes = false,
                        startLine = line
                    )
                )
                i += 3
                continue
            }
            when (c) {
                '\'' -> stack.addLast(
                    LexFrame.StringLit(
                        delim = '\'',
                        isTriple = false,
                        isMultiline = false,
                        allowsTemplate = false,
                        backslashEscapes = true,
                        startLine = line
                    )
                )
                '"' -> stack.addLast(
                    LexFrame.StringLit(
                        delim = '"',
                        isTriple = false,
                        isMultiline = false,
                        allowsTemplate = isKotlin,
                        backslashEscapes = true,
                        startLine = line
                    )
                )
                '`' -> if (isKotlin) {
                    inBacktickIdent = true
                    backtickLine = line
                } else if (!isCss) {
                    stack.addLast(
                        LexFrame.StringLit(
                            delim = '`',
                            isTriple = false,
                            isMultiline = true,
                            allowsTemplate = true,
                            backslashEscapes = true,
                            startLine = line
                        )
                    )
                }
                '{' -> {
                    if (topFrame is LexFrame.TemplateExpr) {
                        topFrame.braceDepth++
                    } else {
                        if (braceBal == 0) braceLine = line
                        braceBal++
                    }
                }
                '}' -> {
                    if (topFrame is LexFrame.TemplateExpr) {
                        topFrame.braceDepth--
                        if (topFrame.braceDepth <= 0) {
                            stack.removeLast()
                        }
                    } else {
                        braceBal--
                        if (braceBal < 0) {
                            findings.add(DuskCheckFinding(filePath, line, "Unexpected extra '}' brace.", FindingSeverity.ERROR))
                            return findings
                        }
                    }
                }
                '(' -> {
                    if (parenBal == 0) parenLine = line
                    parenBal++
                }
                ')' -> {
                    parenBal--
                    if (parenBal < 0) {
                        findings.add(DuskCheckFinding(filePath, line, "Unexpected extra ')' parenthesis.", FindingSeverity.ERROR))
                        return findings
                    }
                }
                '[' -> {
                    if (bracketBal == 0) bracketLine = line
                    bracketBal++
                }
                ']' -> {
                    bracketBal--
                    if (bracketBal < 0) {
                        findings.add(DuskCheckFinding(filePath, line, "Unexpected extra ']' bracket.", FindingSeverity.ERROR))
                        return findings
                    }
                }
            }
            i++
        }

        if (blockCommentDepth > 0) {
            findings.add(DuskCheckFinding(filePath, line, "Unclosed '/* ... */' block comment.", FindingSeverity.ERROR))
        }
        if (inBacktickIdent) {
            findings.add(DuskCheckFinding(filePath, backtickLine, "Unclosed '`' identifier literal.", FindingSeverity.ERROR))
        }
        while (stack.isNotEmpty()) {
            when (val frame = stack.removeLast()) {
                is LexFrame.StringLit -> {
                    val label = if (frame.isTriple) "\"\"\"" else "'${frame.delim}'"
                    findings.add(DuskCheckFinding(filePath, frame.startLine, "Unclosed $label string literal.", FindingSeverity.ERROR))
                }
                is LexFrame.TemplateExpr -> {
                    findings.add(DuskCheckFinding(filePath, frame.startLine, "Unclosed '\${' template expression.", FindingSeverity.ERROR))
                }
            }
        }
        if (braceBal > 0) findings.add(DuskCheckFinding(filePath, braceLine, "Unclosed '{' brace.", FindingSeverity.ERROR))
        if (parenBal > 0) findings.add(DuskCheckFinding(filePath, parenLine, "Unclosed '(' parenthesis.", FindingSeverity.ERROR))
        if (bracketBal > 0) findings.add(DuskCheckFinding(filePath, bracketLine, "Unclosed '[' bracket.", FindingSeverity.ERROR))
        return findings
    }

    private fun resolveRelativeAssetKey(entryPath: String, rawRef: String, files: Map<String, String>): String? {
        val cleanRef = rawRef.substringBefore('?').substringBefore('#').trim()
        if (cleanRef.startsWith("http://", true) || cleanRef.startsWith("https://", true) || cleanRef.startsWith("//") || cleanRef.startsWith("data:", true)) {
            return null
        }
        val baseDir = entryPath.replace('\\', '/').substringBeforeLast('/', "")
        val joined = if (cleanRef.startsWith("/")) {
            cleanRef.trimStart('/')
        } else if (baseDir.isBlank()) {
            cleanRef
        } else {
            "$baseDir/$cleanRef"
        }
        val segments = mutableListOf<String>()
        joined.replace('\\', '/').split('/').forEach { seg ->
            when {
                seg.isBlank() || seg == "." -> Unit
                seg == ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments.add(seg)
            }
        }
        val normalized = segments.joinToString("/")
        return files.keys.firstOrNull { it.replace('\\', '/').equals(normalized, ignoreCase = true) }
            ?: files.keys.firstOrNull { it.replace('\\', '/').endsWith(cleanRef.removePrefix("./"), ignoreCase = true) }
    }

    private val ES_RELATIVE_IMPORT_LINE_REGEX = Regex(
        """^\s*import\s+(?:.+?\s+from\s+)?["'](\.{1,2}/[^"']+)["']"""
    )
    private val ES_MODULE_SYNTAX_REGEX = Regex(
        """^\s*(?:import\s+.+\s+from\s+["']|import\s+["']|export\s+(?:default|const|let|var|function|class|async|\{))""",
        RegexOption.MULTILINE
    )
    private val INLINE_MODULE_TAG_REGEX = Regex(
        """<script\b[^>]*\btype\s*=\s*["']module["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )

    private fun validateJsonSyntax(trimmed: String): String? {
        if (trimmed.isEmpty()) return "Empty JSON document."
        return try {
            when {
                trimmed.startsWith("{") -> {
                    org.json.JSONObject(trimmed)
                    null
                }
                trimmed.startsWith("[") -> {
                    org.json.JSONArray(trimmed)
                    null
                }
                else -> "JSON must start with '{' or '['."
            }
        } catch (e: Throwable) {
            (e.message ?: "Malformed JSON syntax").take(140)
        }
    }

    private fun validateXmlSyntax(raw: String): Pair<Int, String>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 1 to "Empty XML document."
        if (!trimmed.startsWith("<")) return 1 to "XML file does not start with a tag."
        return try {
            val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isValidating = false
                isExpandEntityReferences = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val builder = factory.newDocumentBuilder()
            builder.setErrorHandler(object : org.xml.sax.ErrorHandler {
                override fun warning(exception: org.xml.sax.SAXParseException) = Unit
                override fun error(exception: org.xml.sax.SAXParseException) { throw exception }
                override fun fatalError(exception: org.xml.sax.SAXParseException) { throw exception }
            })
            builder.parse(org.xml.sax.InputSource(java.io.StringReader(trimmed)))
            null
        } catch (e: org.xml.sax.SAXParseException) {
            val ln = e.lineNumber.coerceAtLeast(1)
            ln to (e.message ?: "Syntax error").take(140)
        } catch (e: Throwable) {
            1 to (e.message ?: "Malformed XML").take(140)
        }
    }

    private val ES_DYNAMIC_RELATIVE_IMPORT_REGEX = Regex(
        """\bimport\s*\(\s*["'](\.{1,2}/[^"']+)["']\s*\)"""
    )

    private fun checkRelativeEsImports(
        filePath: String,
        source: String,
        allKeys: Set<String>
    ): List<DuskCheckFinding> {
        val findings = mutableListOf<DuskCheckFinding>()
        source.lines().forEachIndexed { idx, line ->
            val match = ES_RELATIVE_IMPORT_LINE_REGEX.find(line)
            if (match != null) {
                val ref = match.groupValues[1].trim()
                if (resolveRelativeModuleKey(filePath, ref, allKeys) == null) {
                    findings.add(
                        DuskCheckFinding(
                            file = filePath,
                            line = idx + 1,
                            message = "Unresolved relative ES import \"$ref\".",
                            severity = FindingSeverity.ERROR
                        )
                    )
                }
            }
            ES_DYNAMIC_RELATIVE_IMPORT_REGEX.findAll(line).forEach { dyn ->
                val ref = dyn.groupValues[1].trim()
                if (resolveRelativeModuleKey(filePath, ref, allKeys) == null) {
                    findings.add(
                        DuskCheckFinding(
                            file = filePath,
                            line = idx + 1,
                            message = "Unresolved dynamic ES import(\"$ref\").",
                            severity = FindingSeverity.ERROR
                        )
                    )
                }
            }
        }
        return findings
    }

    private fun checkWebGlAndThreeJsHealth(
        filePath: String,
        source: String,
        allFiles: Map<String, String>,
        htmlEntryText: String?
    ): List<DuskCheckFinding> {
        val findings = mutableListOf<DuskCheckFinding>()
        val hasBareThreeImport = Regex("""^\s*import\s+[^;]*\s+from\s+["'](three(?:/[^"']+)?)["']""", RegexOption.MULTILINE)
            .find(source)
        if (hasBareThreeImport != null) {
            val combinedHtml = htmlEntryText ?: allFiles.entries
                .firstOrNull { it.key.endsWith(".html", true) || it.key.endsWith(".htm", true) }
                ?.value
                .orEmpty()
            val hasImportMap = combinedHtml.contains("\"importmap\"", ignoreCase = true) ||
                combinedHtml.contains("'importmap'", ignoreCase = true)
            val hasPackageJson = allFiles.keys.any { it.endsWith("package.json", true) }
            if (!hasImportMap && !hasPackageJson) {
                val lineNum = source.substring(0, hasBareThreeImport.range.first).count { it == '\n' } + 1
                findings.add(
                    DuskCheckFinding(
                        file = filePath,
                        line = lineNum,
                        message = "Bare specifier '${hasBareThreeImport.groupValues[1]}' has no <script type=\"importmap\"> in HTML entry — runtime module loading will fail in WebView.",
                        severity = FindingSeverity.ERROR
                    )
                )
            }
        }
        // Validate inline vertex/fragment GLSL template blocks inside JS/TS
        val shaderPropRegex = Regex("""(vertexShader|fragmentShader)\s*:\s*`([\s\S]*?)`""")
        shaderPropRegex.findAll(source).forEach { m ->
            val kind = m.groupValues[1]
            val body = m.groupValues[2]
            val startLine = source.substring(0, m.range.first).count { it == '\n' } + 1
            // Skip template strings with JS interpolations that build shaders dynamically at runtime
            if (!body.contains("\${")) {
                findings.addAll(checkGlslShaderSource(filePath, startLine, body, isFrag = kind.equals("fragmentShader", true)))
            }
        }
        return findings
    }

    private fun checkHtmlWebGlAndShaderScripts(filePath: String, html: String): List<DuskCheckFinding> {
        val findings = mutableListOf<DuskCheckFinding>()
        val shaderScriptRegex = Regex(
            """<script\b[^>]*type\s*=\s*["'](?:x-shader/(x-vertex|x-fragment)|glsl)["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        )
        shaderScriptRegex.findAll(html).forEach { m ->
            val startLine = html.substring(0, m.range.first).count { it == '\n' } + 1
            val isFrag = m.groupValues[1].equals("x-fragment", true)
            findings.addAll(checkGlslShaderSource(filePath, startLine, m.groupValues[2], isFrag = isFrag))
        }
        if (html.contains("<canvas", ignoreCase = true) &&
            !html.contains("var(--aio-vh", ignoreCase = true) &&
            !html.contains("100vh", ignoreCase = true) &&
            !html.contains("100dvh", ignoreCase = true) &&
            !html.contains("100%", ignoreCase = true)
        ) {
            findings.add(
                DuskCheckFinding(
                    file = filePath,
                    line = 1,
                    message = "Canvas entry lacks responsive full-viewport CSS sizing (100% / 100vh / var(--aio-vh, 100vh)).",
                    severity = FindingSeverity.WARNING
                )
            )
        }
        return findings
    }

    private fun checkGlslShaderSource(
        filePath: String,
        baseLine: Int,
        glsl: String,
        isFrag: Boolean
    ): List<DuskCheckFinding> {
        val trimmed = glsl.trim()
        if (trimmed.isEmpty()) {
            return listOf(DuskCheckFinding(filePath, baseLine, "Empty GLSL shader block.", FindingSeverity.ERROR))
        }
        val findings = mutableListOf<DuskCheckFinding>()
        findings.addAll(checkCodeDelimiters(filePath, trimmed, isCss = false, isKotlin = false))
        if (!Regex("""\bvoid\s+main\s*\(""").containsMatchIn(trimmed)) {
            findings.add(DuskCheckFinding(filePath, baseLine, "GLSL shader is missing `void main()` entry point.", FindingSeverity.ERROR))
        }
        if (isFrag) {
            val hasOutput = trimmed.contains("gl_FragColor") || Regex("""\bout\s+vec4\b""").containsMatchIn(trimmed)
            if (!hasOutput) {
                findings.add(DuskCheckFinding(filePath, baseLine, "Fragment shader does not write `gl_FragColor` or `out vec4`.", FindingSeverity.WARNING))
            }
        } else {
            if (!trimmed.contains("gl_Position")) {
                findings.add(DuskCheckFinding(filePath, baseLine, "Vertex shader does not assign `gl_Position`.", FindingSeverity.WARNING))
            }
        }
        return findings
    }

    private fun checkInlineModuleImports(
        htmlPath: String,
        html: String,
        allKeys: Set<String>
    ): List<DuskCheckFinding> {
        val findings = mutableListOf<DuskCheckFinding>()
        INLINE_MODULE_TAG_REGEX.findAll(html).forEach { m ->
            val openTag = m.value.substringBefore('>')
            if (openTag.contains("src=", ignoreCase = true)) return@forEach
            val bodyStartLine = html.substring(0, m.range.first).count { it == '\n' } + 1
            m.groupValues[1].lines().forEachIndexed { offset, line ->
                val imp = ES_RELATIVE_IMPORT_LINE_REGEX.find(line) ?: return@forEachIndexed
                val ref = imp.groupValues[1].trim()
                if (resolveRelativeModuleKey(htmlPath, ref, allKeys) == null) {
                    findings.add(
                        DuskCheckFinding(
                            file = htmlPath,
                            line = bodyStartLine + offset,
                            message = "Unresolved inline module import \"$ref\".",
                            severity = FindingSeverity.ERROR
                        )
                    )
                }
            }
        }
        return findings
    }

    private fun resolveRelativeModuleKey(fromPath: String, rawRef: String, allKeys: Set<String>): String? {
        val clean = rawRef.substringBefore('?').substringBefore('#').trim()
        val baseDir = fromPath.replace('\\', '/').substringBeforeLast('/', "")
        val parts = if (baseDir.isBlank()) mutableListOf() else baseDir.split('/').filter { it.isNotEmpty() }.toMutableList()
        clean.replace('\\', '/').split('/').forEach { seg ->
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        val joined = parts.joinToString("/")
        val candidates = listOf(
            joined,
            "$joined.js",
            "$joined.mjs",
            "$joined.ts",
            "$joined.json",
            "$joined/index.js",
            "$joined/index.ts"
        )
        return candidates.firstNotNullOfOrNull { cand ->
            allKeys.firstOrNull { it.replace('\\', '/').equals(cand, ignoreCase = true) }
        }
    }

    private fun inlineLocalAssets(entryPath: String, html: String, files: Map<String, String>): String {
        val hasEsModules = files.entries.any { (k, v) ->
            val l = k.lowercase()
            (l.endsWith(".ts") && ES_MODULE_SYNTAX_REGEX.containsMatchIn(v)) ||
                ((l.endsWith(".js") || l.endsWith(".mjs")) && ES_RELATIVE_IMPORT_LINE_REGEX.containsMatchIn(v))
        } || INLINE_MODULE_TAG_REGEX.findAll(html).any { m ->
            !m.value.substringBefore('>').contains("src=", ignoreCase = true) &&
                ES_RELATIVE_IMPORT_LINE_REGEX.containsMatchIn(m.groupValues[1])
        }
        if (hasEsModules) {
            val specs = files.entries
                .filter { (k, _) ->
                    val l = k.lowercase()
                    l.endsWith(".html") || l.endsWith(".htm") || l.endsWith(".css") ||
                        l.endsWith(".js") || l.endsWith(".mjs") || l.endsWith(".ts") || l.endsWith(".json")
                }
                .map { (k, v) ->
                    ProjectFileSpec(
                        path = k.replace('\\', '/'),
                        language = ProjectAssetPackager.inferLanguage(k),
                        content = v
                    )
                }
            val title = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.trim().orEmpty().ifBlank { "Dusk Project" }
            return ProjectAssetPackager.bundleSpecs(specs, title).project.htmlContent
        }

        var out = html
        val cssRef = Regex("""<link[^>]+href=["']([^"']+\.css(?:\?[^"']*)?)["'][^>]*>""", RegexOption.IGNORE_CASE)
        out = cssRef.replace(out) { m ->
            val key = resolveRelativeAssetKey(entryPath, m.groupValues[1], files)
            val content = key?.let { files[it] }
            if (content != null) "<style>\n$content\n</style>" else m.value
        }
        val jsRef = Regex("""<script([^>]+)src=["']([^"']+\.(?:m?js)(?:\?[^"']*)?)["']([^>]*)>\s*</script>""", RegexOption.IGNORE_CASE)
        out = jsRef.replace(out) { m ->
            val beforeAttrs = m.groupValues[1]
            val src = m.groupValues[2]
            val afterAttrs = m.groupValues[3]
            val key = resolveRelativeAssetKey(entryPath, src, files)
            val content = key?.let { files[it] }
            if (content != null) {
                val isModule = beforeAttrs.contains("module", true) || afterAttrs.contains("module", true)
                val openTag = if (isModule) """<script type="module">""" else "<script>"
                "$openTag\n$content\n</script>"
            } else m.value
        }
        return out
    }

    private fun computeProjectHash(files: Map<String, String>): String {
        val md = MessageDigest.getInstance("SHA-256")
        files.toSortedMap().forEach { (k, v) ->
            md.update(k.toByteArray(Charsets.UTF_8))
            md.update(0.toByte())
            md.update(v.toByteArray(Charsets.UTF_8))
            md.update(1.toByte())
        }
        return md.digest().joinToString("") { "%02x".format(it) }.take(16)
    }
}
