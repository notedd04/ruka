package com.example.engine

enum class LintSeverity { ERROR, NOTE }

data class AioLintFinding(val severity: LintSeverity, val message: String)

/**
 * Deterministic checks for AIO Script output, run before anyone sees it. Aimed at the failures
 * that make AI-written code feel bad: output cut off mid-file, unbalanced brackets or strings,
 * code that looks up page elements that do not exist, buttons wired to functions nobody wrote.
 * The bracket scanner was validated against node on real code (no false positives; every
 * truncation and 99% of single-character deletions caught): see docs/aio_lint.
 */
object AioLint {
    private val ID_ATTR = Regex("""(?<![A-Za-z0-9_-])id\s*=\s*["']([^"']+)["']""")
    private val ID_CREATED = Regex("""\bid\s*[=:]\s*\\?["']([\w-]+)""")
    private val ID_HYPERSCRIPT = Regex("""["'][A-Za-z0-9-]*#([\w-]+)""")
    private val LOOKUP_BY_ID = Regex("""getElementById\(\s*["']([^"']+)["']\s*\)""")
    private val LOOKUP_HASH = Regex("""(?:aio\.\$|querySelector)\(\s*["']#([\w-]+)["']""")
    private val INLINE_HANDLER = Regex("""\bon(?:click|change|input|submit|keydown|keyup|pointerdown|pointerup)\s*=\s*["']\s*([A-Za-z_$][\w$]*)\s*\(""")
    private val EMPTY_BUTTON = Regex("""<button\b([^>]*)>\s*</button>""", RegexOption.IGNORE_CASE)
    private val IMG_NO_ALT = Regex("""<img\b(?![^>]*\balt\s*=)[^>]*>""", RegexOption.IGNORE_CASE)
    private val NOT_FUNCTIONS = setOf("if", "return", "event", "this", "console", "window", "document", "aio", "Math", "JSON", "location", "history", "alert", "confirm", "prompt")

