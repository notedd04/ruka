package com.example.gemini.protocol

import java.net.URLDecoder

/**
 * Removes Gemini Web internal placeholder URLs, grounding tokens, and tracking wrappers
 * from streamed and finalized assistant text so raw Google plumbing never appears in chat.
 */
object GeminiTextSanitizer {
    // Markdown images or links wrapping internal Google plumbing/search/grounding URLs
    private val INTERNAL_MARKDOWN_MEDIA_REGEX = Regex(
        """!?\s*\[[^\]]*]\(\s*https?://(?:(?:www|lh\d+|encrypted-tbn\d*|fonts|accounts|support|policies|myaccount|play|maps|consent)\.)?(?:googleusercontent\.com/(?:[a-z0-9_]+_content|immersive_entry_chip|profile/picture|rd-gg-dl|rd-gg|gg-dl|gg|aida|a/)[^\s)]*|google\.[a-z.]+/(?:search|maps|imgres|aclk)[^\s)]*|vertexaisearch\.cloud\.google\.com/[^\s)]*|gstatic\.com/[^\s)]*|maps\.app\.goo\.gl/[^\s)]*)\s*\)""",
        RegexOption.IGNORE_CASE
    )

    // Markdown links wrapping google.com/url?q=... redirect tracking links -> unwrap or strip
    private val GOOGLE_REDIRECT_MARKDOWN_REGEX = Regex(
        """\[([^\]]*)]\(\s*https?://(?:www\.)?google\.[a-z.]+/url\?([^\s)]+)\s*\)""",
        RegexOption.IGNORE_CASE
    )

    // Any bare internal googleusercontent.com placeholder, Google search, vertexaisearch, or gstatic URL
    private val INTERNAL_BARE_PLACEHOLDER_REGEX = Regex(
        """https?://(?:(?:www|lh\d+|encrypted-tbn\d*|fonts|accounts|support|policies|consent)\.)?(?:googleusercontent\.com/(?:[a-z0-9_]+_content|immersive_entry_chip|profile/picture|rd-gg-dl|rd-gg|gg-dl|gg/|aida|a/)[^\s\)\]>,"']*|google\.[a-z.]+/(?:search\?|maps\?|imgres\?|aclk\?)[^\s\)\]>,"']*|vertexaisearch\.cloud\.google\.com/[^\s\)\]>,"']*|encrypted-tbn\d*\.gstatic\.com/[^\s\)\]>,"']*|gstatic\.com/images/[^\s\)\]>,"']*)""",
        RegexOption.IGNORE_CASE
    )

    // Unwrapped google.com/url?q=... redirect tracking links
    private val GOOGLE_REDIRECT_URL_REGEX = Regex(
        """https?://(?:www\.)?google\.[a-z.]+/url\?([^ \n\r\t\)\]>]+)""",
        RegexOption.IGNORE_CASE
    )

    // Inline Gemini Web citation markers like [cite: 1, 2] or [cite: 1]
    private val CITE_TAG_REGEX = Regex("""\s*\[cite:\s*[\d,\s\-–]+\]""", RegexOption.IGNORE_CASE)

    // Orphan markdown empty links left behind after placeholder stripping
    private val EMPTY_MARKDOWN_LINK_REGEX = Regex("""!?\s*\[\s*]\(\s*\)""")

    // Simple trailing [cite: ... marker check while streaming
    private val PARTIAL_CITE_TAIL_REGEX = Regex("""\s*\[cite:\s*[\d,\s\-–]*$""", RegexOption.IGNORE_CASE)

    private val INTERNAL_STREAM_HOST_PREFIXES = listOf(
        "googleusercontent.com",
        "lh3.googleusercontent.com",
        "lh4.googleusercontent.com",
        "lh5.googleusercontent.com",
        "lh6.googleusercontent.com",
        "google.com/search",
        "google.com/url",
        "google.com/maps",
        "google.com/imgres",
        "vertexaisearch.cloud.google.com",
        "encrypted-tbn0.gstatic.com",
        "encrypted-tbn1.gstatic.com",
        "encrypted-tbn2.gstatic.com",
        "encrypted-tbn3.gstatic.com",
        "gstatic.com",
        "consent.google.com",
        "accounts.google.com"
    )

