package com.example.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

/** One interactive creation extracted from an assistant message fence. */
data class ExtractedCreation(
    val fenceLang: String,
    val rawSource: String,
    val isAioScript: Boolean,
    val isTruncatedFence: Boolean,
    val startLine: Int,
    val endLineInclusive: Int,
    val project: ArkProject,
    val contentHash: String
) {
    val storageFileName: String
        get() {
            val slug = project.title.lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(36)
                .ifBlank { "creation" }
            val ext = if (isAioScript) "aio" else "html"
            return "creations/${slug}_${contentHash.take(6)}.$ext"
        }

    val storageId: String
        get() = "creation_$contentHash"

    val storageLanguage: String
        get() = if (isAioScript) "aio" else "html"
}

/**
 * Lightweight bridge allowing the standalone fullscreen [com.example.GameWindowActivity]
 * to send a runtime error back into Chat so AIO can fix it immediately.
 */
object PendingCreationFixBus {
    private val _pendingPrompt = MutableStateFlow<String?>(null)
    val pendingPrompt: StateFlow<String?> = _pendingPrompt.asStateFlow()

    fun enqueue(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isNotBlank()) _pendingPrompt.value = trimmed
    }

    fun consume(): String? {
        val current = _pendingPrompt.value
        _pendingPrompt.value = null
        return current
    }
}

/**
 * Pure, deterministic extractor and replacer for interactive creations embedded in Markdown replies.
 * Powers both automatic background persistence into the unified Creations gallery and single-pass
 * silent self-healing when a model drops a bracket, truncates a script, or leaves an undefined handler.
 */
object CreationLibraryHelper {

    private val CREATION_LANGS = setOf("aio", "aio-ark", "ark")
    private val HTML_LANGS = setOf("html", "htm")

