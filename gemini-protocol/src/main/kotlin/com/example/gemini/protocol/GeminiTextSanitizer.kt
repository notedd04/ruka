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

    // Precompiled cleanup regexes (avoid recompiling per streaming frame)
    private val EMPTY_PARENS_REGEX = Regex("""\(\s*\)""")
    private val MULTI_SPACE_REGEX = Regex("""(?<=\S)[ \t]{2,}""")
    private val TRAILING_SPACES_REGEX = Regex("""[ \t]+\n""")
    private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")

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

    /**
     * Normalizes escaped, protocol-relative, site-relative, or Google-redirect-wrapped
     * media links into clean playable URLs before parsing or downloading.
     */
    fun normalizeCandidateMediaUrl(rawInput: String, depth: Int = 0): String {
        if (depth > 2) return rawInput.trim()
        var s = rawInput.trim()
            .trimStart('<', '"', '\'')
            .trimEnd('>', '"', '\'', '.', ',', ';')
            .trim()
        while (s.endsWith(')') && s.count { it == ')' } > s.count { it == '(' }) {
            s = s.dropLast(1).trimEnd('>', '"', '\'', '.', ',', ';').trim()
        }
        if (s.isEmpty()) return ""
        if (s.startsWith("data:", ignoreCase = true) ||
            s.startsWith("aio-audio://", ignoreCase = true) ||
            s.startsWith("aio-media://", ignoreCase = true) ||
            s.startsWith("aio-media-ref://", ignoreCase = true)
        ) {
            return s
        }
        if (s.contains("\\u003d", ignoreCase = true) ||
            s.contains("\\u0026", ignoreCase = true) ||
            s.contains("&amp;", ignoreCase = true) ||
            s.contains("\\/")
        ) {
            s = s.replace("\\u003d", "=", ignoreCase = true)
                .replace("\\u0026", "&", ignoreCase = true)
                .replace("&amp;", "&", ignoreCase = true)
                .replace("\\/", "/")
        }
        val low = s.lowercase()
        s = when {
            low.startsWith("https://") || low.startsWith("http://") -> s
            low.startsWith("//") && s.length > 4 && s.indexOf('.', 2) > 2 -> "https:$s"
            low.startsWith("/gg-dl/") || low.startsWith("/gg/") ||
                low.startsWith("/rd-gg-dl/") || low.startsWith("/rd-gg/") ||
                low.startsWith("/aida/") -> "https://lh3.googleusercontent.com$s"
            low.startsWith("lh") && low.contains(".googleusercontent.com/") -> "https://$s"
            low.startsWith("googleusercontent.com/") ||
                low.startsWith("storage.googleapis.com/") ||
                low.startsWith("contribution.usercontent.google.com/") ||
                low.startsWith("contrib.googleusercontent.com/") -> "https://$s"
            else -> s
        }
        val normLower = s.lowercase()
        if ((normLower.startsWith("http://") || normLower.startsWith("https://")) &&
            normLower.contains("google.") && normLower.contains("/url?")
        ) {
            val query = s.substringAfter('?', "")
            val unwrapped = unwrapGoogleRedirect(query, "")
            if (unwrapped.isNotBlank() && unwrapped != s) {
                return normalizeCandidateMediaUrl(unwrapped, depth + 1)
            }
        }
        return s
    }

    /** Cleans text for display while holding back incomplete trailing Google placeholder tokens during streaming. */
    fun sanitizeStreamingText(raw: String): String {
        if (raw.isEmpty()) return ""
        val hasHttp = raw.contains("http", ignoreCase = true)
        val hasCite = raw.contains("cite:", ignoreCase = true)
        val hasEmptyLink = raw.contains("]()") || raw.contains("()")
        val hasDoubleSpace = raw.contains("  ") || raw.contains("\t")
        if (!hasHttp && !hasCite && !hasEmptyLink && !hasDoubleSpace) {
            return raw
        }
        var cleaned = cleanCore(raw, hasHttp, hasCite, hasEmptyLink, hasDoubleSpace)
        if (hasCite) {
            cleaned = PARTIAL_CITE_TAIL_REGEX.replace(cleaned, "")
        }
        if (hasHttp) {
            cleaned = stripPartialTrailingPlaceholder(cleaned)
        }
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
            .replace(TRAILING_SPACES_REGEX, "\n")
            .replace(MULTI_NEWLINE_REGEX, "\n\n")
            .trim()
    }

    private fun cleanCore(
        raw: String,
        hasHttp: Boolean = raw.contains("http", ignoreCase = true),
        hasCite: Boolean = raw.contains("cite:", ignoreCase = true),
        hasEmptyLink: Boolean = raw.contains("]()") || raw.contains("()"),
        hasDoubleSpace: Boolean = raw.contains("  ") || raw.contains("\t")
    ): String {
        if (raw.isEmpty()) return ""
        if (!hasHttp && !hasCite && !hasEmptyLink && !hasDoubleSpace) return raw
        val hasFence = raw.contains("```")
        if (!hasFence) {
            return cleanSegment(raw, hasHttp, hasCite, hasEmptyLink, hasDoubleSpace)
        }
        val parts = raw.split("```")
        val sb = StringBuilder(raw.length)
        parts.forEachIndexed { idx, segment ->
            if (idx > 0) sb.append("```")
            if (idx % 2 == 1) {
                // Keep code fences untouched
                sb.append(segment)
            } else {
                sb.append(cleanSegment(segment, hasHttp, hasCite, hasEmptyLink, hasDoubleSpace))
            }
        }
        return sb.toString()
    }

    private fun cleanSegment(
        segment: String,
        hasHttp: Boolean,
        hasCite: Boolean,
        hasEmptyLink: Boolean,
        hasDoubleSpace: Boolean
    ): String {
        var seg = segment
        if (hasHttp) {
            if (seg.contains("google", ignoreCase = true) && seg.contains("/url?", ignoreCase = true)) {
                seg = GOOGLE_REDIRECT_MARKDOWN_REGEX.replace(seg) { m ->
                    val label = m.groupValues[1].trim()
                    val dest = unwrapGoogleRedirect(m.groupValues[2], "")
                    if (dest.isNotBlank() && label.isNotBlank()) "[$label]($dest)" else ""
                }
            }
            if (seg.contains("google", ignoreCase = true) || seg.contains("gstatic", ignoreCase = true) ||
                seg.contains("vertexaisearch", ignoreCase = true) || seg.contains("goo.gl", ignoreCase = true)
            ) {
                seg = INTERNAL_MARKDOWN_MEDIA_REGEX.replace(seg, "")
                seg = INTERNAL_BARE_PLACEHOLDER_REGEX.replace(seg, "")
            }
            if (seg.contains("google", ignoreCase = true) && seg.contains("/url?", ignoreCase = true)) {
                seg = GOOGLE_REDIRECT_URL_REGEX.replace(seg) { m -> unwrapGoogleRedirect(m.groupValues[1], m.value) }
            }
        }
        if (hasCite) {
            seg = CITE_TAG_REGEX.replace(seg, "")
        }
        if (hasEmptyLink || hasHttp) {
            seg = EMPTY_MARKDOWN_LINK_REGEX.replace(seg, "")
            if (seg.contains('(')) {
                seg = EMPTY_PARENS_REGEX.replace(seg, "")
            }
        }
        if (hasDoubleSpace || seg.contains("  ") || seg.contains('\t')) {
            // Clean doubled spaces left in the middle of sentences while preserving list indentation
            seg = MULTI_SPACE_REGEX.replace(seg, " ")
        }
        return seg
    }

    private fun unwrapGoogleRedirect(query: String, fallback: String): String {
        val params = query.split('&')
        val target = params.firstOrNull { it.startsWith("q=", ignoreCase = true) || it.startsWith("url=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
            ?: return fallback
        val decoded = runCatching { URLDecoder.decode(target, Charsets.UTF_8.name()) }.getOrNull()?.trim() ?: return fallback
        val low = decoded.lowercase()
        val resolved = when {
            low.startsWith("http://") || low.startsWith("https://") -> decoded
            low.startsWith("//") && decoded.length > 4 && decoded.indexOf('.', 2) > 2 -> "https:$decoded"
            low.startsWith("/gg-dl/") || low.startsWith("/gg/") ||
                low.startsWith("/rd-gg-dl/") || low.startsWith("/rd-gg/") ||
                low.startsWith("/aida/") -> "https://lh3.googleusercontent.com$decoded"
            else -> return fallback
        }
        return if (isIgnoredMediaUrl(resolved)) "" else resolved
    }
}