    // Known non-content Google utility/placeholder hosts that should never be extracted as media cards
    private val IGNORED_MEDIA_HOST_FRAGMENTS = listOf(
        "googleusercontent.com/image_generation_content",
        "googleusercontent.com/youtube_content",
        "googleusercontent.com/map_content",
        "googleusercontent.com/action_card_content",
        "googleusercontent.com/immersive_entry_chip",
        "googleusercontent.com/card_content",
        "googleusercontent.com/google_search_content",
        "googleusercontent.com/music_generation_content",
        "googleusercontent.com/audio_generation_content",
        "googleusercontent.com/video_generation_content",
        "googleusercontent.com/file_content",
        "googleusercontent.com/lens_content",
        "googleusercontent.com/citation_content",
        "googleusercontent.com/entity_content",
        "googleusercontent.com/profile/picture",
        "vertexaisearch.cloud.google.com",
        "gstatic.com/images/branding",
        "gstatic.com/images/icons",
        "encrypted-tbn0.gstatic.com",
        "encrypted-tbn1.gstatic.com",
        "encrypted-tbn2.gstatic.com",
        "encrypted-tbn3.gstatic.com",
        "fonts.googleapis.com",
        "fonts.gstatic.com",
        "accounts.google.com",
        "consent.google.com",
        "support.google.com",
        "policies.google.com",
        "myaccount.google.com",
        "play.google.com",
        "maps.google.com",
        "maps.app.goo.gl",
        "www.google.com/search",
        "www.google.com/url",
        "www.google.com/maps",
        "google.com/search",
        "google.com/url",
        "schema.org",
        "/a/acg8",
        "favicon",
        "profile_images"
    )

    fun isIgnoredMediaUrl(rawUrl: String): Boolean {
        val lower = rawUrl.trim().lowercase()
        if (lower.isEmpty()) return true
        if (lower.startsWith("http://127.0.0.1") || lower.startsWith("http://localhost")) return false
        return IGNORED_MEDIA_HOST_FRAGMENTS.any { lower.contains(it) } ||
            (lower.contains("googleusercontent.com/") && lower.contains("_content/")) ||
            (lower.contains("googleusercontent.com/a/"))
    }

    /** Cleans text for display while holding back incomplete trailing Google placeholder tokens during streaming. */
    fun sanitizeStreamingText(raw: String): String {
        if (raw.isEmpty()) return ""
        var cleaned = cleanCore(raw)
        cleaned = PARTIAL_CITE_TAIL_REGEX.replace(cleaned, "")
        cleaned = stripPartialTrailingPlaceholder(cleaned)
        return cleaned
    }

