package com.example.engine

import java.util.Locale

enum class StaticIssueSeverity {
    ERROR,
    WARNING
}

data class StaticValidationIssue(
    val code: String,
    val message: String,
    val severity: StaticIssueSeverity = StaticIssueSeverity.ERROR,
    val lineNumber: Int? = null,
    val symbolName: String? = null
)

data class StaticValidationReport(
    val filePath: String,
    val passed: Boolean,
    val blockingErrorCount: Int,
    val warningCount: Int,
    val issues: List<StaticValidationIssue> = emptyList()
) {
    fun toSummaryText(): String = buildString {
        if (passed) {
            append("Static validation passed ($warningCount warning${if (warningCount == 1) "" else "s"}). Verify ready.")
        } else {
            append("Verify Failed — $blockingErrorCount blocking issue${if (blockingErrorCount == 1) "" else "s"}:\n")
            issues.filter { it.severity == StaticIssueSeverity.ERROR }.take(8).forEach { issue ->
                append("- [").append(issue.code).append("] ")
                if (issue.lineNumber != null) append("L").append(issue.lineNumber).append(": ")
                if (!issue.symbolName.isNullOrBlank()) append("(").append(issue.symbolName).append(") ")
                append(issue.message).append('\n')
            }
        }
    }
}

data class LineSymbolMapping(
    val lineNumber: Int,
    val symbolName: String,
    val category: String,
    val snippet: String
)

/**
 * Deterministic Pre-Preview & Post-Patch Static Code Validator (TRD v22 Ticket 5 & 8).
 *
 * Checks before any WebView render or completion sign-off:
 * - Unbalanced `<script>`, `<style>`, `<ui>`, `<logic>`, `<svg>`, HTML tags & JS brackets/strings
 * - Malformed HTML attributes (e.g. unclosed quotes on id/class/on*)
 * - Missing DOM lookup IDs & undefined inline click handlers via [AioLint]
 * - `AIO_INDEX` v2 completeness, staleness, category taxonomy, Feature Contract & Identity Lock
 * - Empty or stub markup detection
 */
object AioStaticValidator {

