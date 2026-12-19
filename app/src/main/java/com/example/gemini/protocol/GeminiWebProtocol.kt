package com.example.gemini.protocol

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin Gemini web-session protocol codec (Spec v2 Sections 6, 7, 8).
 * Reference protocol shape derived from HanaokaYuzu/Gemini-API:
 * - Bootstrap page: https://gemini.google.com/app (extracts SNlM0e, cfb2h/bl, FdrFJe/f.sid)
 * - StreamGenerate: https://gemini.google.com/_/BardChatUi/data/assistant.lamda.BardFrontendService/StreamGenerate
 * - RotateCookies: https://accounts.google.com/RotateCookies
 * - BatchExecute: https://gemini.google.com/_/BardChatUi/data/batchexecute
 *
 * ZERO Android imports. Model header values are configurable data, never hardcoded forever.
 */
object GeminiWebProtocol {
    const val HOST_GEMINI = "gemini.google.com"
    const val HOST_ACCOUNTS = "accounts.google.com"

    const val URL_APP = "https://gemini.google.com/app"
    const val URL_STREAM_GENERATE =
        "https://gemini.google.com/_/BardChatUi/data/assistant.lamda.BardFrontendService/StreamGenerate"
    const val URL_ROTATE_COOKIES = "https://accounts.google.com/RotateCookies"
    const val URL_BATCH_EXECUTE = "https://gemini.google.com/_/BardChatUi/data/batchexecute"
    const val HEADER_MODEL = "x-goog-ext-525001261-jspb"

    const val COOKIE_1PSID = "__Secure-1PSID"
    const val COOKIE_1PSIDTS = "__Secure-1PSIDTS"

    private val SNLM0E_REGEXES = listOf(
        Regex(""""SNlM0e"\s*:\s*"([^"]+)""""),
        Regex("""'SNlM0e'\s*:\s*'([^']+)'""")
    )
    private val BL_REGEXES = listOf(
        Regex(""""cfb2h"\s*:\s*"([^"]+)""""),
        Regex("""boq_assistant-bard-web-server_[A-Za-z0-9._-]+""")
    )
    private val FSID_REGEXES = listOf(
        Regex(""""FdrFJe"\s*:\s*"(-?[0-9]+)"""")
    )

    private val URL_REGEX = Regex("""https?://[^\s"'\\<>]+""")
    private val IMAGE_HOST_HINTS = listOf(
        "lh3.googleusercontent.com",
        "lh4.googleusercontent.com",
        "lh5.googleusercontent.com",
        "googleusercontent.com/gg/",
        "googleusercontent.com/rd-gg"
    )
    private val AUDIO_HINTS = listOf(".mp3", ".wav", ".ogg", ".m4a", "audio/", "music", "podcast")
    private val VIDEO_GATED_HINTS = listOf(
        "upgrade to google ai",
        "video generation requires",
        "veo is available with",
        "requires a paid plan"
    )

    val DEFAULT_EDITABLE_MODELS: List<ModelInfo> = listOf(
        ModelInfo(
            id = "gemini-web-auto",
            displayName = "Gemini (Account Default)",
            headerValue = "",
            supportsThinking = true,
            supportsImage = true,
            supportsAudio = true,
            isLimitedTier = false
        ),
        ModelInfo(
            id = "gemini-web-fast",
            displayName = "Gemini Fast",
            headerValue = "[1,null,null,null,\"fast\"]",
            supportsThinking = false,
            supportsImage = true,
            supportsAudio = true,
            isLimitedTier = false
        ),
        ModelInfo(
            id = "gemini-web-thinking",
            displayName = "Gemini Thinking",
            headerValue = "[1,null,null,null,\"thinking\"]",
            supportsThinking = true,
            supportsImage = true,
            supportsAudio = true,
            isLimitedTier = true
        )
    )

    fun extractBootstrapTokens(html: String): BootstrapTokens? {
        if (html.isBlank()) return null
        val snlm0e = SNLM0E_REGEXES.firstNotNullOfOrNull { it.find(html)?.groupValues?.getOrNull(1) }
            ?: return null
        val buildLabel = BL_REGEXES.firstNotNullOfOrNull { regex ->
            val m = regex.find(html)
            m?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: m?.value
        }.orEmpty()
        val fSid = FSID_REGEXES.firstNotNullOfOrNull { it.find(html)?.groupValues?.getOrNull(1) }.orEmpty()
        return BootstrapTokens(
            snlm0e = snlm0e,
            buildLabel = buildLabel,
            fSid = fSid,
            discoveredModels = DEFAULT_EDITABLE_MODELS
        )
    }

    fun isSignInOrConsentPage(html: String): GeminiErrorCode? {
        val lower = html.lowercase()
        return when {
            "accounts.google.com/servicelogin" in lower ||
                "servicelogin" in lower && "snlm0e" !in lower -> GeminiErrorCode.AUTH_EXPIRED
            "consent.google.com" in lower ||
                "before you continue to google" in lower -> GeminiErrorCode.CONSENT_OR_REGION
            "not available in your country" in lower ||
                "unsupported region" in lower -> GeminiErrorCode.CONSENT_OR_REGION
            else -> null
        }
    }

    fun buildStreamGenerateUrl(tokens: BootstrapTokens, reqId: Int): String {
        val params = buildList {
            if (tokens.buildLabel.isNotBlank()) add("bl=${urlEncode(tokens.buildLabel)}")
            if (tokens.fSid.isNotBlank()) add("f.sid=${urlEncode(tokens.fSid)}")
            add("hl=en")
            add("_reqid=$reqId")
            add("rt=c")
        }
        return "$URL_STREAM_GENERATE?${params.joinToString("&")}"
    }

    fun buildStreamGenerateFormBody(
        prompt: String,
        tokens: BootstrapTokens,
        remoteIds: RemoteChatIds = RemoteChatIds()
    ): String {
        val escapedPrompt = escapeJsonString(prompt)
        val cid = if (remoteIds.conversationId.isNotBlank()) "\"${escapeJsonString(remoteIds.conversationId)}\"" else "\"\""
        val rid = if (remoteIds.responseId.isNotBlank()) "\"${escapeJsonString(remoteIds.responseId)}\"" else "\"\""
        val rcid = if (remoteIds.candidateId.isNotBlank()) "\"${escapeJsonString(remoteIds.candidateId)}\"" else "\"\""
        val innerPayload = "[[$escapedPrompt,0,null,null,null,null,0],[\"en\"],[$cid,$rid,$rcid,null,null,null,null,null,null,\"\"]]"
        val outerPayload = "[null,\"${escapeJsonStringRaw(innerPayload)}\"]"
        return "f.req=${urlEncode(outerPayload)}&at=${urlEncode(tokens.snlm0e)}&"
    }

    fun buildRotateCookiesBody(): String = """[000,"-0000000000000000000"]"""

    fun buildListChatsBatchBody(): String {
        val req = """[[["MaZiqc","[20,null,[0,null,1]]",null,"generic"]]]"""
        return "f.req=${urlEncode(req)}&"
    }

    fun parseCookieHeader(rawHeader: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        rawHeader.split(";").forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val k = part.substring(0, idx).trim()
                val v = part.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    result[k] = v
                }
            }
        }
        return result
    }

