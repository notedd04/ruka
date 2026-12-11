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
 * Supports both single-file sketches and multi-file workspace game modules with
 * zero external compiler binaries or network calls.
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
    private val SIDE_EFFECT_IMPORT_REGEX = Regex("""^\s*import\s+['"]([^'"]+)['"]\s*;?\s*$""")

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

    fun auditTypeScript(source: String, workspacePaths: Set<String> = emptySet()): ArkAuditReport {
        val issues = mutableListOf<ArkAuditIssue>()
        val lines = source.replace("\r\n", "\n").lines()
        val maskedLines = stripStringsAndCommentsByLine(source).lines()
        val normalizedWorkspace = workspacePaths.map { normalizeModulePath(it) }.toSet()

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
                when {
                    pkg.startsWith("@aio/") -> {
                        val allowed = ArkSdkCatalog.KNOWN_EXPORTS[pkg]
                        if (allowed == null) {
                            issues += ArkAuditIssue(
                                "unknown-aio-pkg",
                                lineNum,
                                "Unknown SDK package '$pkg'. Available: ${ArkSdkCatalog.KNOWN_EXPORTS.keys.joinToString()}",
                                AuditSeverity.ERROR
                            )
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
                    }
                    pkg.startsWith("./") || pkg.startsWith("../") -> {
                        if (normalizedWorkspace.isNotEmpty()) {
                            val targetStem = pkg.substringAfterLast('/').removeSuffix(".ts").removeSuffix(".js").removeSuffix(".json")
                            val found = normalizedWorkspace.any { candidate ->
                                val candStem = candidate.substringAfterLast('/').removeSuffix(".ts").removeSuffix(".js").removeSuffix(".json")
                                candStem.equals(targetStem, ignoreCase = true)
                            }
                            if (!found) {
                                issues += ArkAuditIssue(
                                    "missing-local-module",
                                    lineNum,
                                    "Relative import '$pkg' was not found in the current workspace files.",
                                    AuditSeverity.WARNING
                                )
                            }
                        }
                    }
                    else -> {
                        issues += ArkAuditIssue(
                            "unbundled-import",
                            lineNum,
                            "External import '$pkg' is unavailable offline; use bundled @aio/* packages or relative workspace modules.",
                            AuditSeverity.WARNING
                        )
                    }
                }
            }
        }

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

    private val RESERVED_VAR_DECL_REGEX = Regex(
        """\b(?:const|let|var)\s+(package|interface|implements|private|protected|public|static|yield|enum|class|super|await)\b"""
    )
    private val BARE_EXTERNAL_IMPORT_REGEX = Regex(
        """(?:^|[\n;])\s*import\s+(?:[*{\w$]|['"])[^;\n]*?\bfrom\s*['"]([A-Za-z@][^'"]*)['"]"""
    )
    private val NON_ASYNC_FUNC_AWAIT_HINT = Regex(
        """\bawait\s+[A-Za-z_$(]"""
    )

    fun auditHtmlGame(html: String): ArkAuditReport {
        val issues = mutableListOf<ArkAuditIssue>()
        val hasImportMap = Regex("""<script\b[^>]*\btype\s*=\s*["']importmap["']""", RegexOption.IGNORE_CASE).containsMatchIn(html)
        val scriptRegex = Regex("""<script(?:\s+([^>]*))?>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
        scriptRegex.findAll(html).forEach { match ->
            val attrs = match.groupValues[1]
            if (Regex("""\btype\s*=\s*["'](?:importmap|application/(?:ld\+)?json)["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)) {
                return@forEach
            }
            val body = match.groupValues[2]
            if (body.isBlank()) return@forEach
            val clean = stripStringsAndCommentsByLine(body)
            val lines = clean.lines()
            if (EVAL_REGEX.containsMatchIn(clean)) {
                issues += ArkAuditIssue("no-dynamic-eval", 1, "Avoid eval() or new Function() inside inline scripts.", AuditSeverity.ERROR)
            }
            if (DOC_WRITE_REGEX.containsMatchIn(clean)) {
                issues += ArkAuditIssue("no-document-write", 1, "Avoid document.write() inside inline scripts.", AuditSeverity.WARNING)
            }
            lines.forEachIndexed { idx, ln ->
                RESERVED_VAR_DECL_REGEX.find(ln)?.let { rm ->
                    val kw = rm.groupValues[1]
                    issues += ArkAuditIssue(
                        "js-reserved-word",
                        idx + 1,
                        "Reserved keyword '$kw' cannot be used as a JavaScript identifier.",
                        AuditSeverity.ERROR
                    )
                }
            }
            BARE_EXTERNAL_IMPORT_REGEX.findAll(body).forEach { im ->
                val spec = im.groupValues[1].trim()
                val mappedThree = spec == "three" || spec.startsWith("three/")
                if (!spec.startsWith("@aio/") && !(mappedThree && hasImportMap)) {
                    issues += ArkAuditIssue(
                        "bare-module-import",
                        1,
                        "Bare module specifier '$spec' will fail in standalone WebView without an importmap or local vendor URL.",
                        AuditSeverity.ERROR
                    )
                }
            }
            val isModuleScript = Regex("""\btype\s*=\s*["']module["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            if (!isModuleScript && NON_ASYNC_FUNC_AWAIT_HINT.containsMatchIn(clean) && !clean.contains("async ")) {
                issues += ArkAuditIssue(
                    "await-without-async",
                    1,
                    "`await` used inside classic non-async script.",
                    AuditSeverity.ERROR
                )
            }
            checkDelimiterBalance(body)?.let { issues += it }
        }
        val errors = issues.count { it.severity == AuditSeverity.ERROR }
        val warns = issues.count { it.severity == AuditSeverity.WARNING }
        val summary = when {
            issues.isEmpty() -> "HTML5 game audit passed (0 issues)"
            errors == 0 -> "HTML5 audit passed with $warns warning(s)"
            else -> "HTML5 audit found $errors error(s), $warns warning(s)"
        }
        return ArkAuditReport(passed = errors == 0, issues = issues, summary = summary)
    }

    fun transpileTypeScriptToJs(
        tsSource: String,
        preserveModuleBindings: Boolean = false
    ): String {
        val normalized = tsSource.replace("\r\n", "\n")
        val afterImports = if (preserveModuleBindings) normalized else rewriteAioImports(normalized)
        val afterEnums = rewriteEnums(afterImports)
        val afterInterfaces = stripInterfacesAndTypeAliases(afterEnums)
        val afterModifiers = if (preserveModuleBindings) {
            afterInterfaces.replace(Regex("""\b(?:public|private|protected|readonly)\s+(?=[A-Za-z_$])"""), "")
        } else {
            stripExportsAndAccessModifiers(afterInterfaces)
        }
        val afterClassFields = stripClassFieldTypes(afterModifiers)
        val afterGenericsAndTypes = stripTypeAnnotationsAndAsCasts(afterClassFields)
        return afterGenericsAndTypes.trim()
    }

    internal fun normalizeModulePath(raw: String): String =
        raw.replace('\\', '/').trim().removePrefix("./").removePrefix("/")

    private fun rewriteAioImports(source: String): String {
        return source.lines().joinToString("\n") { line ->
            val sideMatch = SIDE_EFFECT_IMPORT_REGEX.find(line)
            if (sideMatch != null) {
                return@joinToString "// bundled import: ${sideMatch.groupValues[1]}"
            }
            val match = IMPORT_FROM_REGEX.find(line) ?: return@joinToString line
            val clause = match.groupValues[1].trim()
            val pkg = match.groupValues[2].trim()
            if (pkg.startsWith("@aio/")) {
                buildAioDestructure(clause, pkg)
            } else {
                "// skipped external import: $pkg"
            }
        }
    }

    internal fun buildAioDestructure(clause: String, pkg: String): String {
        val cleanClause = clause.removePrefix("type ").trim()
        if (clause.startsWith("type ")) return "// type-only import from $pkg"
        if (cleanClause.startsWith("{") && cleanClause.endsWith("}")) {
            val items = cleanClause.removePrefix("{").removeSuffix("}")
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
            return if (items.isEmpty()) {
                "// type-only import from $pkg"
            } else {
                "const { ${items.joinToString(", ")} } = (window.__aioModules && window.__aioModules['$pkg']) || {};"
            }
        }
        if (cleanClause.startsWith("* as ")) {
            val alias = cleanClause.removePrefix("* as ").trim()
            return "const $alias = (window.__aioModules && window.__aioModules['$pkg']) || {};"
        }
        return "const $cleanClause = (window.__aioModules && window.__aioModules['$pkg']) || {};"
    }

    private fun rewriteEnums(source: String): String {
        val enumRegex = Regex("""((?:export\s+)?)(?:const\s+)?enum\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*\{([^}]*)\}""")
        return enumRegex.replace(source) { m ->
            val exp = m.groupValues[1]
            val name = m.groupValues[2]
            val body = m.groupValues[3]
            var nextNum = 0
            val pairs = body.split(',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { entry ->
                val cleanEntry = entry.substringBefore("//").trim()
                if (cleanEntry.isEmpty()) return@mapNotNull null
                if (cleanEntry.contains('=')) {
                    val k = cleanEntry.substringBefore('=').trim()
                    val v = cleanEntry.substringAfter('=').trim()
                    v.toIntOrNull()?.let { nextNum = it + 1 }
                    "$k: $v"
                } else {
                    val assigned = nextNum++
                    "$cleanEntry: $assigned"
                }
            }
            "${exp}const $name = { ${pairs.joinToString(", ")} };"
        }
    }

    private fun stripInterfacesAndTypeAliases(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        val n = source.length
        while (i < n) {
            val atStatementBoundary = (i == 0 || source[i - 1] == '\n' || source[i - 1] == ';' || source[i - 1] == '}')
            if (atStatementBoundary && !isInsideStringOrComment(source, i)) {
                val slice = source.substring(i, (i + 240).coerceAtMost(n))
                val ifaceMatch = Regex("""^[ \t]*(?:export\s+)?interface\s+[A-Za-z_$][A-Za-z0-9_$]*(?:<[^>]+>)?(?:\s+extends\s+[^{]+)?\s*\{""").find(slice)
                if (ifaceMatch != null) {
                    var j = i + ifaceMatch.value.length
                    var depth = 1
                    while (j < n && depth > 0) {
                        val c = source[j]
                        if (c == '\'' || c == '"' || c == '`') {
                            j = scanQuotedEnd(source, j)
                            continue
                        }
                        if (c == '/' && j + 1 < n && source[j + 1] == '/') {
                            val nl = source.indexOf('\n', j)
                            j = if (nl < 0) n else nl + 1
                            continue
                        }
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
                        if (c == '\'' || c == '"' || c == '`') {
                            j = scanQuotedEnd(source, j)
                            continue
                        }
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
            .replace(Regex("""(?m)^[ \t]*export\s+type\s+\{[^}]*\}\s*;?[ \t]*$"""), "")
            .replace(Regex("""(?m)^[ \t]*export\s+\{[^}]*\}\s*;?[ \t]*$"""), "")
            .replace(Regex("""(?m)^([ \t]*)export\s+default\s+"""), "$1")
            .replace(Regex("""(?m)^([ \t]*)export\s+(?=(?:const|let|var|function|async|class)\b)"""), "$1")
        res = res.replace(Regex("""\b(?:public|private|protected|readonly)\s+(?=[A-Za-z_$])"""), "")
        return res
    }

    /**
     * Strips TypeScript property type annotations inside `class { ... }` blocks,
     * e.g. `speed: number = 0;` -> `speed = 0;` and `target?: Entity;` -> `target;`.
     */
    private fun stripClassFieldTypes(source: String): String {
        if (!source.contains("class ")) return source
        val lines = source.lines()
        val out = ArrayList<String>(lines.size)
        var inClass = false
        var classBraceDepth = 0
        val fieldWithInit = Regex("""^([ \t]*(?:static\s+)?[A-Za-z_$][A-Za-z0-9_$]*)[?!]?\s*:\s*[^=;\n]+?(\s*=\s*.+)$""")
        val fieldNoInit = Regex("""^([ \t]*(?:static\s+)?[A-Za-z_$][A-Za-z0-9_$]*)[?!]?\s*:\s*[A-Za-z_$][A-Za-z0-9_$.<>|\[\] ?&]*;\s*$""")

        for (line in lines) {
            var processed = line
            if (!inClass && Regex("""\bclass\s+[A-Za-z_$]""").containsMatchIn(line) && line.contains('{')) {
                inClass = true
                classBraceDepth = line.count { it == '{' } - line.count { it == '}' }
                if (classBraceDepth <= 0) inClass = false
                out.add(processed)
                continue
            }
            if (inClass && classBraceDepth == 1) {
                val trimmed = line.trim()
                val skip = trimmed.startsWith("//") || trimmed.startsWith("/*") ||
                    trimmed.startsWith("case ") || trimmed.startsWith("default:") ||
                    trimmed.contains('(') && trimmed.indexOf('(') < trimmed.indexOf(':').let { if (it < 0) Int.MAX_VALUE else it }
                if (!skip) {
                    val mInit = fieldWithInit.find(line)
                    val mNo = if (mInit == null) fieldNoInit.find(line) else null
                    if (mInit != null) {
                        processed = "${mInit.groupValues[1]}${mInit.groupValues[2]}"
                    } else if (mNo != null) {
                        processed = "${mNo.groupValues[1]};"
                    }
                }
            }
            if (inClass) {
                classBraceDepth += line.count { it == '{' } - line.count { it == '}' }
                if (classBraceDepth <= 0) {
                    inClass = false
                    classBraceDepth = 0
                }
            }
            out.add(processed)
        }
        return out.joinToString("\n")
    }

    private fun stripTypeAnnotationsAndAsCasts(source: String): String {
        var res = stripVarDeclarationTypes(source)
        res = stripFunctionParamAndReturnTypes(res)
        res = stripAsTypeAssertions(res)
        res = res.replace(Regex("""(\bfunction\s+[A-Za-z_$][A-Za-z0-9_$]*)\s*<[^>\n]+>(?=\s*\()"""), "$1")
        return res
    }

    private fun stripVarDeclarationTypes(source: String): String {
        val declRegex = Regex("""(\b(?:const|let|var)\s+(?:\{[^}]+\}|\[[^\]]+\]|[A-Za-z_$][A-Za-z0-9_$]*))[!]?\s*:\s*""")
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

            if (c == '(') {
                val closeIdx = findMatchingParen(source, i)
                val kind = if (closeIdx > i) classifyParamList(source, i, closeIdx) else ParamListKind.NONE
                if (kind != ParamListKind.NONE) {
                    val paramInner = source.substring(i + 1, closeIdx)
                    out.append('(').append(cleanParamInner(paramInner)).append(')')
                    i = closeIdx + 1
                    val retEnd = findReturnTypeEnd(source, i, kind)
                    if (retEnd > i) {
                        out.append(' ')
                        i = retEnd
                    }
                    continue
                }
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private enum class ParamListKind { NONE, DECL, ARROW }

    private fun isInsideTernaryTrueBranch(source: String, openIdx: Int): Boolean {
        var i = openIdx - 1
        var paren = 0
        var bracket = 0
        var brace = 0
        var colonCount = 0
        while (i >= 0) {
            val ch = source[i]
            when (ch) {
                ')' -> paren++
                '(' -> if (paren > 0) paren-- else return false
                ']' -> bracket++
                '[' -> if (bracket > 0) bracket-- else return false
                '}' -> brace++
                '{' -> if (brace > 0) brace-- else return false
                ';' -> if (paren == 0 && bracket == 0 && brace == 0) return false
                ':' -> if (paren == 0 && bracket == 0 && brace == 0) colonCount++
                '?' -> if (paren == 0 && bracket == 0 && brace == 0) {
                    val next = source.getOrNull(i + 1)
                    val prev = source.getOrNull(i - 1)
                    // Skip optional chaining `?.` and nullish coalescing `??`
                    if (next != '.' && next != '?' && prev != '?') {
                        if (colonCount == 0) return true
                        colonCount--
                    }
                }
            }
            i--
        }
        return false
    }

    private fun isFunctionOrMethodHeader(source: String, openIdx: Int): Boolean {
        val lineStart = source.lastIndexOf('\n', (openIdx - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val beforeOnLine = source.substring(lineStart, openIdx)
        if (Regex("""\bfunction\s*\*?(?:\s+[A-Za-z_$][A-Za-z0-9_$]*)?\s*$""").containsMatchIn(beforeOnLine)) {
            return true
        }
        if (Regex("""\bconstructor\s*$""").containsMatchIn(beforeOnLine)) {
            return true
        }
        val methodHeader = Regex("""^\s*(?:export\s+|default\s+|async\s+|static\s+|get\s+|set\s+|public\s+|private\s+|protected\s+|override\s+)*([A-Za-z_$][A-Za-z0-9_$]*)\s*$""").find(beforeOnLine)
        if (methodHeader != null) {
            val name = methodHeader.groupValues[1]
            val keywords = setOf("if", "for", "while", "switch", "catch", "with", "return", "throw", "new", "typeof", "await", "yield", "delete", "void", "case")
            if (name !in keywords) return true
        }
        return false
    }

    private fun canBeArrowParamStart(source: String, openIdx: Int): Boolean {
        var i = openIdx - 1
        while (i >= 0 && (source[i] == ' ' || source[i] == '\t')) i--
        if (i < 0) return true
        val prev = source[i]
        if (prev.isLetterOrDigit() || prev == '_' || prev == '$') {
            val slice = source.substring((i - 10).coerceAtLeast(0), i + 1)
            return Regex("""(?:^|[^A-Za-z0-9_$])async$""").containsMatchIn(slice) ||
                Regex("""(?:^|[^A-Za-z0-9_$])return$""").containsMatchIn(slice)
        }
        return prev in setOf('=', '(', ',', ':', '?', '{', '}', ';', '\n', '[', '>', '&', '|')
    }

    private fun findReturnTypeEnd(source: String, afterCloseIdx: Int, kind: ParamListKind): Int {
        val n = source.length
        var j = afterCloseIdx
        while (j < n && (source[j] == ' ' || source[j] == '\t')) j++
        if (j >= n || source[j] != ':') return -1
        j++
        var b = 0; var p = 0; var br = 0; var ang = 0
        var expectTypeStart = true
        while (j < n) {
            val rc = source[j]
            if (rc == '\'' || rc == '"' || rc == '`') {
                j = scanQuotedEnd(source, j)
                expectTypeStart = false
                continue
            }
            if (rc == '<') { ang++; expectTypeStart = true }
            else if (rc == '>' && source.getOrNull(j - 1) != '=' && ang > 0) { ang--; expectTypeStart = false }
            else if (rc == '{') {
                if (kind == ParamListKind.DECL && !expectTypeStart && b == 0 && p == 0 && br == 0 && ang == 0) return j
                b++
                expectTypeStart = false
            } else if (rc == '}') {
                if (b == 0) return -1
                b--
                if (b == 0) expectTypeStart = false
            } else if (rc == '(') { p++; expectTypeStart = true }
            else if (rc == ')') {
                if (p == 0) return -1
                p--
                if (p == 0) expectTypeStart = false
            } else if (rc == '[') { br++; expectTypeStart = false }
            else if (rc == ']') {
                if (br == 0) return -1
                br--
                if (br == 0) expectTypeStart = false
            } else if (b == 0 && p == 0 && br == 0 && ang == 0) {
                if (rc == '=' && source.getOrNull(j + 1) == '>') {
                    return if (kind == ParamListKind.ARROW && !expectTypeStart) j else -1
                }
                if (rc == ';' || rc == ',' || rc == '\n') {
                    return -1
                }
                if (rc == '|' || rc == '&') {
                    expectTypeStart = true
                } else if (!rc.isWhitespace()) {
                    expectTypeStart = false
                }
            }
            j++
        }
        return -1
    }

    private fun classifyParamList(source: String, openIdx: Int, closeIdx: Int): ParamListKind {
        var j = closeIdx + 1
        while (j < source.length && source[j].isWhitespace()) j++
        if (j >= source.length) return ParamListKind.NONE

        if (j + 1 < source.length && source[j] == '=' && source[j + 1] == '>') {
            return if (canBeArrowParamStart(source, openIdx)) ParamListKind.ARROW else ParamListKind.NONE
        }
        if (source[j] == '{') {
            return if (isFunctionOrMethodHeader(source, openIdx)) ParamListKind.DECL else ParamListKind.NONE
        }
        if (source[j] == ':') {
            if (isFunctionOrMethodHeader(source, openIdx)) {
                return if (findReturnTypeEnd(source, closeIdx + 1, ParamListKind.DECL) > closeIdx) {
                    ParamListKind.DECL
                } else ParamListKind.NONE
            }
            if (!isInsideTernaryTrueBranch(source, openIdx) && canBeArrowParamStart(source, openIdx)) {
                return if (findReturnTypeEnd(source, closeIdx + 1, ParamListKind.ARROW) > closeIdx) {
                    ParamListKind.ARROW
                } else ParamListKind.NONE
            }
        }
        return ParamListKind.NONE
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
        val asRegex = Regex(
            """(?<![A-Za-z0-9_$])\s+as\s+(?:const\b|[A-Za-z_$][A-Za-z0-9_$.<>|\[\]&]*(?:\s*\|\s*[A-Za-z_$][A-Za-z0-9_$.<>|\[\]&]*)*)(?=[,;)\]}\n+\-*/?:])"""
        )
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
