package com.example.engine

enum class AuditSeverity {
    INFO,
    WARNING,
    ERROR
}

data class CodeAuditIssue(
    val severity: AuditSeverity,
    val message: String,
    val line: Int = 1,
    val ruleId: String = ""
)

data class CodeAuditReport(
    val passed: Boolean,
    val issues: List<CodeAuditIssue> = emptyList(),
    val repairAttemptsUsed: Int = 0,
    val summary: String = if (passed) "OK" else "${issues.count { it.severity == AuditSeverity.ERROR }} error(s)",
    val transpiledJsPreview: String = ""
) {
    fun formatDiagnostics(): String = if (issues.isEmpty()) {
        "No syntax or structural issues found."
    } else {
        issues.joinToString("\n") { "- [${it.severity}] L${it.line}: ${it.message}" }
    }
}

/**
 * Lightweight syntax & TypeScript auditor backing Studio checks and AIO quality gates.
 */
object CodeSyntaxAuditor {

    private val TS_HINT_REGEX = Regex(
        """(?:^|[;\n{])\s*(?:export\s+)?interface\s+[A-Z]\w*\s*(?:extends\s+[^{]+)?\{|(?:^|[;\n{])\s*(?:export\s+)?type\s+[A-Z]\w*\s*=|\b(?:export\s+)?(?:function|const|let|var)\s+\w+\s*:\s*[A-Za-z_][A-Za-z0-9_<>\[\]|.]*\s*=|\bas\s+[A-Z][A-Za-z0-9_<>\[\]|.]*"""
    )

    private data class CodeMaskResult(val masked: String, val segments: List<String>)

