package com.example.engine

enum class AuditSeverity {
    ERROR,
    WARNING
}

data class ArkAuditIssue(
    val ruleId: String,
    val line: Int,
    val message: String,
    val severity: AuditSeverity
)

data class ArkAuditReport(
    val passed: Boolean,
    val issues: List<ArkAuditIssue>,
    val summary: String,
    val repairAttemptsUsed: Int = 0,
    val transpiledJsPreview: String = ""
) {
    fun formatDiagnostics(): String = issues.joinToString("\n") { issue ->
        "[${issue.severity.name} ${issue.ruleId} L${issue.line}] ${issue.message}"
    }
}

/**
 * 100% self-contained in-app TypeScript Ark Audit Stack + ES2020 Transpiler.
 * Runs purely inside AIO Mobile with zero external compiler binaries or network calls.
 */
object ArkAuditEngine {

    private val AS_ANY_REGEX = Regex("""\bas\s+any\b""")
    private val COLON_ANY_REGEX = Regex(""":\s*any\b""")
    private val TS_SUPPRESS_REGEX = Regex("""@ts-(?:ignore|nocheck)\b""")
    private val EVAL_REGEX = Regex("""\beval\s*\(|\bnew\s+Function\s*\(""")
    private val DOC_WRITE_REGEX = Regex("""\bdocument\.write\s*\(""")
    private val INFINITE_LOOP_REGEX = Regex("""\bwhile\s*\(\s*true\s*\)|\bfor\s*\(\s*;\s*;\s*\)""")
    private val EMPTY_CATCH_REGEX = Regex("""\bcatch\s*(?:\([^)]*\))?\s*\{\s*\}""")
    private val IMPORT_FROM_REGEX = Regex("""^\s*import\s+(.+?)\s+from\s+['"]([^'"]+)['"]\s*;?\s*$""")