    fun hasMinimumAuthCookie(cookies: Map<String, String>): Boolean =
        cookies[COOKIE_1PSID]?.isNotBlank() == true

    fun formatCookieHeader(cookies: Map<String, String>): String =
        cookies.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .joinToString("; ") { "${it.key}=${it.value}" }

    fun classifyHttpOrFrameError(
        httpStatus: Int?,
        bodySnippet: String
    ): GeminiErrorCode {
        val lower = bodySnippet.lowercase()
        return when {
            httpStatus == 401 -> GeminiErrorCode.AUTH_EXPIRED
            httpStatus == 429 || "resource_exhausted" in lower || "rate limit" in lower ||
                "quota" in lower || "reached your limit" in lower -> GeminiErrorCode.RATE_LIMITED
            httpStatus == 403 && ("consent" in lower || "region" in lower) -> GeminiErrorCode.CONSENT_OR_REGION
            httpStatus == 403 || "snlm0e" in lower && "invalid" in lower || "token" in lower && "expired" in lower ->
                GeminiErrorCode.TOKEN_STALE
            httpStatus != null && httpStatus >= 500 -> GeminiErrorCode.BUSY
            "overloaded" in lower || "try again later" in lower || "busy" in lower -> GeminiErrorCode.BUSY
            "not available in your country" in lower || "before you continue" in lower ->
                GeminiErrorCode.CONSENT_OR_REGION
            VIDEO_GATED_HINTS.any { it in lower } -> GeminiErrorCode.CAPABILITY_UNAVAILABLE
            else -> GeminiErrorCode.PROTOCOL_CHANGED
        }
    }

    fun computeTextDelta(previousFullText: String, nextFullText: String): String {
        if (nextFullText.isEmpty()) return ""
        if (previousFullText.isEmpty()) return nextFullText
        return if (nextFullText.startsWith(previousFullText)) {
            nextFullText.substring(previousFullText.length)
        } else {
            val shared = previousFullText.commonPrefixWith(nextFullText).length
            nextFullText.substring(shared)
        }
    }

