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
    private val PERCENT_RE = Regex("""(\d{1,3})\s*%""")
    private val RESET_TIME_RE = Regex(
        """(?i)resets?\s+(?:at\s+|on\s+)?([A-Za-z]{3,9}\s+\d{1,2}|\d{1,2}:\d{2}\s*(?:AM|PM)?|\d+\s*(?:min|hr|hour|day)s?)"""
    )

    fun parseUsageHtmlOrJson(
        rawBody: String,
        nowMillis: Long = System.currentTimeMillis()
    ): UsageSnapshot? {
        if (rawBody.isBlank()) return null
        val clean = ProtocolRedactor.redact(rawBody)

        // Attempt structured extraction first if the captured endpoint returns JSON
        val percents = PERCENT_RE.findAll(clean).mapNotNull { m ->
            m.groupValues[1].toIntOrNull()?.takeIf { it in 0..100 }
        }.toList()
        if (percents.isEmpty()) return null

        val resets = RESET_TIME_RE.findAll(clean).map { it.groupValues[1].trim() }.toList()
        val currentPct = percents.firstOrNull()
        val weeklyPct = if (percents.size >= 2) percents[1] else null

        return UsageSnapshot(
            currentPercent = currentPct,
            currentResetAt = resets.getOrNull(0),
            weeklyPercent = weeklyPct,
            weeklyResetAt = resets.getOrNull(1),
            readAtMillis = nowMillis,
            isEstimated = false
        )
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