    private val SCRIPT_BLOCK = Regex("""<script\b([^>]*)>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
    private val NON_JS_SCRIPT_TYPE = Regex("""\btype\s*=\s*["']\s*(?:application/(?:aio-index\+json|ld\+json|json|[a-z0-9.+-]+\+json)|importmap|speculationrules|text/(?:plain|html|template|x-template))\s*["']""", RegexOption.IGNORE_CASE)
    private val UNCLOSED_SCRIPT = Regex("""<script\b(?![^>]*\bsrc\s*=)[^>]*>(?![\s\S]*</script>)([\s\S]*)$""", RegexOption.IGNORE_CASE)
    private val STRIP_NON_UI = Regex("""<script\b[\s\S]*?</script>|<style\b[\s\S]*?</style>|<!--[\s\S]*?-->""", RegexOption.IGNORE_CASE)

    private val STRAY_TS_ANNOTATION = Regex("""\b(?:interface\s+[A-Z]\w*\s*\{|type\s+[A-Z]\w*\s*=|as\s+(?:THREE\.\w+|HTMLElement|HTMLCanvasElement|WebGLRenderingContext|any|unknown)|:\s*(?:THREE\.\w+|HTMLCanvasElement|CanvasRenderingContext2D|number|string|boolean)\s*(?=[=,;)\{]))""")

    private fun adjustLineNumberInMessage(msg: String, lineOffset: Int): String {
        if (lineOffset <= 0) return msg
        return Regex("""line\s+(\d+)""").replace(msg) { m ->
            val rawLn = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            "line ${rawLn + lineOffset}"
        }
    }

    fun checkHtml(html: String): List<AioLintFinding> {
        val out = mutableListOf<AioLintFinding>()
        val scripts = mutableListOf<String>()
        SCRIPT_BLOCK.findAll(html).forEach { match ->
            val attrs = match.groupValues[1]
            if (attrs.contains("src=", ignoreCase = true) || Regex("""\bsrc\s*=""" , RegexOption.IGNORE_CASE).containsMatchIn(attrs)) return@forEach
            if (NON_JS_SCRIPT_TYPE.containsMatchIn(attrs)) return@forEach
            val body = match.groupValues[2]
            val scriptStartLine = html.substring(0, match.range.first).count { it == '\n' } + 1
            if (body.isNotBlank()) {
                balance(body)?.let {
                    val adjusted = adjustLineNumberInMessage(it, scriptStartLine - 1)
                    out += AioLintFinding(LintSeverity.ERROR, "Code problem: $adjusted")
                }
                if (!attrs.contains("ts", ignoreCase = true) && STRAY_TS_ANNOTATION.containsMatchIn(body)) {
                    out += AioLintFinding(LintSeverity.ERROR, "Code problem: Stray TypeScript annotation inside <script> tag on line $scriptStartLine; strip TS types to valid JavaScript.")
                }
                scripts += body
            }
        }
        val withoutClosed = html
            .replace(SCRIPT_BLOCK, "")
            .replace(Regex("""<!--[\s\S]*?-->"""), "")
            .replace(Regex("""<textarea\b[^>]*>[\s\S]*?</textarea>""", RegexOption.IGNORE_CASE), "")
        val unclosed = UNCLOSED_SCRIPT.find(withoutClosed)
        if (unclosed != null) {
            val unclosedLine = withoutClosed.substring(0, unclosed.range.first).count { it == '\n' } + 1
            out += AioLintFinding(LintSeverity.ERROR, "A <script> block starting on line $unclosedLine is never closed (the code looks cut off).")
            val trailingBody = unclosed.groupValues[1]
            if (trailingBody.isNotBlank()) {
                balance(trailingBody)?.let {
                    val adjusted = adjustLineNumberInMessage(it, unclosedLine - 1)
                    out += AioLintFinding(LintSeverity.ERROR, "Code problem: $adjusted")
                }
                scripts += trailingBody
            }
        }
        val ui = html.replace(STRIP_NON_UI, "")
        if (scripts.isNotEmpty()) {
            val combined = scripts.joinToString("\n")
            out += check(ui, combined).filterNot { it.message.startsWith("Code problem:") }
        }
        return out.distinctBy { it.message }.sortedBy { it.severity.ordinal }
    }

    fun check(ui: String, logic: String): List<AioLintFinding> {
        val out = mutableListOf<AioLintFinding>()
        balance(logic)?.let { out += AioLintFinding(LintSeverity.ERROR, "Code problem: $it") }

        val uiIds = ID_ATTR.findAll(ui).map { it.groupValues[1] }.toList()
        uiIds.groupBy { it }.filter { it.value.size > 1 }.keys.forEach {
            out += AioLintFinding(LintSeverity.ERROR, "Two elements share the id \"$it\".")
        }
        val known = HashSet<String>(uiIds)
        ID_CREATED.findAll(logic).forEach { known += it.groupValues[1] }
        ID_HYPERSCRIPT.findAll(logic).forEach { known += it.groupValues[1] }
        ID_CREATED.findAll(ui).forEach { known += it.groupValues[1] }
        Regex("""setAttribute\(\s*["']id["']\s*,\s*["']([\w-]+)["']\)""").findAll(logic).forEach { known += it.groupValues[1] }
        Regex("""\.id\s*=\s*["']([\w-]+)["']""").findAll(logic).forEach { known += it.groupValues[1] }
        val looked = (LOOKUP_BY_ID.findAll(logic) + LOOKUP_HASH.findAll(logic)).map { it.groupValues[1] }.toSet()
        looked.filter { it !in known }.forEach {
            out += AioLintFinding(LintSeverity.ERROR, "The code looks up #$it but nothing has that id.")
        }

        INLINE_HANDLER.findAll(ui).map { it.groupValues[1] }.toSet()
            .filter { it !in NOT_FUNCTIONS && !defines(logic, it) }
            .forEach { out += AioLintFinding(LintSeverity.ERROR, "A control calls $it() but the code never defines it.") }

        EMPTY_BUTTON.findAll(ui).forEach {
            val attrs = it.groupValues[1]
            if (!attrs.contains("aria-label") && !attrs.contains("title")) {
                out += AioLintFinding(LintSeverity.NOTE, "A button has no text or aria-label, so screen readers cannot name it.")
                return@forEach
            }
        }
        if (IMG_NO_ALT.containsMatchIn(ui)) out += AioLintFinding(LintSeverity.NOTE, "An image has no alt text.")
        return out.distinctBy { it.message }
    }

    private fun defines(logic: String, name: String): Boolean {
        val n = Regex.escape(name)
        return Regex("""\b(?:async\s+)?function\s+$n\b""").containsMatchIn(logic) ||
            Regex("""\b(?:const|let|var)\s+$n\b""").containsMatchIn(logic) ||
            Regex("""\bclass\s+$n\b""").containsMatchIn(logic) ||
            Regex("""\b(?:window\.|globalThis\.)?$n\s*=""").containsMatchIn(logic) ||
            Regex("""\b(?:window|globalThis)\[["']$n["']\]\s*=""").containsMatchIn(logic)
    }

    private val KEYWORDS_BEFORE_REGEX = setOf("return", "typeof", "case", "in", "of", "delete", "void", "throw", "new", "else", "do", "instanceof", "yield", "await")
    private const val REGEX_PRECEDERS = "(,=:[!&|?{};+-*%<>~^"

    /** Null when brackets, strings, templates and comments are balanced; otherwise a short explanation. */
    fun balance(code: String): String? {
        val n = code.length
        var i = 0
        val kinds = ArrayList<Char>()
        val starts = ArrayList<Int>()
        fun lineOf(idx: Int): Int { var l = 1; for (k in 0 until minOf(idx, n)) if (code[k] == '\n') l++; return l }
        fun prevSig(from: Int): Int { var j = from - 1; while (j >= 0 && code[j].isWhitespace()) j--; return j }
        fun push(c: Char, at: Int) { kinds.add(c); starts.add(at) }
        fun pop() { kinds.removeAt(kinds.lastIndex); starts.removeAt(starts.lastIndex) }

        while (i < n) {
            val c = code[i]
            if (kinds.isNotEmpty() && kinds.last() == 'T') {
                when {
                    c == '\\' -> i += 2
                    c == '`' -> { pop(); i++ }
                    c == '$' && i + 1 < n && code[i + 1] == '{' -> { push('$', i); i += 2 }
                    else -> i++
                }
                continue
            }
            val nx = if (i + 1 < n) code[i + 1] else ' '
            if (c == '/' && nx == '/') {
                val e = code.indexOf('\n', i)
                i = if (e < 0) n else e
                continue
            }
            if (c == '/' && nx == '*') {
                val e = code.indexOf("*/", i + 2)
                if (e < 0) return "A comment starting on line ${lineOf(i)} is never closed."
                i = e + 2
                continue
            }
            if (c == '\'' || c == '"') {
                var j = i + 1
                while (j < n) {
                    if (code[j] == '\\') {
                        j += if (j + 2 < n && code[j + 1] == '\r' && code[j + 2] == '\n') 3 else 2
                        continue
                    }
                    if (code[j] == c) break
                    if (code[j] == '\n') return "A string starting on line ${lineOf(i)} is not closed."
                    j++
                }
                if (j >= n) return "A string starting on line ${lineOf(i)} is not closed."
                i = j + 1
                continue
            }
            if (c == '`') { push('T', i); i++; continue }
            if (c == '/') {
                val p = prevSig(i)
                var regex = false
                if (p < 0) regex = true
                else if (REGEX_PRECEDERS.indexOf(code[p]) >= 0) regex = true
                else {
                    val word = code.substring(0, p + 1).takeLastWhile { it.isLetter() }
                    if (word in KEYWORDS_BEFORE_REGEX) regex = true
                }
                if (regex) {
                    var j = i + 1
                    var inClass = false
                    var closed = false
                    while (j < n) {
                        val d = code[j]
                        if (d == '\\') { j += 2; continue }
                        if (d == '\n') break
                        if (d == '[') inClass = true
                        else if (d == ']') inClass = false
                        else if (d == '/' && !inClass) { closed = true; break }
                        j++
                    }
                    if (closed) { i = j + 1; continue }
                }
                i++
                continue
            }
            if (c == '(' || c == '[' || c == '{') { push(c, i); i++; continue }
            if (c == ')' || c == ']' || c == '}') {
                if (c == '}' && kinds.isNotEmpty() && kinds.last() == '$') { pop(); i++; continue }
                val want = when (c) { ')' -> '('; ']' -> '['; else -> '{' }
                if (kinds.isEmpty() || kinds.last() != want) return "Unexpected '$c' on line ${lineOf(i)}."
                pop()
                i++
                continue
            }
            i++
        }
        if (kinds.isNotEmpty()) {
            val ch = kinds.last()
            val line = lineOf(starts.last())
            return when (ch) {
                'T' -> "A template literal starting on line $line is not closed."
                '$' -> "A template expression starting on line $line is not closed."
                else -> "'$ch' on line $line is never closed (the code looks cut off)."
            }
        }
        return null
    }
}

/** Builds the follow-up request that asks the model to fix its own file. */
object AioRepair {
    fun prompt(source: String, findings: List<AioLintFinding>): String = buildString {
        append("Your AIO Script has problems that stop it from working. Fix every one and return ONLY the COMPLETE corrected file inside a single ```aio fence. ")
        append("CRITICAL: Include ZERO prose, commentary, or explanation anywhere inside the fence — start immediately with `@kind ...` on line 1 and put each `@directive` on its own line. ")
        append("Preserve the complete CSS, art direction, controls, audio, and every feature; do not shorten or simplify anything.\n\nProblems found:\n")
        findings.filter { it.severity == LintSeverity.ERROR }.forEach { append("- ").append(it.message).append('\n') }
        append("\nCurrent file:\n```aio\n").append(source.trim()).append("\n```")
    }

    fun promptHtml(source: String, findings: List<AioLintFinding>): String = buildString {
        append("This HTML creation has problems that stop it from working. Fix every one and return ONLY the COMPLETE corrected creation inside a single ```aio or ```html fence. ")
        append("CRITICAL: Include ZERO prose or commentary inside the fence. ")
        append("Preserve the complete CSS, art direction, controls, audio, and every feature; do not shorten or simplify anything.\n\nProblems found:\n")
        findings.filter { it.severity == LintSeverity.ERROR }.forEach { append("- ").append(it.message).append('\n') }
        append("\nCurrent file:\n```html\n").append(source.trim()).append("\n```")
    }
}
