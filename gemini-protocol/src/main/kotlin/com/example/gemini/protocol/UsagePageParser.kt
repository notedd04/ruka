package com.example.gemini.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest

/**
 * Parses Gemini usage page / API payloads and batchexecute chat list/history RPCs cleanly.
 * Never fabricates usage percentages: missing data remains null until read from Gemini.
 */
object UsagePageParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val STYLE_OR_SCRIPT_RE = Regex("""(?is)<(style|script|noscript|svg)[^>]*>.*?</\1>""")
    private val HTML_TAG_RE = Regex("""(?is)<[^>]+>""")
    private val CONTEXTUAL_PERCENT_RE = Regex(
        """(?i)(?:current|daily|weekly|session|pro|ultra|usage|used|quota|limit|remaining|you(?:'ve| have)\s+used)[^%\n]{0,56}?(\d{1,3})\s*%"""
    )
    private val USED_SUFFIX_PERCENT_RE = Regex(
        """(?i)(\d{1,3})\s*%\s*(?:used|of\s+(?:your\s+)?(?:limit|quota|usage|allowance))"""
    )
    private val JSON_PERCENT_RE = Regex(
        """(?i)["'](?:usagePercent|usedPercent|quotaPercent|percentUsed)["']\s*:\s*(\d{1,3})"""
    )
    private val WEEKLY_PERCENT_RE = Regex("""(?i)weekly[^%\n]{0,56}?(\d{1,3})\s*%""")
    private val RESET_TIME_RE = Regex(
        """(?i)resets?\s+(?:at\s+|on\s+|in\s+)?((?:tomorrow|today)\s+at\s+\d{1,2}:\d{2}\s*(?:AM|PM)?|[A-Za-z]{3,9}\s+\d{1,2}(?:,\s*\d{1,2}:\d{2}\s*(?:AM|PM)?)?|\d{1,2}:\d{2}\s*(?:AM|PM)?|\d+\s*(?:hr|hrs|hour|hours)\s*\d+\s*(?:min|mins|minute|minutes)|\d+\s*(?:min|mins|minute|minutes|hr|hrs|hour|hours|day|days))"""
    )

    fun parseUsageHtmlOrJson(
        rawBody: String,
        nowMillis: Long = System.currentTimeMillis()
    ): UsageSnapshot? {
        if (rawBody.isBlank()) return null
        val clean = ProtocolRedactor.redact(rawBody)
        val visibleText = clean
            .replace(STYLE_OR_SCRIPT_RE, " ")
            .replace(HTML_TAG_RE, " ")
            .replace("&nbsp;", " ")
            .replace("&middot;", "·")
            .replace(Regex("""[ \t\r]+"""), " ")

        val weeklyPct = WEEKLY_PERCENT_RE.find(visibleText)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..100 }

        val contextualMatches = buildList {
            CONTEXTUAL_PERCENT_RE.findAll(visibleText).forEach { m ->
                val pct = m.groupValues[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return@forEach
                add(m.range.first to pct)
            }
            USED_SUFFIX_PERCENT_RE.findAll(visibleText).forEach { m ->
                val pct = m.groupValues[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return@forEach
                add(m.range.first to pct)
            }
            JSON_PERCENT_RE.findAll(clean).forEach { m ->
                val pct = m.groupValues[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return@forEach
                add(m.range.first to pct)
            }
        }.sortedBy { it.first }
            .distinctBy { it.first / 12 }
            .map { it.second }

        val currentPct = contextualMatches.firstOrNull()
        val resolvedWeeklyPct = weeklyPct ?: contextualMatches.getOrNull(1)
        if (currentPct == null && resolvedWeeklyPct == null) return null

        val resets = RESET_TIME_RE.findAll(visibleText).map { it.groupValues[1].trim() }.toList()
        val currentResetLabel = resets.getOrNull(0)

        return UsageSnapshot(
            currentPercent = currentPct,
            currentResetAt = currentResetLabel,
            currentResetAtMillis = estimateResetAtMillis(currentResetLabel, nowMillis),
            weeklyPercent = resolvedWeeklyPct,
            weeklyResetAt = resets.getOrNull(1),
            readAtMillis = nowMillis,
            isEstimated = false
        )
    }

    private fun estimateResetAtMillis(label: String?, nowMillis: Long): Long? {
        val text = label?.trim()?.lowercase() ?: return null
        val compoundMatch = Regex("""^(\d+)\s*(?:hr|hrs|hour|hours)\s*(\d+)\s*(?:min|mins|minute|minutes)$""").find(text)
        if (compoundMatch != null) {
            val hrs = compoundMatch.groupValues[1].toLongOrNull() ?: 0L
            val mins = compoundMatch.groupValues[2].toLongOrNull() ?: 0L
            return nowMillis + (hrs * 3_600_000L) + (mins * 60_000L)
        }
        val relMatch = Regex("""^(\d+)\s*(min|mins|minute|minutes|hr|hrs|hour|hours|day|days)$""").find(text)
        if (relMatch != null) {
            val value = relMatch.groupValues[1].toLongOrNull() ?: return null
            val unitMs = when {
                relMatch.groupValues[2].startsWith("min") -> 60_000L
                relMatch.groupValues[2].startsWith("h") -> 3_600_000L
                else -> 86_400_000L
            }
            return nowMillis + (value * unitMs)
        }
        return null
    }

    /**
     * Parses batchexecute `MaZiqc` chat list response into RemoteChatSummary items.
     */
    fun parseChatListBatchResponse(rawResponse: String): List<RemoteChatSummary> {
        val innerPayload = extractFirstWrbPayload(rawResponse) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(innerPayload) }.getOrNull() as? JsonArray ?: return emptyList()
        val out = mutableListOf<RemoteChatSummary>()
        collectChatSummaries(root, out)
        return out.distinctBy { it.conversationId }
    }

    /**
     * Parses batchexecute `hNvQHb` single-chat history response into ordered turns.
     */
    fun parseChatHistoryBatchResponse(rawResponse: String): List<RemoteChatTurn> {
        val innerPayload = extractFirstWrbPayload(rawResponse) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(innerPayload) }.getOrNull() as? JsonArray ?: return emptyList()
        val turns = mutableListOf<RemoteChatTurn>()
        val entries = root.getOrNull(0) as? JsonArray ?: return emptyList()
        for (entry in entries) {
            val arr = entry as? JsonArray ?: continue
            // Typical Gemini history item: [ [cid, rid], [ [promptText] ], [[rcid, [answerText]]] ]
            val userText = findFirstUserPrompt(arr)
            if (!userText.isNullOrBlank()) {
                turns += RemoteChatTurn(isUser = true, text = userText)
            }
            val (rawModelText, historyMedia) = findModelReplyAndMedia(arr)
            val modelText = GeminiTextSanitizer.sanitizeFinalText(rawModelText)
            val meta = arr.getOrNull(0) as? JsonArray
            val rid = (meta?.getOrNull(1) as? JsonPrimitive)?.content.orEmpty()
            val slot3 = arr.getOrNull(3) as? JsonArray
            val candidates = slot3?.getOrNull(0) as? JsonArray
            val firstCand = candidates?.getOrNull(0) as? JsonArray
            val rcid = (firstCand?.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            if (modelText.isNotBlank() || historyMedia.isNotEmpty()) {
                turns += RemoteChatTurn(
                    isUser = false,
                    text = modelText,
                    responseId = rid,
                    choiceId = rcid,
                    mediaItems = historyMedia
                )
            }
        }
        return turns
    }

    private fun extractFirstWrbPayload(raw: String): String? {
        val lines = raw.lines()
        for (line in lines) {
            val trimmed = line.trim()
            if (!trimmed.startsWith("[")) continue
            val arr = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() as? JsonArray ?: continue
            for (el in arr) {
                val inner = el as? JsonArray ?: continue
                if ((inner.getOrNull(0) as? JsonPrimitive)?.content == "wrb.fr") {
                    val payload = (inner.getOrNull(2) as? JsonPrimitive)?.content
                    if (!payload.isNullOrBlank()) return payload
                }
            }
        }
        return null
    }

    private fun collectChatSummaries(el: JsonElement, out: MutableList<RemoteChatSummary>) {
        if (el !is JsonArray) return
        // Detect chat summary node pattern: ["c_...", "Title", null, ..., [epochSec, ...]]
        val first = (el.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val second = (el.getOrNull(1) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        if (first.startsWith("c_") && second.isNotBlank()) {
            out += RemoteChatSummary(
                conversationId = first,
                title = second.take(120)
            )
            return
        }
        el.forEach { collectChatSummaries(it, out) }
    }

    private fun findFirstUserPrompt(arr: JsonArray): String? {
        val slot2 = arr.getOrNull(2) as? JsonArray ?: return null
        val nested = slot2.getOrNull(0) as? JsonArray ?: return null
        return (nested.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content
    }

    private fun findModelReplyAndMedia(arr: JsonArray): Pair<String, List<GeminiMediaItem>> {
        val slot3 = arr.getOrNull(3) as? JsonArray ?: return "" to emptyList()
        val candidates = slot3.getOrNull(0) as? JsonArray ?: return "" to emptyList()
        val firstCand = candidates.getOrNull(0) as? JsonArray ?: return "" to emptyList()
        val parts = firstCand.getOrNull(1) as? JsonArray
        val rawText = if (parts != null) {
            val firstPrim = parts.getOrNull(0) as? JsonPrimitive
            if (firstPrim != null && firstPrim.isString && parts.size == 1) {
                firstPrim.content
            } else {
                parts.mapNotNull { extractHistoryTextPart(it).takeIf { s -> s.isNotBlank() } }
                    .joinToString("\n\n")
            }
        } else ""
        val media = extractHistoryMedia(firstCand, rawText)
        return rawText to media
    }

    private fun extractHistoryTextPart(el: JsonElement, depth: Int = 0): String {
        if (depth > 4) return ""
        return when (el) {
            is JsonPrimitive -> if (el.isString) el.content else ""
            is JsonArray -> el.mapNotNull { extractHistoryTextPart(it, depth + 1).takeIf { s -> s.isNotBlank() } }
                .joinToString("\n")
            is JsonObject -> {
                val direct = listOf("text", "content", "code", "html", "markdown").firstNotNullOfOrNull { k ->
                    (el[k] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content
                }
                if (!direct.isNullOrBlank()) {
                    val lang = (el["language"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
                    if ((el.containsKey("code") || el.containsKey("html")) && !direct.trimStart().startsWith("```")) {
                        val fence = lang.ifBlank { if (el.containsKey("html")) "html" else "" }
                        "```$fence\n$direct\n```"
                    } else direct
                } else {
                    el.values.mapNotNull { extractHistoryTextPart(it, depth + 1).takeIf { s -> s.isNotBlank() } }
                        .joinToString("\n")
                }
            }
            else -> ""
        }
    }

    private fun extractHistoryMedia(cand: JsonArray, rawText: String): List<GeminiMediaItem> {
        val out = mutableListOf<GeminiMediaItem>()
        val seen = LinkedHashSet<String>()
        val defaultMimeHint = when {
            rawText.contains("music_generation_content", ignoreCase = true) ||
                rawText.contains("here is your song", ignoreCase = true) ||
                rawText.contains("here's your song", ignoreCase = true) ||
                rawText.contains("here is your track", ignoreCase = true) ||
                rawText.contains("here's your track", ignoreCase = true) -> "audio/x-music"
            rawText.contains("audio_generation_content", ignoreCase = true) -> "audio/*"
            rawText.contains("video_generation_content", ignoreCase = true) -> "video/*"
            else -> ""
        }
        val coverKeys = setOf("coverarturl", "coverurl", "cover", "thumbnail", "thumbnailurl", "poster")
        fun isExplicitImageUrl(url: String): Boolean {
            val path = url.lowercase().substringBefore('?').substringBefore('#')
            return path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg") ||
                path.endsWith(".webp") || path.endsWith(".gif")
        }
        fun isExplicitAudioUrl(url: String): Boolean {
            val path = url.lowercase().substringBefore('?').substringBefore('#')
            return path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".wav") ||
                path.endsWith(".ogg") || path.endsWith(".aac") || path.endsWith(".opus") || path.endsWith(".flac")
        }
        fun mergeMime(found: String, inherited: String): String =
            if (inherited.equals("audio/x-music", ignoreCase = true) && found.startsWith("audio/", ignoreCase = true)) {
                inherited
            } else {
                found.ifBlank { inherited }
            }
        fun walk(el: JsonElement, titleHint: String = "", mimeHint: String = "") {
            when (el) {
                is JsonArray -> {
                    val prims = el.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim() }
                    val rawMime = prims.firstOrNull { it.startsWith("image/") || it.startsWith("audio/") || it.startsWith("video/") }.orEmpty()
                    val mime = mergeMime(rawMime, mimeHint)
                    val isAudioOrVideo = mime.startsWith("audio/", ignoreCase = true) || mime.startsWith("video/", ignoreCase = true)
                    val title = prims.firstOrNull {
                        it.length in 3..80 && !it.startsWith("http") && !it.startsWith("c_") &&
                            !it.startsWith("r_") && !it.startsWith("rc_") && !it.contains('/') && it.any { c -> c.isLetter() }
                    } ?: titleHint
                    el.forEach { child ->
                        val childStr = (child as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
                        if (isAudioOrVideo && childStr.isNotEmpty() && isExplicitImageUrl(childStr) && !isExplicitAudioUrl(childStr)) {
                            return@forEach
                        }
                        walk(child, title, mime)
                    }
                }
                is JsonObject -> {
                    val t = listOf("title", "name", "alt", "label").firstNotNullOfOrNull { k ->
                        (el[k] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content?.trim()
                    } ?: titleHint
                    val rawM = listOf("mimeType", "mime_type", "contentType").firstNotNullOfOrNull { k ->
                        (el[k] as? JsonPrimitive)?.takeIf { it.isString && it.content.contains('/') }?.content?.trim()
                    }.orEmpty()
                    val m = mergeMime(rawM, mimeHint)
                    val isAudioOrVideo = m.startsWith("audio/", ignoreCase = true) || m.startsWith("video/", ignoreCase = true)
                    el.entries.forEach { (k, v) ->
                        if (isAudioOrVideo && k.lowercase() in coverKeys) return@forEach
                        walk(v, t, m)
                    }
                }
                is JsonPrimitive -> if (el.isString) addHistoryMediaCandidate(el.content, out, seen, titleHint, mimeHint)
                else -> Unit
            }
        }
        cand.getOrNull(12)?.let { walk(it, mimeHint = defaultMimeHint) }
        for (i in 13 until cand.size) {
            if (i != 37) cand.getOrNull(i)?.let { walk(it, mimeHint = defaultMimeHint) }
        }
        val mdLinkRegex = Regex("""(!?)\[([^\]]*)]\(\s*((?:https?:|//|/(?:gg|gg-dl|rd-gg|rd-gg-dl|aida)/)[^\s)]+)\s*\)""", RegexOption.IGNORE_CASE)
        mdLinkRegex.findAll(rawText).forEach { m ->
            val hint = if (m.groupValues[1] == "!") "image/*" else defaultMimeHint
            addHistoryMediaCandidate(m.groupValues[3], out, seen, m.groupValues[2].trim(), hint)
        }
        return out
    }

    private fun addHistoryMediaCandidate(
        rawUrl: String,
        out: MutableList<GeminiMediaItem>,
        seen: MutableSet<String>,
        titleHint: String = "",
        mimeHint: String = ""
    ) {
        val raw = GeminiTextSanitizer.normalizeCandidateMediaUrl(rawUrl)
        if (!raw.startsWith("http://") && !raw.startsWith("https://")) return
        val lower = raw.lowercase()
        if (GeminiTextSanitizer.isIgnoredMediaUrl(lower)) return
        val path = lower.substringBefore('?').substringBefore('#')
        val mimeLower = mimeHint.lowercase()
        val titleLower = titleHint.lowercase()
        val isExplicitImgExt = path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg") ||
            path.endsWith(".webp") || path.endsWith(".gif")
        val kind = when {
            isExplicitImgExt -> GeminiMediaKind.IMAGE
            mimeLower.startsWith("audio/") -> when {
                lower.contains("podcast") || titleLower.contains("podcast") -> GeminiMediaKind.PODCAST
                lower.contains("voiceover") || titleLower.contains("voiceover") -> GeminiMediaKind.VOICEOVER
                mimeLower == "audio/x-music" || lower.contains("lyria") || lower.contains("music") ||
                    titleLower.contains("track") || titleLower.contains("song") ||
                    titleLower.contains("music") || titleLower.contains("beat") -> GeminiMediaKind.MUSIC
                else -> GeminiMediaKind.AUDIO
            }
            mimeLower.startsWith("video/") -> GeminiMediaKind.VIDEO
            lower.contains("lyria") && (lower.contains("googleusercontent.com") || lower.contains("usercontent.google.com")) -> GeminiMediaKind.MUSIC
            path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".wav") || path.endsWith(".ogg") ||
                path.endsWith(".aac") || path.endsWith(".opus") || path.endsWith(".flac") -> when {
                lower.contains("podcast") || titleLower.contains("podcast") -> GeminiMediaKind.PODCAST
                lower.contains("voiceover") || titleLower.contains("voiceover") -> GeminiMediaKind.VOICEOVER
                lower.contains("music") || titleLower.contains("track") || titleLower.contains("song") -> GeminiMediaKind.MUSIC
                else -> GeminiMediaKind.AUDIO
            }
            path.endsWith(".mp4") || path.endsWith(".webm") -> GeminiMediaKind.VIDEO
            lower.contains("googleusercontent.com/gg-dl") || lower.contains("googleusercontent.com/gg/") ||
                lower.contains("googleusercontent.com/rd-gg") || lower.contains("googleusercontent.com/aida") ||
                lower.contains("contrib.googleusercontent.com/") ||
                lower.contains("contribution.usercontent.google.com/") ||
                lower.contains("storage.googleapis.com/") ||
                mimeLower.startsWith("image/") -> GeminiMediaKind.IMAGE
            else -> return
        }
        if (!seen.add(raw)) return
        val mime = when {
            mimeLower == "audio/x-music" -> "audio/mpeg"
            mimeLower.startsWith("image/") || mimeLower.startsWith("audio/") || mimeLower.startsWith("video/") -> mimeLower
            kind == GeminiMediaKind.IMAGE -> "image/png"
            kind == GeminiMediaKind.VIDEO -> "video/mp4"
            else -> if (path.endsWith(".wav")) "audio/wav" else if (path.endsWith(".m4a")) "audio/mp4" else "audio/mpeg"
        }
        out += GeminiMediaItem(
            id = shortHash(raw),
            kind = kind,
            url = raw,
            mimeType = mime,
            title = titleHint.ifBlank { kind.name.lowercase().replaceFirstChar { it.uppercase() } }
        )
    }

    private fun shortHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /**
     * Parses batchexecute `CNgdBe` skills/gems payload when returned; returns empty if unsupported.
     */
    fun parseSkillsBatchResponse(rawResponse: String): List<RemoteSkillSummary> {
        val innerPayload = extractFirstWrbPayload(rawResponse) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(innerPayload) }.getOrNull() as? JsonArray ?: return emptyList()
        val out = mutableListOf<RemoteSkillSummary>()
        collectSkillSummaries(root, out)
        return out.distinctBy { it.id }
    }

    private fun collectSkillSummaries(el: JsonElement, out: MutableList<RemoteSkillSummary>) {
        if (el !is JsonArray) return
        val first = (el.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val meta = el.getOrNull(1) as? JsonArray
        val name = (meta?.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        if (first.isNotBlank() && first.length in 6..64 && !first.startsWith("c_") && name.isNotBlank()) {
            val desc = (meta?.getOrNull(1) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            out += RemoteSkillSummary(
                id = first,
                name = name.take(60),
                description = desc.take(160),
                slashCommand = if (slug.isNotBlank()) "/$slug" else ""
            )
            return
        }
        el.forEach { collectSkillSummaries(it, out) }
    }
}
