package com.example.gemini.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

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
            val modelText = findFirstModelReply(arr)
            val meta = arr.getOrNull(0) as? JsonArray
            val rid = (meta?.getOrNull(1) as? JsonPrimitive)?.content.orEmpty()
            if (!modelText.isNullOrBlank()) {
                turns += RemoteChatTurn(isUser = false, text = modelText, responseId = rid)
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

    private fun findFirstModelReply(arr: JsonArray): String? {
        val slot3 = arr.getOrNull(3) as? JsonArray ?: return null
        val candidates = slot3.getOrNull(0) as? JsonArray ?: return null
        val firstCand = candidates.getOrNull(0) as? JsonArray ?: return null
        val parts = firstCand.getOrNull(1) as? JsonArray ?: return null
        return (parts.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content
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