    private fun stripPartialTrailingPlaceholder(text: String): String {
        val tailStart = (text.length - 260).coerceAtLeast(0)
        val tail = text.substring(tailStart)
        val httpIdx = tail.lastIndexOf("http://", ignoreCase = true)
            .let { h -> maxOf(h, tail.lastIndexOf("https://", ignoreCase = true)) }
        if (httpIdx < 0) return text

        val urlTail = tail.substring(httpIdx)
        // If there is already whitespace or closing paren after the URL, it's not an incomplete trailing URL.
        if (urlTail.any { it.isWhitespace() || it == ')' || it == ']' || it == '>' }) return text

        val schemeEnd = urlTail.indexOf("://") + 3
        val afterScheme = urlTail.substring(schemeEnd).lowercase().removePrefix("www.")
        // Never suppress our local media proxy URLs
        if (afterScheme.startsWith("127.0.0.1") || afterScheme.startsWith("localhost")) return text

        val cutIndexCandidate = tailStart + httpIdx
        val beforeUrl = text.substring(0, cutIndexCandidate)
        val insideIncompleteMarkdownLink = beforeUrl.endsWith("](") ||
            beforeUrl.substringAfterLast('\n').let { line ->
                val lb = line.lastIndexOf('[')
                val rb = line.lastIndexOf("](")
                lb >= 0 && rb > lb
            }

        val matchesInternalPrefix = INTERNAL_STREAM_HOST_PREFIXES.any { prefix ->
            prefix.startsWith(afterScheme) || afterScheme.startsWith(prefix)
        }
        val isShortAmbiguousHost = afterScheme.length < 22 && !afterScheme.contains('/')
        val isPartialInternalHost = matchesInternalPrefix ||
            (insideIncompleteMarkdownLink && isShortAmbiguousHost) ||
            (afterScheme.startsWith("google") && (!afterScheme.contains('/') ||
                afterScheme.startsWith("google.com/url") ||
                afterScheme.startsWith("google.com/search") ||
                afterScheme.startsWith("google.com/maps") ||
                afterScheme.startsWith("googleusercontent.com")))
        if (!isPartialInternalHost) return text

        var cutIndex = cutIndexCandidate
        // If wrapped in an incomplete markdown link/image like `![alt](https://www.google...`
        val lineStart = text.lastIndexOf('\n', (cutIndex - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val openBracket = beforeUrl.lastIndexOf('[', startIndex = (beforeUrl.length - 1).coerceAtLeast(0))
        if (openBracket >= lineStart && cutIndex - openBracket <= 96 && beforeUrl.substring(openBracket).contains("](")) {
            cutIndex = if (openBracket > 0 && text[openBracket - 1] == '!') openBracket - 1 else openBracket
        }
        return text.substring(0, cutIndex).trimEnd(' ', '\t')
    }

    /** Cleans finalized assistant text, collapsing orphan blank lines left after removing placeholders. */
    fun sanitizeFinalText(raw: String): String {
        if (raw.isEmpty()) return ""
        return cleanCore(raw)
            .replace(Regex("""[ \t]+\n"""), "\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun cleanCore(raw: String): String {
        if (raw.isEmpty()) return ""
        val parts = raw.split("```")
        val sb = StringBuilder(raw.length)
        parts.forEachIndexed { idx, segment ->
            if (idx > 0) sb.append("```")
            if (idx % 2 == 1) {
                // Keep code fences untouched
                sb.append(segment)
            } else {
                var seg = segment
                seg = GOOGLE_REDIRECT_MARKDOWN_REGEX.replace(seg) { m ->
                    val label = m.groupValues[1].trim()
                    val dest = unwrapGoogleRedirect(m.groupValues[2], "")
                    if (dest.isNotBlank() && label.isNotBlank()) "[$label]($dest)" else ""
                }
                seg = INTERNAL_MARKDOWN_MEDIA_REGEX.replace(seg, "")
                seg = INTERNAL_BARE_PLACEHOLDER_REGEX.replace(seg, "")
                seg = GOOGLE_REDIRECT_URL_REGEX.replace(seg) { m -> unwrapGoogleRedirect(m.groupValues[1], m.value) }
                seg = CITE_TAG_REGEX.replace(seg, "")
                seg = EMPTY_MARKDOWN_LINK_REGEX.replace(seg, "")
                // Clean orphan punctuation left when trailing links are stripped (e.g., "() " or ", .")
                seg = seg.replace(Regex("""\(\s*\)"""), "")
                // Clean doubled spaces left in the middle of sentences while preserving list indentation
                seg = seg.replace(Regex("""(?<=\S)[ \t]{2,}"""), " ")
                sb.append(seg)
            }
        }
        return sb.toString()
    }

    private fun unwrapGoogleRedirect(query: String, fallback: String): String {
        val params = query.split('&')
        val target = params.firstOrNull { it.startsWith("q=", ignoreCase = true) || it.startsWith("url=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
            ?: return fallback
        val decoded = runCatching { URLDecoder.decode(target, Charsets.UTF_8.name()) }.getOrNull() ?: return fallback
        return if (decoded.startsWith("http://") || decoded.startsWith("https://")) {
            if (isIgnoredMediaUrl(decoded)) "" else decoded
        } else {
            fallback
        }
    }
}