    private val STYLE_OPEN_REGEX = Regex("""<style\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val STYLE_CLOSE_REGEX = Regex("""</style>""", RegexOption.IGNORE_CASE)
    private val UI_OPEN_REGEX = Regex("""<ui\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val UI_CLOSE_REGEX = Regex("""</ui>""", RegexOption.IGNORE_CASE)
    private val LOGIC_OPEN_REGEX = Regex("""<logic\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val LOGIC_CLOSE_REGEX = Regex("""</logic>""", RegexOption.IGNORE_CASE)
    private val SVG_OPEN_REGEX = Regex("""<svg\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SVG_CLOSE_REGEX = Regex("""</svg>""", RegexOption.IGNORE_CASE)
    private val HTML_OPEN_REGEX = Regex("""<html\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val HTML_CLOSE_REGEX = Regex("""</html>""", RegexOption.IGNORE_CASE)
    private val LINE_FROM_ERROR_REGEX = Regex("""(?:\(L(\d+)\)|:(\d+):\d+|line\s+(\d+))""", RegexOption.IGNORE_CASE)

    fun validate(
        filePath: String,
        rawContent: String,
        cachedDoc: AioIndexDocument? = null,
        requireEmbeddedIndex: Boolean = false
    ): StaticValidationReport {
        val issues = mutableListOf<StaticValidationIssue>()
        val normalized = ProjectFileCacheRepository.normalizeNewlines(rawContent).trim()
        if (normalized.isBlank()) {
            issues += StaticValidationIssue(
                code = "EMPTY_SOURCE",
                message = "Creation source is empty.",
                severity = StaticIssueSeverity.ERROR,
                lineNumber = 1
            )
            return StaticValidationReport(
                filePath = filePath,
                passed = false,
                blockingErrorCount = 1,
                warningCount = 0,
                issues = issues
            )
        }

        val unwrapped = AioCreationCatalog.parseEnvelope(normalized)?.code ?: normalized
        val isAio = AioFormat.isAioSource(unwrapped)
        val isHtml = filePath.endsWith(".html", true) ||
            filePath.endsWith(".htm", true) ||
            unwrapped.contains("<html", ignoreCase = true) ||
            unwrapped.contains("<!doctype", ignoreCase = true) ||
            unwrapped.contains("<script", ignoreCase = true)

        if (normalized.contains('\uFFFD') || normalized.contains("&#65533;")) {
            val lineNo = normalized.lines().indexOfFirst { it.contains('\uFFFD') || it.contains("&#65533;") }.takeIf { it >= 0 }?.plus(1) ?: 1
            issues += StaticValidationIssue(
                code = "MOJIBAKE_DETECTED",
                message = "Corrupted replacement character (\uFFFD / mojibake) found in source.",
                severity = StaticIssueSeverity.ERROR,
                lineNumber = lineNo
            )
        }

        if (isAio) {
            val compiled = runCatching { AioFormat.compile(unwrapped) }.getOrNull()
            if (compiled == null) {
                issues += StaticValidationIssue(
                    code = "AIO_COMPILE_FAILED",
                    message = "Failed to compile AIO Script syntax.",
                    severity = StaticIssueSeverity.ERROR
                )
            } else {
                compiled.lint.forEach { finding ->
                    issues += StaticValidationIssue(
                        code = if (finding.severity == LintSeverity.ERROR) "AIO_SYNTAX_ERROR" else "AIO_LINT_NOTE",
                        message = finding.message,
                        severity = if (finding.severity == LintSeverity.ERROR) StaticIssueSeverity.ERROR else StaticIssueSeverity.WARNING,
                        lineNumber = extractLineNumber(finding.message)
                    )
                }
            }
            checkBalancedTagPair(unwrapped, "ui", UI_OPEN_REGEX, UI_CLOSE_REGEX)?.let { issues += it }
            checkBalancedTagPair(unwrapped, "logic", LOGIC_OPEN_REGEX, LOGIC_CLOSE_REGEX)?.let { issues += it }
            checkBalancedTagPair(unwrapped, "style", STYLE_OPEN_REGEX, STYLE_CLOSE_REGEX)?.let { issues += it }
        } else if (isHtml) {
            val markup = AioIndexEngine.stripEmbeddedIndex(unwrapped)
            val lintFindings = AioLint.checkHtml(unwrapped)
            lintFindings.forEach { finding ->
                issues += StaticValidationIssue(
                    code = if (finding.severity == LintSeverity.ERROR) "HTML_JS_ERROR" else "HTML_LINT_NOTE",
                    message = finding.message,
                    severity = if (finding.severity == LintSeverity.ERROR) StaticIssueSeverity.ERROR else StaticIssueSeverity.WARNING,
                    lineNumber = extractLineNumber(finding.message)
                )
            }
            val styleMarkup = markup
                .replace(Regex("""<!--[\s\S]*?-->"""), " ")
                .replace(Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("""<textarea\b[^>]*>[\s\S]*?</textarea>""", RegexOption.IGNORE_CASE), " ")
            checkBalancedTagPair(styleMarkup, "style", STYLE_OPEN_REGEX, STYLE_CLOSE_REGEX)?.let { issues += it }
            val cleanedMarkup = stripNonMarkupRegions(markup)
            checkBalancedTagPair(cleanedMarkup, "svg", SVG_OPEN_REGEX, SVG_CLOSE_REGEX)?.let { issues += it }
            if (HTML_OPEN_REGEX.containsMatchIn(cleanedMarkup) && !HTML_CLOSE_REGEX.containsMatchIn(cleanedMarkup)) {
                issues += StaticValidationIssue(
                    code = "UNCLOSED_HTML",
                    message = "Document has opening <html> tag without closing </html> (source may be truncated).",
                    severity = StaticIssueSeverity.ERROR,
                    lineNumber = markup.lines().size
                )
            }
            checkMalformedTagQuotes(markup)?.let { issues += it }
        }

        if (requireEmbeddedIndex || AioIndexEngine.extractEmbeddedIndex(normalized) != null || cachedDoc != null) {
            val idxReport = AioIndexEngine.validateIndex(
                filePath = filePath,
                rawContent = normalized,
                cachedDoc = cachedDoc
            )
            idxReport.issues.forEach { idxIssue ->
                issues += StaticValidationIssue(
                    code = idxIssue.code,
                    message = idxIssue.message,
                    severity = StaticIssueSeverity.ERROR
                )
            }
        }

        // Annotate symbol names cleanly where line numbers are available
        val doc = AioIndexEngine.extractEmbeddedIndex(normalized) ?: cachedDoc
        val enriched = issues.map { issue ->
            if (issue.lineNumber != null && issue.symbolName.isNullOrBlank()) {
                val entry = doc?.entries?.firstOrNull {
                    issue.lineNumber in it.startLine..it.endLine && it.category != "config.index"
                }
                if (entry != null) issue.copy(symbolName = entry.name) else issue
            } else {
                issue
            }
        }.distinctBy { "${it.code}:${it.message}:${it.lineNumber}" }

        val errCount = enriched.count { it.severity == StaticIssueSeverity.ERROR }
        val warnCount = enriched.count { it.severity == StaticIssueSeverity.WARNING }
        return StaticValidationReport(
            filePath = filePath,
            passed = errCount == 0,
            blockingErrorCount = errCount,
            warningCount = warnCount,
            issues = enriched
        )
    }

    fun validatePatchResult(
        filePath: String,
        oldContent: String,
        newContent: String,
        allowContractDrop: Boolean = false,
        allowIdentityChange: Boolean = false,
        requireIndex: Boolean = false
    ): StaticValidationReport {
        val base = validate(filePath = filePath, rawContent = newContent, requireEmbeddedIndex = requireIndex)
        val extraIssues = mutableListOf<StaticValidationIssue>()
        extraIssues += base.issues

        if (!allowContractDrop) {
            AioIndexEngine.validateFeatureContract(oldContent, newContent)?.let { msg ->
                extraIssues += StaticValidationIssue(
                    code = "FEATURE_CONTRACT_VIOLATION",
                    message = msg,
                    severity = StaticIssueSeverity.ERROR
                )
            }
        }
        if (!allowIdentityChange) {
            AioIndexEngine.validateIdentityLock(oldContent, newContent, allowIdentityChange = false)?.let { msg ->
                extraIssues += StaticValidationIssue(
                    code = "IDENTITY_LOCKED",
                    message = msg,
                    severity = StaticIssueSeverity.ERROR
                )
            }
        }
        val errCount = extraIssues.count { it.severity == StaticIssueSeverity.ERROR }
        val warnCount = extraIssues.count { it.severity == StaticIssueSeverity.WARNING }
        return StaticValidationReport(
            filePath = filePath,
            passed = errCount == 0,
            blockingErrorCount = errCount,
            warningCount = warnCount,
            issues = extraIssues.distinctBy { "${it.code}:${it.message}" }
        )
    }

    private val UNDEFINED_SYMBOL_RE = Regex(
        """(?:ReferenceError:\s*([A-Za-z_$][\w$]*)\s+is\s+not\s+defined|([A-Za-z_$][\w$]*)\s+is\s+not\s+(?:defined|a\s+function|iterable)|Cannot\s+(?:read|set)\s+propert(?:y|ies)\s+(?:of\s+undefined|['"]([A-Za-z_$][\w$]*)['"]))""",
        RegexOption.IGNORE_CASE
    )

    fun mapErrorToSymbol(
        filePath: String,
        rawContent: String,
        errorText: String,
        radius: Int = 5
    ): LineSymbolMapping? {
        if (rawContent.isBlank()) return null
        val normalized = ProjectFileCacheRepository.normalizeNewlines(rawContent)
        val lines = normalized.lines()
        if (lines.isEmpty()) return null

        val extractedLn = extractLineNumber(errorText)
        val errIdent = UNDEFINED_SYMBOL_RE.find(errorText)?.let { m ->
            listOf(1, 2, 3).firstNotNullOfOrNull { idx -> m.groupValues.getOrNull(idx)?.takeIf { it.isNotBlank() } }
        }

        // If runtime reported L1 / missing line (common for inline/injected HTML scripts) and an identifier
        // appears in the error text, locate the actual JS line mentioning that identifier.
        val resolvedLn = when {
            extractedLn != null && extractedLn > 1 -> extractedLn
            !errIdent.isNullOrBlank() -> {
                val identRegex = Regex("""\b${Regex.escape(errIdent)}\b""")
                val scriptStart = lines.indexOfFirst { it.contains("<script", ignoreCase = true) }
                val inScriptTag = if (scriptStart >= 0) {
                    val relIdx = lines.drop(scriptStart).indexOfFirst { line ->
                        val trimmed = line.trim()
                        !trimmed.startsWith("<!doctype", ignoreCase = true) &&
                            !trimmed.startsWith("<script", ignoreCase = true) &&
                            identRegex.containsMatchIn(line)
                    }
                    if (relIdx >= 0) scriptStart + relIdx else -1
                } else -1
                val fallbackIdx = if (inScriptTag >= 0) inScriptTag else lines.indexOfFirst { line ->
                    val trimmed = line.trim()
                    !trimmed.startsWith("<!doctype", ignoreCase = true) &&
                        !trimmed.startsWith("<html", ignoreCase = true) &&
                        !trimmed.startsWith("<meta", ignoreCase = true) &&
                        identRegex.containsMatchIn(line)
                }
                if (fallbackIdx >= 0) fallbackIdx + 1 else (extractedLn ?: 1)
            }
            extractedLn != null -> extractedLn
            else -> return null
        }

        val clamped = resolvedLn.coerceIn(1, lines.size)
        val indexDoc = AioIndexEngine.extractEmbeddedIndex(normalized)
            ?: AioIndexEngine.buildIndex(filePath = filePath, rawContent = normalized)
        val matched = indexDoc.entries
            .filter { clamped in it.startLine..it.endLine && it.category != "config.index" && !it.name.startsWith("<!doctype", ignoreCase = true) }
            .minByOrNull { it.endLine - it.startLine }
        val snippet = extractCodeSnippet(normalized, clamped, radius)
        val symbolLabel = matched?.name ?: errIdent ?: "L$clamped"
        return LineSymbolMapping(
            lineNumber = clamped,
            symbolName = symbolLabel,
            category = matched?.category ?: "script.line",
            snippet = snippet
        )
    }

    fun extractCodeSnippet(rawContent: String, centerLine: Int, radius: Int = 5): String {
        val lines = ProjectFileCacheRepository.normalizeNewlines(rawContent).lines()
        if (lines.isEmpty()) return ""
        val clamped = centerLine.coerceIn(1, lines.size)
        val start = (clamped - radius).coerceAtLeast(1)
        val end = (clamped + radius).coerceAtMost(lines.size)
        return (start..end).joinToString("\n") { ln ->
            val marker = if (ln == clamped) ">>" else "  "
            "%s %4d | %s".format(Locale.US, marker, ln, lines[ln - 1])
        }
    }

    fun extractLineNumber(text: String): Int? {
        val m = LINE_FROM_ERROR_REGEX.find(text) ?: return null
        val numStr = listOf(1, 2, 3).firstNotNullOfOrNull { idx ->
            m.groupValues.getOrNull(idx)?.takeIf { it.isNotBlank() }
        }
        return numStr?.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun checkBalancedTagPair(
        content: String,
        tagName: String,
        openRegex: Regex,
        closeRegex: Regex
    ): StaticValidationIssue? {
        val selfClosingRegex = Regex("""<$tagName\b[^>]*/\s*>""", RegexOption.IGNORE_CASE)
        val selfClosing = selfClosingRegex.findAll(content).count()
        val rawOpens = openRegex.findAll(content).count()
        val opens = (rawOpens - selfClosing).coerceAtLeast(0)
        val closes = closeRegex.findAll(content).count()
        return if (opens > closes) {
            StaticValidationIssue(
                code = "UNCLOSED_${tagName.uppercase(Locale.ROOT)}",
                message = "Found $opens <$tagName> block(s) but only $closes </$tagName> closing tag(s).",
                severity = StaticIssueSeverity.ERROR,
                lineNumber = content.lines().size
            )
        } else null
    }

    private fun stripNonMarkupRegions(html: String): String {
        val withoutComments = html.replace(Regex("""<!--[\s\S]*?-->"""), " ")
        return withoutComments
            .replace(Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<pre\b[^>]*>[\s\S]*?</pre>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<code\b[^>]*>[\s\S]*?</code>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<textarea\b[^>]*>[\s\S]*?</textarea>""", RegexOption.IGNORE_CASE), " ")
    }

    private fun checkMalformedTagQuotes(html: String): StaticValidationIssue? {
        val lines = html.lines()
        val attrStart = Regex("""<\w+[^>]*\b(?:id|class|onclick|onchange)\s*=\s*["'][^"'\n<>]*$""")
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("<") && !trimmed.contains("aio-index") && attrStart.containsMatchIn(trimmed)) {
                return StaticValidationIssue(
                    code = "MALFORMED_ATTR_QUOTE",
                    message = "Unclosed quote inside HTML attribute on line ${idx + 1}.",
                    severity = StaticIssueSeverity.ERROR,
                    lineNumber = idx + 1
                )
            }
        }
        return null
    }
}