    /**
     * Parses a framed Gemini response body (stripping `)]}'` prefix and splitting length-prefixed chunks).
     * Returns extracted text, thought, remote IDs, media items, or error classification.
     */
    class StreamFrameParser {
        private var lastFullText: String = ""
        private var lastThought: String = ""
        private var lastRemoteIds: RemoteChatIds = RemoteChatIds()
        private val seenMediaUrls = linkedSetOf<String>()
        private val collectedMedia = mutableListOf<GeminiMediaItem>()

        fun parseChunk(rawBuffer: String): Pair<GeminiEvent.TextDelta?, ParsedFrameResult> {
            val cleaned = rawBuffer.removePrefix(")]}'").trim()
            if (cleaned.isEmpty()) return null to ParsedFrameResult(remoteIds = lastRemoteIds)

            val candidateChunks = splitFramedLines(cleaned)
            var bestText = lastFullText
            var bestThought = lastThought
            var errorCode: GeminiErrorCode? = null
            var errorMsg = ""
            var videoGated = false

            for (chunk in candidateChunks) {
                if (!chunk.contains("wrb.fr") && !chunk.contains("\"er\"")) continue
                val lower = chunk.lowercase()
                if (lower.contains("reached your limit") || lower.contains("resource_exhausted")) {
                    errorCode = GeminiErrorCode.RATE_LIMITED
                    errorMsg = "Gemini account limit reached."
                }
                if (VIDEO_GATED_HINTS.any { it in lower }) {
                    videoGated = true
                }

                // Extract decoded inner JSON payload from wrb.fr envelope
                val inner = extractWrbInnerPayload(chunk) ?: continue

                // Extract remote IDs (c_..., r_..., rc_...) from unescaped inner payload (or outer chunk)
                val idSearchSpace = "$inner\n$chunk"
                val cid = Regex(""""(c_[A-Za-z0-9_-]{8,})"""").find(idSearchSpace)?.groupValues?.getOrNull(1)
                val rid = Regex(""""(r_[A-Za-z0-9_-]{8,})"""").find(idSearchSpace)?.groupValues?.getOrNull(1)
                val rcid = Regex(""""(rc_[A-Za-z0-9_-]{8,})"""").find(idSearchSpace)?.groupValues?.getOrNull(1)
                if (!cid.isNullOrBlank() || !rid.isNullOrBlank() || !rcid.isNullOrBlank()) {
                    lastRemoteIds = lastRemoteIds.copy(
                        conversationId = cid ?: lastRemoteIds.conversationId,
                        responseId = rid ?: lastRemoteIds.responseId,
                        candidateId = rcid ?: lastRemoteIds.candidateId
                    )
                }

                val extractedText = extractPrimaryCandidateText(inner)
                if (extractedText.length >= bestText.length && extractedText.isNotBlank()) {
                    bestText = extractedText
                }
                val extractedThought = extractThoughtText(inner)
                if (extractedThought.length > bestThought.length) {
                    bestThought = extractedThought
                }

                // Extract media URLs (images, audio, music, podcast)
                URL_REGEX.findAll(inner).forEach { match ->
                    val rawUrl = match.value.trimEnd('\\', '"', ')', ']', ',')
                    if (rawUrl in seenMediaUrls) return@forEach
                    val uLower = rawUrl.lowercase()
                    when {
                        AUDIO_HINTS.any { it in uLower } -> {
                            seenMediaUrls.add(rawUrl)
                            val kind = when {
                                "podcast" in uLower -> "podcast"
                                "music" in uLower -> "music"
                                else -> "audio"
                            }
                            collectedMedia.add(
                                GeminiMediaItem(
                                    url = rawUrl,
                                    mimeType = "audio/mpeg",
                                    title = kind.replaceFirstChar { it.uppercase() },
                                    mediaKind = kind
                                )
                            )
                        }
                        IMAGE_HOST_HINTS.any { it in uLower } && !uLower.contains("avatar") && !uLower.contains("favicon") -> {
                            seenMediaUrls.add(rawUrl)
                            collectedMedia.add(
                                GeminiMediaItem(
                                    url = rawUrl,
                                    mimeType = "image/png",
                                    title = "Generated image",
                                    mediaKind = "image"
                                )
                            )
                        }
                    }
                }
            }

            val delta = computeTextDelta(lastFullText, bestText)
            val deltaEvent = if (delta.isNotEmpty()) {
                lastFullText = bestText
                GeminiEvent.TextDelta(delta = delta, fullText = bestText)
            } else {
                null
            }
            if (bestThought.isNotEmpty()) lastThought = bestThought

            return deltaEvent to ParsedFrameResult(
                text = bestText,
                thought = bestThought,
                remoteIds = lastRemoteIds,
                media = collectedMedia.toList(),
                errorCode = errorCode,
                errorMessage = errorMsg,
                isVideoPlanGated = videoGated
            )
        }

        private fun splitFramedLines(cleaned: String): List<String> {
            val out = mutableListOf<String>()
            cleaned.lines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("[[")) {
                    out.add(trimmed)
                }
            }
            if (out.isEmpty() && cleaned.contains("[[")) {
                out.add(cleaned)
            }
            return out
        }

        private fun extractWrbInnerPayload(wrbLine: String): String? {
            val marker = "\"wrb.fr\",null,\""
            val startIdx = wrbLine.indexOf(marker)
            if (startIdx < 0) return null
            val contentStart = startIdx + marker.length
            val sb = StringBuilder()
            var i = contentStart
            while (i < wrbLine.length) {
                val c = wrbLine[i]
                if (c == '\\' && i + 1 < wrbLine.length) {
                    val next = wrbLine[i + 1]
                    when (next) {
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        'u' -> {
                            if (i + 5 < wrbLine.length) {
                                val hex = wrbLine.substring(i + 2, i + 6)
                                val code = hex.toIntOrNull(16)
                                if (code != null) {
                                    sb.append(code.toChar())
                                    i += 4
                                } else sb.append("\\u")
                            }
                        }
                        else -> sb.append(next)
                    }
                    i += 2
                } else if (c == '"') {
                    break
                } else {
                    sb.append(c)
                    i++
                }
            }
            return sb.toString().takeIf { it.isNotBlank() }
        }

        private fun extractPrimaryCandidateText(innerJson: String): String {
            // Typical Bard/Gemini candidate text appears right after ["rc_...",["<text>"]]
            val candidateRegex = Regex(""""rc_[A-Za-z0-9_-]+"\s*,\s*\[\s*"((?:\\.|[^"\\])*)"(?:\s*[,\]])""")
            val match = candidateRegex.find(innerJson) ?: return ""
            return unescapeJsonString(match.groupValues[1])
        }

        private fun extractThoughtText(innerJson: String): String {
            val thoughtRegex = Regex(""""thought"\s*:\s*"((?:\\.|[^"\\])*)"""")
            return thoughtRegex.find(innerJson)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString).orEmpty()
        }
    }