    private fun maskStringsAndComments(source: String): CodeMaskResult {
        val out = StringBuilder(source.length)
        val segments = mutableListOf<String>()
        var i = 0
        val n = source.length
        while (i < n) {
            val c = source[i]
            val next = if (i + 1 < n) source[i + 1] else '\u0000'
            when {
                c == '/' && next == '/' -> {
                    val start = i
                    i += 2
                    while (i < n && source[i] != '\n') i++
                    val idx = segments.size
                    segments += source.substring(start, i)
                    out.append("__AIO_MASK_${idx}__")
                }
                c == '/' && next == '*' -> {
                    val start = i
                    val end = source.indexOf("*/", i + 2)
                    i = if (end < 0) n else end + 2
                    val idx = segments.size
                    segments += source.substring(start, i)
                    out.append("__AIO_MASK_${idx}__")
                }
                c == '\'' || c == '"' -> {
                    val quote = c
                    val start = i
                    i++
                    while (i < n) {
                        val ch = source[i]
                        if (ch == '\\') {
                            i += if (i + 2 < n && source[i + 1] == '\r' && source[i + 2] == '\n') 3 else 2
                            continue
                        }
                        i++
                        if (ch == quote || ch == '\n') break
                    }
                    val idx = segments.size
                    segments += source.substring(start, i)
                    out.append("__AIO_MASK_${idx}__")
                }
                c == '`' -> {
                    val start = i
                    i++
                    while (i < n) {
                        val ch = source[i]
                        if (ch == '\\') {
                            i += 2
                            continue
                        }
                        i++
                        if (ch == '`') break
                    }
                    val idx = segments.size
                    segments += source.substring(start, i)
                    out.append("__AIO_MASK_${idx}__")
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return CodeMaskResult(out.toString(), segments)
    }

    private fun unmaskStringsAndComments(masked: String, segments: List<String>): String {
        if (segments.isEmpty()) return masked
        return Regex("""__AIO_MASK_(\d+)__""").replace(masked) { m ->
            val idx = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            segments.getOrNull(idx) ?: m.value
        }
    }

    fun looksLikeTypeScript(code: String): Boolean {
        if (code.isBlank()) return false
        val stripped = maskStringsAndComments(code).masked
        return TS_HINT_REGEX.containsMatchIn(stripped)
    }

    fun transpileTypeScriptToJs(code: String): String {
        if (code.isBlank()) return ""
        val mask = maskStringsAndComments(code)
        // 1. Strip `interface Name { ... }` blocks (single-line or multi-line, balanced braces)
        var out = stripBalancedDeclarations(mask.masked, Regex("""\b(?:export\s+)?interface\s+[A-Za-z_]\w*(?:\s+extends\s+[^{]+)?\s*\{"""))
        // 2. Strip `type Name = ...;` statements
        out = out.replace(Regex("""(?:^|[;\n])\s*(?:export\s+)?type\s+[A-Za-z_]\w*\s*=[^;\n]+;?"""), "")
        // 3. Strip `as Type` assertions (safe now because string literals and comments are masked)
        out = out.replace(Regex("""\s+as\s+[A-Z][A-Za-z0-9_<>\[\]|.]*"""), "")
        // 4. Strip typed function declarations: `function foo(a: T): { ... } {` or `function foo(a: T): R {`
        out = out.replace(Regex("""(\bfunction\s+[A-Za-z_]\w*\s*\(([^)]*)\))\s*:\s*(?:\{[^{}]*\}|[A-Za-z0-9_<>\[\]|.?,\s]+?)(?=\s*\{)""")) { m ->
            val header = m.groupValues[1]
            val params = m.groupValues[2]
            header.replace("($params)", "(${stripParamTypes(params)})")
        }
        // 5. Strip typed arrow functions: `(v: number): number =>`
        out = out.replace(Regex("""\(([^()]*)\)\s*:\s*[A-Za-z0-9_<>\[\]|.?,\s]+?(?=\s*=>)""")) { m ->
            "(${stripParamTypes(m.groupValues[1])})"
        }
        // 6. Strip untyped-return function param annotations: `function foo(a: number) {`
        out = out.replace(Regex("""(\bfunction\s+[A-Za-z_]\w*\s*)\(([^)]*)\)""")) { m ->
            "${m.groupValues[1]}(${stripParamTypes(m.groupValues[2])})"
        }
        // 7. Strip `let|const|var x: Type =` annotations (allowing 0+ spaces around `=`)
        out = out.replace(Regex("""(\b(?:let|const|var)\s+[A-Za-z_]\w*)\s*:\s*[A-Za-z0-9_<>\[\]|.?,\s]+?(?=\s*=)"""), "$1")
        // 8. Strip class field annotations: `    x: number = 0;` (avoiding ternary `a ? b : c` and object literals `{ k: v }`)
        out = out.replace(Regex("""(^\s*(?:public|private|protected|readonly\s+)?[A-Za-z_]\w*)\s*:\s*[A-Za-z_][A-Za-z0-9_<>\[\]|.?]*(?=\s*(?:=|;))""", RegexOption.MULTILINE)) { m ->
            val prefix = m.groupValues[1]
            if (prefix.trimStart().startsWith("case ") || prefix.trimStart().startsWith("default")) m.value else prefix
        }
        return unmaskStringsAndComments(out, mask.segments)
    }

    private fun stripParamTypes(params: String): String {
        if (params.isBlank() || !params.contains(':')) return params
        return params.split(',').joinToString(", ") { part ->
            val trimmed = part.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx >= 0) {
                val lhs = trimmed.substring(0, eqIdx).substringBefore(':').trim().removeSuffix("?")
                val rhs = trimmed.substring(eqIdx + 1).trim()
                "$lhs = $rhs"
            } else {
                trimmed.substringBefore(':').trim().removeSuffix("?")
            }
        }
    }

    private fun stripBalancedDeclarations(source: String, headerRegex: Regex): String {
        val sb = StringBuilder(source.length)
        var cursor = 0
        while (cursor < source.length) {
            val m = headerRegex.find(source, cursor) ?: break
            sb.append(source, cursor, m.range.first)
            var depth = 1
            var i = m.range.last + 1
            while (i < source.length && depth > 0) {
                when (source[i]) {
                    '{' -> depth++
                    '}' -> depth--
                }
                i++
            }
            while (i < source.length && (source[i] == ';' || source[i] == ' ')) i++
            cursor = i
        }
        sb.append(source, cursor, source.length)
        return sb.toString()
    }

    fun auditHtmlGame(htmlContent: String): CodeAuditReport {
        val issues = mutableListOf<CodeAuditIssue>()
        if (htmlContent.isBlank()) {
            issues += CodeAuditIssue(AuditSeverity.ERROR, "Empty HTML content.", 1)
            return CodeAuditReport(passed = false, issues = issues)
        }
        val scripts = Regex("""<script\b[^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
            .findAll(htmlContent)
        scripts.forEach { m ->
            val body = m.groupValues[1]
            val startLine = htmlContent.substring(0, m.range.first).count { it == '\n' } + 1
            checkBalancedBraces(body, startLine)?.let { issues += it }
        }
        val passed = issues.none { it.severity == AuditSeverity.ERROR }
        return CodeAuditReport(passed = passed, issues = issues)
    }

    fun auditTypeScript(code: String, workspacePaths: Set<String> = emptySet()): CodeAuditReport {
        val issues = mutableListOf<CodeAuditIssue>()
        if (code.isBlank()) {
            issues += CodeAuditIssue(AuditSeverity.ERROR, "TypeScript source is empty.", 1, ruleId = "non-empty")
            return CodeAuditReport(passed = false, issues = issues)
        }
        checkBalancedBraces(code, 1)?.let { issues += it.copy(ruleId = "syntax-balance") }
        code.lines().forEachIndexed { idx, line ->
            val ln = idx + 1
            if (Regex("""@ts-(?:ignore|nocheck|expect-error)\b""").containsMatchIn(line)) {
                issues += CodeAuditIssue(AuditSeverity.ERROR, "TypeScript suppression directive is not allowed.", ln, ruleId = "no-ts-suppress")
            }
            if (Regex("""(?::\s*any\b|\bas\s+any\b)""").containsMatchIn(line)) {
                issues += CodeAuditIssue(AuditSeverity.ERROR, "Explicit 'any' type is disallowed; use concrete types or unknown.", ln, ruleId = "no-explicit-any")
            }
            if (Regex("""\b(?:eval\s*\(|new\s+Function\s*\()""").containsMatchIn(line)) {
                issues += CodeAuditIssue(AuditSeverity.ERROR, "Dynamic code execution (eval/Function) is disallowed.", ln, ruleId = "no-dynamic-eval")
            }
            if (Regex("""\bwhile\s*\(\s*true\s*\)""").containsMatchIn(line)) {
                issues += CodeAuditIssue(AuditSeverity.ERROR, "Unbounded while(true) loop risks freezing the WebView.", ln, ruleId = "no-unbounded-loop")
            }
        }
        if (workspacePaths.isNotEmpty()) {
            Regex("""^\s*import\s+.+?\s+from\s+["'](\.{1,2}/[^"']+)["']""", RegexOption.MULTILINE)
                .findAll(code).forEach { m ->
                    val ref = m.groupValues[1].trim().removePrefix("./")
                    val exists = workspacePaths.any { it.endsWith(ref, true) || it.endsWith("$ref.ts", true) || it.endsWith("$ref.js", true) }
                    if (!exists) {
                        val ln = code.substring(0, m.range.first).count { it == '\n' } + 1
                        issues += CodeAuditIssue(AuditSeverity.WARNING, "Unresolved relative import '$ref'.", ln, ruleId = "unresolved-import")
                    }
                }
        }
        val transpiled = transpileTypeScriptToJs(code)
        return CodeAuditReport(
            passed = issues.none { it.severity == AuditSeverity.ERROR },
            issues = issues,
            transpiledJsPreview = transpiled.take(600)
        )
    }

    private fun checkBalancedBraces(source: String, baseLine: Int): CodeAuditIssue? {
        var balance = 0
        var line = baseLine
        var inSingle = false
        var inDouble = false
        var inTemplate = false
        var inLineComment = false
        var inBlockComment = false
        var i = 0
        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            if (c == '\n') {
                line++
                inLineComment = false
            }
            if (inLineComment) {
                i++
                continue
            }
            if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (inSingle || inDouble || inTemplate) {
                if (c == '\\') {
                    i += 2
                    continue
                }
                when {
                    inSingle && c == '\'' -> inSingle = false
                    inDouble && c == '"' -> inDouble = false
                    inTemplate && c == '`' -> inTemplate = false
                }
                i++
                continue
            }
            if (c == '/' && next == '/') {
                inLineComment = true
                i += 2
                continue
            }
            if (c == '/' && next == '*') {
                inBlockComment = true
                i += 2
                continue
            }
            when (c) {
                '\'' -> inSingle = true
                '"' -> inDouble = true
                '`' -> inTemplate = true
                '{' -> balance++
                '}' -> {
                    balance--
                    if (balance < 0) return CodeAuditIssue(AuditSeverity.ERROR, "Unexpected extra '}' brace.", line)
                }
            }
            i++
        }
        return if (balance > 0) CodeAuditIssue(AuditSeverity.ERROR, "Unclosed '{' brace.", baseLine) else null
    }
}
