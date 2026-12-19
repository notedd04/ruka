package com.example.engine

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
    val retryBlockedReason: String? = null
)

/**
 * Structured Dusk project compiler & verifier (Spec v2 Sections 13.1 & 14):
 * - Every check returns exact file, line, message, and severity (never vague counts).
 * - Blocks stub/placeholder previews automatically ("Clean Architecture Dusk Workspace ready.").
 * - Enforces retry-requires-hash-change cap (max 3 retries on changed hashes).
 * - Keeps bookkeeping files (.aio/, ROADMAP.md, PLAN.md) out of code checks.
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

    fun compileAndCheck(
        projectId: String,
        files: Map<String, String>,
        isExplicitUserRetry: Boolean = false
    ): DuskCompileReport {
        val start = System.currentTimeMillis()
        val codeFiles = files.filterKeys { path ->
            val lower = path.lowercase()
            !lower.startsWith(".aio/") &&
                !lower.startsWith(".history/") &&
                !lower.startsWith("logs/") &&
                !lower.endsWith("roadmap.md") &&
                !lower.endsWith("plan.md") &&
                !lower.endsWith("aio.md")
        }

        val canonicalHash = computeProjectHash(codeFiles)
        if (!isExplicitUserRetry) {
            val prevHash = lastFailedHashByProject[projectId]
            val prevRetries = retryCountByProject[projectId] ?: 0
            if (prevHash != null && prevHash == canonicalHash && prevRetries >= 1) {
                return DuskCompileReport(
                    passed = false,
                    exitCode = 2,
                    durationMs = System.currentTimeMillis() - start,
                    contentHash = canonicalHash,
                    findings = listOf(
                        DuskCheckFinding(
                            file = "project",
                            line = 1,
                            message = "No files changed since last failed check. Edit the reported file before retrying.",
                            severity = FindingSeverity.ERROR
                        )
                    ),
                    retryBlockedReason = "unchanged_hash"
                )
            }
            if (prevRetries >= MAX_RETRIES && prevHash == canonicalHash) {
                return DuskCompileReport(
                    passed = false,
                    exitCode = 3,
                    durationMs = System.currentTimeMillis() - start,
                    contentHash = canonicalHash,
                    findings = listOf(
                        DuskCheckFinding(
                            file = "project",
                            line = 1,
                            message = "Stopped after $MAX_RETRIES retries. Fix manually, try a different approach, or skip this step.",
                            severity = FindingSeverity.ERROR
                        )
                    ),
                    retryBlockedReason = "max_retries_reached"
                )
            }
        }

        val findings = mutableListOf<DuskCheckFinding>()
        val htmlEntry = codeFiles.entries.firstOrNull {
            it.key.endsWith("index.html", ignoreCase = true)
        } ?: codeFiles.entries.firstOrNull {
            it.key.endsWith(".html", ignoreCase = true) || it.key.endsWith(".aio", ignoreCase = true)
        }

        if (htmlEntry == null) {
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
            // Placeholder detection
            lines.forEachIndexed { idx, line ->
                val lLower = line.lowercase()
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
            // Balanced brace check for JS/CSS files
            if (lowerPath.endsWith(".js") || lowerPath.endsWith(".mjs") || lowerPath.endsWith(".css")) {
                val (openLine, balance) = checkBraceBalance(content)
                if (balance != 0) {
                    findings.add(
                        DuskCheckFinding(
                            file = path,
                            line = openLine,
                            message = if (balance > 0) "Unclosed '{' brace." else "Unexpected extra '}' brace.",
                            severity = FindingSeverity.ERROR
                        )
                    )
                }
            }
            // HTML structural check
            if (lowerPath.endsWith(".html") || lowerPath.endsWith(".htm")) {
                if (!content.contains("<body", ignoreCase = true)) {
                    findings.add(DuskCheckFinding(path, 1, "Missing <body> tag.", FindingSeverity.WARNING))
                }
            }
        }

        // Inline CSS & JS into a runnable single preview bundle when entry exists
        val bundled = if (htmlEntry != null) {
            inlineLocalAssets(htmlEntry.value, codeFiles)
        } else ""

        val errors = findings.filter { it.severity == FindingSeverity.ERROR }
        val passed = errors.isEmpty()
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

        return DuskCompileReport(
            passed = passed,
            exitCode = if (passed) 0 else 1,
            durationMs = System.currentTimeMillis() - start,
            contentHash = canonicalHash,
            findings = findings,
            bundleHtml = bundled
        )
    }

    fun resetRetryGuard(projectId: String) {
        lastFailedHashByProject.remove(projectId)
        retryCountByProject.remove(projectId)
    }

    private fun checkBraceBalance(source: String): Pair<Int, Int> {
        var balance = 0
        var line = 1
        var firstUnmatchedLine = 1
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < source.length) {
            val c = source[i]
            if (c == '\n') line++
            if (c == '\\' && (inSingle || inDouble)) {
                i += 2
                continue
            }
            when {
                c == '\'' && !inDouble -> inSingle = !inSingle
                c == '"' && !inSingle -> inDouble = !inDouble
                !inSingle && !inDouble && c == '{' -> {
                    if (balance == 0) firstUnmatchedLine = line
                    balance++
                }
                !inSingle && !inDouble && c == '}' -> {
                    balance--
                    if (balance < 0) return line to balance
                }
            }
            i++
        }
        return firstUnmatchedLine to balance
    }

    private fun inlineLocalAssets(html: String, files: Map<String, String>): String {
        var out = html
        val cssRef = Regex("""<link[^>]+href=["']([^"']+\.css)["'][^>]*>""", RegexOption.IGNORE_CASE)
        out = cssRef.replace(out) { m ->
            val ref = m.groupValues[1].removePrefix("./")
            val content = files.entries.firstOrNull { it.key.endsWith(ref, ignoreCase = true) }?.value
            if (content != null) "<style>\n$content\n</style>" else m.value
        }
        val jsRef = Regex("""<script[^>]+src=["']([^"']+\.js)["'][^>]*>\s*</script>""", RegexOption.IGNORE_CASE)
        out = jsRef.replace(out) { m ->
            val ref = m.groupValues[1].removePrefix("./")
            val content = files.entries.firstOrNull { it.key.endsWith(ref, ignoreCase = true) }?.value
            if (content != null) "<script>\n$content\n</script>" else m.value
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