    /**
     * Parses current & weekly usage figures from Gemini usage payload text.
     * Never invents numbers: returns null when real figures cannot be parsed.
     */
    object UsageSnapshotParser {
        private val PERCENT_REGEX = Regex("""(\d{1,3})\s*%""")
        private val RESET_TIME_REGEX = Regex("""resets?\s+(?:at\s+|on\s+)?([A-Za-z]{3,9}\s+\d{1,2}|\d{1,2}:\d{2}\s*(?:AM|PM)?)""", RegexOption.IGNORE_CASE)

        fun parse(rawText: String, nowEpochMs: Long = System.currentTimeMillis()): UsageSnapshot? {
            if (rawText.isBlank()) return null
            val percents = PERCENT_REGEX.findAll(rawText)
                .mapNotNull { it.groupValues[1].toIntOrNull()?.takeIf { n -> n in 0..100 } }
                .toList()
            if (percents.isEmpty()) return null
            val resets = RESET_TIME_REGEX.findAll(rawText)
                .map { it.groupValues[1].trim() }
                .toList()
            return UsageSnapshot(
                currentPercent = percents.firstOrNull(),
                currentResetsAt = resets.firstOrNull(),
                weeklyPercent = percents.getOrNull(1),
                weeklyResetsAt = resets.getOrNull(1),
                readAtEpochMs = nowEpochMs,
                isEstimated = false
            )
        }
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun escapeJsonString(value: String): String = "\"${escapeJsonStringRaw(value)}\""

    private fun escapeJsonStringRaw(value: String): String = buildString(value.length + 16) {
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun unescapeJsonString(raw: String): String = buildString(raw.length) {
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val n = raw[i + 1]) {
                    'n' -> append('\n')
                    'r' -> append('\r')
                    't' -> append('\t')
                    '"' -> append('"')
                    '\\' -> append('\\')
                    '/' -> append('/')
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val hex = raw.substring(i + 2, i + 6).toIntOrNull(16)
                            if (hex != null) {
                                append(hex.toChar())
                                i += 4
                            } else append("\\u")
                        }
                    }
                    else -> append(n)
                }
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }
}