    fun sha256Short(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /** Strips accidental nested triple-backtick wrapper inside an unwrapped aio/aio-ark payload. */
    fun stripNestedFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) return trimmed
        val inner = trimmed.substring(firstNewline + 1)
        val lastFence = inner.lastIndexOf("```")
        return if (lastFence >= 0 && inner.substring(lastFence + 3).isBlank()) {
            inner.substring(0, lastFence).trim()
        } else {
            inner.trim()
        }
    }

    private val LEAKED_PRIMARY_MARKER = Regex(
        """(?:@(?:kind|title|subtitle|base|use|theme|palette|font|orientation)\b|<!DOCTYPE\s+html|<html\b)""",
        RegexOption.IGNORE_CASE
    )
    private val LEAKED_CREATION_START = Regex(
        """(?:@(?:kind|title|subtitle|base|use|theme|palette|font|orientation)\b|<!DOCTYPE\s+html|<html\b|<ui\b|<style\b)""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Unwraps nested fences and strips accidental model repair commentary prepended before `@kind`/HTML
     * or appended after `</html>`.
     */
    fun sanitizeCreationPayload(raw: String): String {
        var cleaned = stripNestedFence(raw).trim()
        if (cleaned.isEmpty()) return ""
        val firstMarker = LEAKED_PRIMARY_MARKER.find(cleaned.take(1500)) ?: LEAKED_CREATION_START.find(cleaned)
        if (firstMarker != null && firstMarker.range.first > 0) {
            val prefix = cleaned.substring(0, firstMarker.range.first)
            // Only strip accidental prose when no real markup or JSON envelope precedes the marker
            val prefixTrim = prefix.trim()
            val mentionsTagInSentence = !prefixTrim.startsWith("{") && !prefixTrim.startsWith("<")
            val isProseBeforeDirective = firstMarker.value.startsWith("@") ||
                firstMarker.value.startsWith("<!", ignoreCase = true) ||
                firstMarker.value.startsWith("<html", ignoreCase = true)
            if (mentionsTagInSentence && (isProseBeforeDirective || !prefixTrim.contains("<"))) {
                cleaned = cleaned.substring(firstMarker.range.first).trimStart()
            }
        }
        val lower = cleaned.lowercase()
        val endHtmlIdx = lower.lastIndexOf("</html>")
        if (endHtmlIdx >= 0) {
            val tail = cleaned.substring(endHtmlIdx + 7)
            if (tail.isNotBlank() && !tail.contains("</", ignoreCase = true)) {
                cleaned = cleaned.substring(0, endHtmlIdx + 7).trimEnd()
            }
        }
        return cleaned
    }

    /**
     * Prevents a silent repair/polish pass from overwriting a rich creation with a stub that
     * dropped its `<style>`, `<logic>`/`<script>`, or shrank below 45% of original source size.
     */
    fun isSafeReplacement(original: ExtractedCreation, candidate: ExtractedCreation): Boolean {
        val orig = original.rawSource.trim()
        val cand = candidate.rawSource.trim()
        if (cand.length < 48) return false
        val origHasStyle = orig.contains("<style", ignoreCase = true)
        val candHasStyle = cand.contains("<style", ignoreCase = true)
        if (origHasStyle && !candHasStyle && orig.length >= 600) return false
        val origHasScript = orig.contains("<logic", ignoreCase = true) || orig.contains("<script", ignoreCase = true)
        val candHasScript = cand.contains("<logic", ignoreCase = true) || cand.contains("<script", ignoreCase = true)
        if (origHasScript && !candHasScript && orig.length >= 600) return false
        if (orig.length >= 900 && cand.length < (orig.length * 0.45f).toInt()) return false
        return true
    }

    fun extractCreationsFromMarkdown(markdown: String): List<ExtractedCreation> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").lines()
        val out = mutableListOf<ExtractedCreation>()
        var i = 0
        while (i < lines.size) {
            val trimmed = lines[i].trim()
            if (trimmed.startsWith("```")) {
                val startLine = i
                val rawLang = trimmed.removePrefix("```").trim()
                val cleanLang = rawLang.lowercase().substringBefore(' ')
                i++
                val body = StringBuilder()
                var closed = false
                while (i < lines.size) {
                    if (lines[i].trim().startsWith("```")) {
                        closed = true
                        break
                    }
                    if (body.isNotEmpty()) body.append('\n')
                    body.append(lines[i])
                    i++
                }
                val endLine = if (closed) i else (lines.size - 1).coerceAtLeast(startLine)
                val source = sanitizeCreationPayload(body.toString())
                if (looksLikeCreationFence(cleanLang, source)) {
                    val extractedTitle = Regex("<title>([^<]+)</title>", RegexOption.IGNORE_CASE)
                        .find(source)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        .ifBlank { if (cleanLang in HTML_LANGS) "Interactive App" else "AIO Creation" }
                    val project = ArkEngineBuilder.buildHtmlBundle(
                        kindRaw = "auto",
                        title = extractedTitle,
                        subtitle = "",
                        rawCode = source,
                        langHint = cleanLang
                    )
                    val envelopeCode = AioCreationCatalog.parseEnvelope(source)?.code ?: source
                    val isAio = AioFormat.isAioSource(envelopeCode)
                    // Hash compiled HTML to match CreationThumbnailStore keys used by cards & GameWindowActivity
                    val hash = sha256Short(project.htmlContent)
                    out += ExtractedCreation(
                        fenceLang = cleanLang.ifBlank { if (isAio) "aio" else "html" },
                        rawSource = source,
                        isAioScript = isAio,
                        isTruncatedFence = !closed,
                        startLine = startLine,
                        endLineInclusive = endLine,
                        project = project,
                        contentHash = hash
                    )
                }
            }
            i++
        }
        return out
    }

    fun errorCount(creation: ExtractedCreation): Int {
        val raw = creation.rawSource
        val unwrapped = AioCreationCatalog.parseEnvelope(raw)?.code ?: raw
        val baseErrors = if (AioFormat.isAioSource(unwrapped)) {
            AioFormat.compile(unwrapped).lint.count { it.severity == LintSeverity.ERROR }
        } else {
            AioLint.checkHtml(unwrapped).count { it.severity == LintSeverity.ERROR }
        }
        return baseErrors + if (creation.isTruncatedFence) 1 else 0
    }

    /**
     * Replaces the fence of [original] inside [markdown] with the fixed creation source from
     * [replacement], keeping the assistant's surrounding intro/outro lines intact.
     */
    fun replaceCreationFence(
        markdown: String,
        original: ExtractedCreation,
        replacement: ExtractedCreation
    ): String {
        val lines = markdown.replace("\r\n", "\n").lines()
        if (original.startLine !in lines.indices || original.endLineInclusive < original.startLine) {
            return markdown
        }
        val before = lines.subList(0, original.startLine).joinToString("\n")
        val afterStart = (original.endLineInclusive + 1).coerceAtMost(lines.size)
        val after = lines.subList(afterStart, lines.size).joinToString("\n")
        val fenceTag = if (replacement.isAioScript) "aio" else "html"
        val block = "```$fenceTag\n${replacement.rawSource.trim()}\n```"
        return listOf(before, block, after)
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    fun looksLikeCreationFence(cleanLang: String, trimmed: String): Boolean {
        if (trimmed.length < 32) return false
        if (cleanLang == "aio-action" || cleanLang == "aio-widget" || cleanLang == "widget") return false
        if (cleanLang.startsWith("file:")) return false
        if (cleanLang in CREATION_LANGS) return true
        if (AioFormat.isAioSource(trimmed)) return true
        val isFullHtmlDoc = trimmed.contains("<!doctype html", ignoreCase = true) ||
            (trimmed.contains("<html", ignoreCase = true) && trimmed.contains("</html>", ignoreCase = true))
        if (isFullHtmlDoc) return true
        val isSubstantialHtml = cleanLang in HTML_LANGS &&
            trimmed.length >= 80 &&
            (trimmed.contains("<html", ignoreCase = true) ||
                trimmed.contains("<!doctype", ignoreCase = true) ||
                trimmed.contains("<body", ignoreCase = true) ||
                trimmed.contains("<canvas", ignoreCase = true) ||
                trimmed.contains("<script", ignoreCase = true) ||
                trimmed.contains("<style", ignoreCase = true) ||
                trimmed.contains("<svg", ignoreCase = true))
        if (isSubstantialHtml) return true
        val isStandaloneSvg = cleanLang == "svg" &&
            trimmed.length >= 120 &&
            trimmed.contains("<svg", ignoreCase = true) &&
            trimmed.contains("</svg>", ignoreCase = true)
        if (isStandaloneSvg) return true
        val isJsonEnvelope = (cleanLang == "json" || cleanLang.isBlank()) &&
            trimmed.startsWith("{") &&
            trimmed.contains("\"code\"") &&
            (trimmed.contains("<!doctype", ignoreCase = true) ||
                trimmed.contains("<html", ignoreCase = true) ||
                trimmed.contains("<canvas", ignoreCase = true))
        return isJsonEnvelope
    }
}