    fun looksLikeTypeScriptOrSdk(code: String): Boolean {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.contains("<html", ignoreCase = true) || trimmed.contains("<!doctype", ignoreCase = true)) {
            return false
        }
        return trimmed.contains("@aio/") ||
            Regex("""\b(?:interface|type|enum)\s+[A-Za-z_$]""").containsMatchIn(trimmed) ||
            Regex("""(?:const|let|var)\s+[A-Za-z_$][A-Za-z0-9_$]*\s*:\s*(?:number|string|boolean|void|[A-Z][A-Za-z0-9_$]*)""").containsMatchIn(trimmed) ||
            Regex("""\([A-Za-z_$][A-Za-z0-9_$]*\??\s*:\s*(?:number|string|boolean|void|[A-Z][A-Za-z0-9_$]*)""").containsMatchIn(trimmed)
    }

    fun auditTypeScript(source: String): ArkAuditReport {
        val issues = mutableListOf<ArkAuditIssue>()
        val lines = source.replace("\r\n", "\n").lines()
        val maskedLines = stripStringsAndCommentsByLine(source).lines()

        lines.forEachIndexed { idx, rawLine ->
            val lineNum = idx + 1
            val cleanLine = maskedLines.getOrElse(idx) { rawLine }

            if (TS_SUPPRESS_REGEX.containsMatchIn(rawLine)) {
                issues += ArkAuditIssue("no-ts-suppress", lineNum, "Avoid @ts-ignore / @ts-nocheck suppressions.", AuditSeverity.ERROR)
            }
            if (AS_ANY_REGEX.containsMatchIn(cleanLine) || COLON_ANY_REGEX.containsMatchIn(cleanLine)) {
                issues += ArkAuditIssue("no-explicit-any", lineNum, "Replace `any` with an explicit interface, union, or concrete type.", AuditSeverity.ERROR)
            }
            if (EVAL_REGEX.containsMatchIn(cleanLine)) {
                issues += ArkAuditIssue("no-dynamic-eval", lineNum, "eval() and new Function() are blocked in Ark sandboxes.", AuditSeverity.ERROR)
            }
            if (DOC_WRITE_REGEX.containsMatchIn(cleanLine)) {
                issues += ArkAuditIssue("no-document-write", lineNum, "Use DOM/Canvas nodes instead of document.write().", AuditSeverity.ERROR)
            }
            if (INFINITE_LOOP_REGEX.containsMatchIn(cleanLine)) {
                issues += ArkAuditIssue("no-unbounded-loop", lineNum, "Use @aio/game loop((dt) => ...) instead of while(true) / for(;;).", AuditSeverity.ERROR)
            }
            if (EMPTY_CATCH_REGEX.containsMatchIn(cleanLine)) {
                issues += ArkAuditIssue("no-empty-catch", lineNum, "Handle or log caught errors instead of leaving catch {} empty.", AuditSeverity.WARNING)
            }

            IMPORT_FROM_REGEX.find(rawLine)?.let { m ->
                val clause = m.groupValues[1].trim()
                val pkg = m.groupValues[2].trim()
                if (pkg.startsWith("@aio/")) {
                    val allowed = ArkSdkCatalog.KNOWN_EXPORTS[pkg]
                    if (allowed == null) {
                        issues += ArkAuditIssue("unknown-aio-pkg", lineNum, "Unknown SDK package '$pkg'. Available: ${ArkSdkCatalog.KNOWN_EXPORTS.keys.joinToString()}", AuditSeverity.ERROR)
                    } else if (clause.startsWith("{") && clause.endsWith("}")) {
                        val inner = clause.removePrefix("{").removeSuffix("}")
                        inner.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { spec ->
                            if (!spec.startsWith("type ")) {
                                val importedName = spec.substringBefore(" as ").trim()
                                if (importedName.isNotEmpty() && importedName !in allowed) {
                                    issues += ArkAuditIssue(
                                        "unknown-aio-symbol",
                                        lineNum,
                                        "'$importedName' is not exported by $pkg. Exports: ${allowed.joinToString()}",
                                        AuditSeverity.ERROR
                                    )
                                }
                            }
                        }
                    }
                } else {
                    issues += ArkAuditIssue("unbundled-import", lineNum, "External import '$pkg' is unavailable offline; use bundled @aio/* packages.", AuditSeverity.WARNING)
                }
            }
        }

        // Balance check across masked source
        val balanceIssue = checkDelimiterBalance(source)
        if (balanceIssue != null) issues += balanceIssue

        val transpiled = transpileTypeScriptToJs(source)
        val hasError = issues.any { it.severity == AuditSeverity.ERROR }
        val errorCount = issues.count { it.severity == AuditSeverity.ERROR }
        val warnCount = issues.count { it.severity == AuditSeverity.WARNING }
        val summary = when {
            issues.isEmpty() -> "Audit passed (0 errors · @aio/* & strict guards verified)"
            !hasError -> "Audit passed with $warnCount warning(s)"
            else -> "Audit failed ($errorCount error(s), $warnCount warning(s))"
        }
        return ArkAuditReport(
            passed = !hasError,
            issues = issues,
            summary = summary,
            transpiledJsPreview = transpiled
        )
    }

    fun transpileTypeScriptToJs(tsSource: String): String {
        val normalized = tsSource.replace("\r\n", "\n")
        val afterImports = rewriteAioImports(normalized)
        val afterEnums = rewriteEnums(afterImports)
        val afterInterfaces = stripInterfacesAndTypeAliases(afterEnums)
        val afterModifiers = stripExportsAndAccessModifiers(afterInterfaces)
        val afterGenericsAndTypes = stripTypeAnnotationsAndAsCasts(afterModifiers)
        return afterGenericsAndTypes.trim()
    }

    private fun rewriteAioImports(source: String): String {
        return source.lines().joinToString("\n") { line ->
            val match = IMPORT_FROM_REGEX.find(line) ?: return@joinToString line
            val clause = match.groupValues[1].trim()
            val pkg = match.groupValues[2].trim()
            if (pkg.startsWith("@aio/")) {
                if (clause.startsWith("{") && clause.endsWith("}")) {
                    val items = clause.removePrefix("{").removeSuffix("}")
                        .split(',')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("type ") }
                        .map { spec ->
                            if (spec.contains(" as ")) {
                                val parts = spec.split(Regex("\\s+as\\s+"), limit = 2)
                                "${parts[0].trim()}: ${parts[1].trim()}"
                            } else {
                                spec
                            }
                        }
                    if (items.isEmpty()) {
                        "// type-only import from $pkg"
                    } else {
                        "const { ${items.joinToString(", ")} } = (window.__aioModules && window.__aioModules['$pkg']) || {};"
                    }
                } else {
                    "const $clause = (window.__aioModules && window.__aioModules['$pkg']) || {};"
                }
            } else {
                "// skipped external import: $pkg"
            }
        }
    }

    private fun rewriteEnums(source: String): String {
        val enumRegex = Regex("""(?:export\s+)?(?:const\s+)?enum\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*\{([^}]*)\}""")
        return enumRegex.replace(source) { m ->
            val name = m.groupValues[1]
            val body = m.groupValues[2]
            var nextNum = 0
            val pairs = body.split(',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { entry ->
                if (entry.contains('=')) {
                    val k = entry.substringBefore('=').trim()
                    val v = entry.substringAfter('=').trim()
                    v.toIntOrNull()?.let { nextNum = it + 1 }
                    "$k: $v"
                } else {
                    val k = entry
                    val assigned = nextNum++
                    "$k: $assigned"
                }
            }
            "const $name = { ${pairs.joinToString(", ")} };"
        }
    }

    private fun stripInterfacesAndTypeAliases(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        val n = source.length
        while (i < n) {
            val atLineStart = (i == 0 || source[i - 1] == '\n')
            if (atLineStart) {
                val slice = source.substring(i)
                val ifaceMatch = Regex("""^[ \t]*(?:export\s+)?interface\s+[A-Za-z_$][A-Za-z0-9_$]*(?:<[^>]+>)?(?:\s+extends\s+[^{]+)?\s*\{""").find(slice)
                if (ifaceMatch != null) {
                    var j = i + ifaceMatch.value.length
                    var depth = 1
                    while (j < n && depth > 0) {
                        val c = source[j]
                        if (c == '{') depth++ else if (c == '}') depth--
                        j++
                    }
                    i = j
                    continue
                }
                val typeMatch = Regex("""^[ \t]*(?:export\s+)?type\s+[A-Za-z_$][A-Za-z0-9_$]*(?:<[^>]+>)?\s*=""").find(slice)
                if (typeMatch != null) {
                    var j = i + typeMatch.value.length
                    var braceDepth = 0
                    var parenDepth = 0
                    while (j < n) {
                        val c = source[j]
                        when (c) {
                            '{' -> braceDepth++
                            '}' -> if (braceDepth > 0) braceDepth--
                            '(' -> parenDepth++
                            ')' -> if (parenDepth > 0) parenDepth--
                            ';' -> if (braceDepth == 0 && parenDepth == 0) { j++; break }
                            '\n' -> if (braceDepth == 0 && parenDepth == 0) break
                        }
                        j++
                    }
                    i = j
                    continue
                }
            }
            out.append(source[i])
            i++
        }
        return out.toString()
    }

    private fun stripExportsAndAccessModifiers(source: String): String {
        var res = source
            .replace(Regex("""(?m)^([ \t]*)export\s+default\s+"""), "$1")
            .replace(Regex("""(?m)^([ \t]*)export\s+(?=(?:const|let|var|function|async|class)\b)"""), "$1")
        res = res.replace(Regex("""\b(?:public|private|protected|readonly)\s+(?=[A-Za-z_$])"""), "")
        return res
    }

    private fun stripTypeAnnotationsAndAsCasts(source: String): String {
        // 1. Variable declaration types: `const x: Foo<Bar> = ...;` or `let x: number;`
        var res = stripVarDeclarationTypes(source)
        // 2. Function & arrow parameter types + return types
        res = stripFunctionParamAndReturnTypes(res)
        // 3. `as Type` assertions outside strings/comments
        res = stripAsTypeAssertions(res)
        // 4. Generic calls `fn<Type>(...)` or `function fn<T>(...)`
        res = res.replace(Regex("""(\bfunction\s+[A-Za-z_$][A-Za-z0-9_$]*)\s*<[^>\n]+>(?=\s*\()"""), "$1")
        return res
    }

    private fun stripVarDeclarationTypes(source: String): String {
        val declRegex = Regex("""(\b(?:const|let|var)\s+(?:\{[^}]+\}|\[[^\]]+\]|[A-Za-z_$][A-Za-z0-9_$]*))\s*:\s*""")
        val out = StringBuilder(source.length)
        var pos = 0
        for (m in declRegex.findAll(source)) {
            if (m.range.first < pos) continue
            if (isInsideStringOrComment(source, m.range.first)) continue
            out.append(source, pos, m.range.first)
            out.append(m.groupValues[1])
            var j = m.range.last + 1
            var brace = 0
            var paren = 0
            var bracket = 0
            var angle = 0
            while (j < source.length) {
                val c = source[j]
                if (c == '<') angle++
                else if (c == '>' && angle > 0) angle--
                else if (c == '{') brace++
                else if (c == '}' && brace > 0) brace--
                else if (c == '(') paren++
                else if (c == ')' && paren > 0) paren--
                else if (c == '[') bracket++
                else if (c == ']' && bracket > 0) bracket--
                else if (brace == 0 && paren == 0 && bracket == 0 && angle == 0) {
                    if (c == '=' || c == ';' || c == '\n' || c == ',') {
                        if (c == '=') out.append(' ')
                        break
                    }
                }
                j++
            }
            pos = j
        }
        if (pos < source.length) out.append(source, pos, source.length)
        return out.toString()
    }

    private fun stripFunctionParamAndReturnTypes(source: String): String {
        // Handle parameter `: Type` and `): ReturnType =>` / `): ReturnType {`
        val out = StringBuilder(source.length)
        var i = 0
        val n = source.length
        while (i < n) {
            val c = source[i]
            if (c == '\'' || c == '"' || c == '`') {
                val end = scanQuotedEnd(source, i)
                out.append(source, i, end)
                i = end
                continue
            }
            if (c == '/' && i + 1 < n && source[i + 1] == '/') {
                val nl = source.indexOf('\n', i).let { if (it < 0) n else it }
                out.append(source, i, nl)
                i = nl
                continue
            }
            if (c == '/' && i + 1 < n && source[i + 1] == '*') {
                val close = source.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                out.append(source, i, close)
                i = close
                continue
            }

            if (c == '(' && looksLikeParamList(source, i)) {
                val closeIdx = findMatchingParen(source, i)
                if (closeIdx > i) {
                    val paramInner = source.substring(i + 1, closeIdx)
                    out.append('(').append(cleanParamInner(paramInner)).append(')')
                    i = closeIdx + 1
                    // Optional return type `: ReturnType` before `{` or `=>`
                    val rest = source.substring(i)
                    val retMatch = Regex("""^\s*:\s*""").find(rest)
                    if (retMatch != null) {
                        var j = i + retMatch.value.length
                        var b = 0; var p = 0; var br = 0; var ang = 0
                        while (j < n) {
                            val rc = source[j]
                            if (rc == '<') ang++
                            else if (rc == '>' && source.getOrNull(j - 1) != '=' && ang > 0) ang--
                            else if (rc == '{') {
                                if (b == 0 && p == 0 && br == 0 && ang == 0) break
                                b++
                            } else if (rc == '}' && b > 0) b--
                            else if (rc == '(') p++
                            else if (rc == ')' && p > 0) p--
                            else if (rc == '[') br++
                            else if (rc == ']' && br > 0) br--
                            else if (rc == '=' && source.getOrNull(j + 1) == '>' && b == 0 && p == 0 && br == 0 && ang == 0) {
                                break
                            }
                            j++
                        }
                        if (j < n) {
                            out.append(' ')
                            i = j
                        }
                    }
                    continue
                }
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun looksLikeParamList(source: String, openIdx: Int): Boolean {
        val closeIdx = findMatchingParen(source, openIdx)
        if (closeIdx <= openIdx) return false
        var j = closeIdx + 1
        while (j < source.length && source[j].isWhitespace()) j++
        if (j < source.length && source[j] == ':') return true
        if (j + 1 < source.length && source[j] == '=' && source[j + 1] == '>') return true
        // Also check `function foo(...) {`
        val before = source.substring((openIdx - 60).coerceAtLeast(0), openIdx)
        return Regex("""\bfunction\s+[A-Za-z_$][A-Za-z0-9_$]*\s*$""").containsMatchIn(before) &&
            (j < source.length && source[j] == '{')
    }

    private fun cleanParamInner(inner: String): String {
        if (!inner.contains(':')) return inner
        val out = StringBuilder(inner.length)
        var i = 0
        while (i < inner.length) {
            val c = inner[i]
            if (c == '?' && i + 1 < inner.length && (inner[i + 1] == ':' || inner[i + 1] == ',' || inner[i + 1].isWhitespace())) {
                i++
                continue
            }
            if (c == ':') {
                // Skip type until top-level `,` or `=`
                var j = i + 1
                var b = 0; var p = 0; var br = 0; var ang = 0
                while (j < inner.length) {
                    val tc = inner[j]
                    if (tc == '<') ang++
                    else if (tc == '>' && inner.getOrNull(j - 1) != '=' && ang > 0) ang--
                    else if (tc == '{') b++
                    else if (tc == '}' && b > 0) b--
                    else if (tc == '(') p++
                    else if (tc == ')' && p > 0) p--
                    else if (tc == '[') br++
                    else if (tc == ']' && br > 0) br--
                    else if (b == 0 && p == 0 && br == 0 && ang == 0 && (tc == ',' || tc == '=')) {
                        if (tc == '=') out.append(' ')
                        break
                    }
                    j++
                }
                i = j
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun stripAsTypeAssertions(source: String): String {
        val asRegex = Regex("""(?<![A-Za-z0-9_$])as\s+(?:const\b|[A-Za-z_$][A-Za-z0-9_$.<>|\[\]\s&{}]*)(?=[,;)\]}\n])""")
        val out = StringBuilder(source.length)
        var pos = 0
        for (m in asRegex.findAll(source)) {
            if (m.range.first < pos) continue
            if (isInsideStringOrComment(source, m.range.first)) continue
            out.append(source, pos, m.range.first)
            pos = m.range.last + 1
        }
        if (pos < source.length) out.append(source, pos, source.length)
        return out.toString()
    }

    private fun findMatchingParen(source: String, openIdx: Int): Int {
        var depth = 0
        var i = openIdx
        while (i < source.length) {
            val c = source[i]
            if (c == '\'' || c == '"' || c == '`') {
                i = scanQuotedEnd(source, i)
                continue
            }
            if (c == '(') depth++
            else if (c == ')') {
                depth--
                if (depth == 0) return i
            }
            i++
        }
        return -1
    }

    private fun scanQuotedEnd(source: String, start: Int): Int {
        val quote = source[start]
        var i = start + 1
        while (i < source.length) {
            val c = source[i]
            if (c == '\\') {
                i += 2
                continue
            }
            if (c == quote) return i + 1
            i++
        }
        return source.length
    }

    private fun isInsideStringOrComment(source: String, targetIndex: Int): Boolean {
        var i = 0
        while (i < targetIndex && i < source.length) {
            val c = source[i]
            when {
                c == '\'' || c == '"' || c == '`' -> {
                    val end = scanQuotedEnd(source, i)
                    if (targetIndex < end) return true
                    i = end
                }
                c == '/' && i + 1 < source.length && source[i + 1] == '/' -> {
                    val nl = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                    if (targetIndex <= nl) return true
                    i = nl + 1
                }
                c == '/' && i + 1 < source.length && source[i + 1] == '*' -> {
                    val close = source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 }
                    if (targetIndex < close) return true
                    i = close
                }
                else -> i++
            }
        }
        return false
    }

    private fun stripStringsAndCommentsByLine(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        while (i < source.length) {
            val c = source[i]
            when {
                c == '\'' || c == '"' || c == '`' -> {
                    val end = scanQuotedEnd(source, i)
                    for (k in i until end) out.append(if (source[k] == '\n') '\n' else ' ')
                    i = end
                }
                c == '/' && i + 1 < source.length && source[i + 1] == '/' -> {
                    val nl = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                    for (k in i until nl) out.append(' ')
                    i = nl
                }
                c == '/' && i + 1 < source.length && source[i + 1] == '*' -> {
                    val close = source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 }
                    for (k in i until close) out.append(if (source[k] == '\n') '\n' else ' ')
                    i = close
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun checkDelimiterBalance(source: String): ArkAuditIssue? {
        val stack = ArrayDeque<Pair<Char, Int>>()
        var line = 1
        var i = 0
        while (i < source.length) {
            val c = source[i]
            when {
                c == '\n' -> line++
                c == '\'' || c == '"' || c == '`' -> {
                    val end = scanQuotedEnd(source, i)
                    if (end == source.length && source.lastOrNull() != c) {
                        return ArkAuditIssue("unterminated-string", line, "Unterminated string or template literal.", AuditSeverity.ERROR)
                    }
                    for (k in i until end) if (source[k] == '\n') line++
                    i = end
                    continue
                }
                c == '/' && i + 1 < source.length && source[i + 1] == '/' -> {
                    val nl = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                    i = nl
                    continue
                }
                c == '/' && i + 1 < source.length && source[i + 1] == '*' -> {
                    val close = source.indexOf("*/", i + 2)
                    if (close < 0) return ArkAuditIssue("unterminated-comment", line, "Unterminated /* block comment.", AuditSeverity.ERROR)
                    for (k in i until close + 2) if (source[k] == '\n') line++
                    i = close + 2
                    continue
                }
                c == '{' || c == '(' || c == '[' -> stack.addLast(c to line)
                c == '}' || c == ')' || c == ']' -> {
                    val expected = when (c) {
                        '}' -> '{'
                        ')' -> '('
                        else -> '['
                    }
                    val top = stack.removeLastOrNull()
                    if (top == null || top.first != expected) {
                        return ArkAuditIssue("syntax-balance", line, "Unexpected closing '$c' with no matching '$expected'.", AuditSeverity.ERROR)
                    }
                }
            }
            i++
        }
        val leftover = stack.lastOrNull()
        return if (leftover != null) {
            ArkAuditIssue("syntax-balance", leftover.second, "Unclosed '${leftover.first}' opened at line ${leftover.second}.", AuditSeverity.ERROR)
        } else null
    }
}
