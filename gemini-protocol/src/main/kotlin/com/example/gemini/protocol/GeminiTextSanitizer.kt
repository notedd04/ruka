package com.example.gemini.protocol

import java.net.URLDecoder

/**
 * Removes Gemini Web internal placeholder URLs, grounding tokens, and tracking wrappers
 * from streamed and finalized assistant text so raw Google plumbing never appears in chat.
 */
object GeminiTextSanitizer {
    // Markdown images or links wrapping internal googleusercontent placeholder endpoints
    private val INTERNAL_MARKDOWN_MEDIA_REGEX = Regex(
        """!?\s*\[[^\]]*]\(\s*https?://(?:www\.)?googleusercontent\.com/(?:image_generation_content|youtube_content|map_content|action_card_content|immersive_entry_chip|card_content|google_search_content|music_generation_content|audio_generation_content|video_generation_content|file_content|lens_content|profile/picture|citation_content|entity_content|browse_content|web_content|weather_content|flight_content|hotel_content|shopping_content|local_content|product_content|search_content|news_content|stock_content|sport_content)[^\s)]*\s*\)""",
        RegexOption.IGNORE_CASE
    )

    // Any bare internal googleusercontent.com placeholder URL
    private val INTERNAL_BARE_PLACEHOLDER_REGEX = Regex(
        """https?://(?:www\.)?googleusercontent\.com/(?:[a-z0-9_]+_content|immersive_entry_chip|profile/picture)(?:/[^\s\)\]>,"']*)?""",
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

    private const val INTERNAL_HOST_PREFIX = "googleusercontent.com"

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
        "gstatic.com/images/branding",
        "gstatic.com/images/icons",
        "encrypted-tbn0.gstatic.com",
        "fonts.googleapis.com",
        "fonts.gstatic.com",
        "accounts.google.com",
        "support.google.com",
        "policies.google.com",
        "myaccount.google.com",
        "play.google.com",
        "maps.google.com",
        "www.google.com/search",
        "www.google.com/url",
        "www.google.com/maps",
        "schema.org",
        "/a/acg8",
        "favicon",
        "profile_images"
    )

    fun isIgnoredMediaUrl(rawUrl: String): Boolean {
        val lower = rawUrl.trim().lowercase()
        if (lower.isEmpty()) return true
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
        val tailStart = (text.length - 180).coerceAtLeast(0)
        val tail = text.substring(tailStart)
        val httpIdx = tail.lastIndexOf("http://", ignoreCase = true)
            .let { h -> maxOf(h, tail.lastIndexOf("https://", ignoreCase = true)) }
        if (httpIdx < 0) return text

        val urlTail = tail.substring(httpIdx)
        // If there is already whitespace or closing paren after the URL, it's not an incomplete trailing URL.
        if (urlTail.any { it.isWhitespace() || it == ')' || it == ']' || it == '>' }) return text

        val schemeEnd = urlTail.indexOf("://") + 3
        val afterScheme = urlTail.substring(schemeEnd).lowercase().removePrefix("www.")
        val isPartialInternalHost = afterScheme.isNotEmpty() && (
            INTERNAL_HOST_PREFIX.startsWith(afterScheme) && afterScheme.length >= 6 ||
                (afterScheme.startsWith("googleusercontent.com") && (
                    !afterScheme.contains("/") ||
                        afterScheme.contains("_content") ||
                        afterScheme.contains("image_") ||
                        afterScheme.contains("music_") ||
                        afterScheme.contains("audio_") ||
                        afterScheme.contains("video_") ||
                        afterScheme.contains("immersive_") ||
                        afterScheme.contains("profile/") ||
                        afterScheme.substringAfter("googleusercontent.com/").let { path ->
                            path.length <= 24 && !path.contains('.')
                        }
                    ))
            )
        if (!isPartialInternalHost) return text

        var cutIndex = tailStart + httpIdx
        // If wrapped in an incomplete markdown link/image like `![alt](http://googleuser`
        val beforeUrl = text.substring(0, cutIndex)
        if (beforeUrl.endsWith("](")) {
            val openBracket = beforeUrl.lastIndexOf('[')
            if (openBracket >= 0 && cutIndex - openBracket <= 64) {
                cutIndex = if (openBracket > 0 && text[openBracket - 1] == '!') openBracket - 1 else openBracket
            }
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
                // Keep code fences untouched except exact internal placeholder tokens
                sb.append(segment)
            } else {
                var seg = segment
                seg = INTERNAL_MARKDOWN_MEDIA_REGEX.replace(seg, "")
                seg = INTERNAL_BARE_PLACEHOLDER_REGEX.replace(seg, "")
                seg = GOOGLE_REDIRECT_URL_REGEX.replace(seg) { m -> unwrapGoogleRedirect(m.groupValues[1], m.value) }
                seg = CITE_TAG_REGEX.replace(seg, "")
                seg = EMPTY_MARKDOWN_LINK_REGEX.replace(seg, "")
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
