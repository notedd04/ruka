package com.example.gemini.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest

sealed interface ParsedStreamItem {
    data class TextUpdate(val delta: String, val fullTextSoFar: String) : ParsedStreamItem
    data class ThoughtUpdate(val delta: String, val fullThoughtSoFar: String) : ParsedStreamItem
    data class StatusUpdate(val label: String) : ParsedStreamItem
    data class HandleUpdate(val handle: ConversationHandle) : ParsedStreamItem
    data class MediaFound(val item: GeminiMediaItem) : ParsedStreamItem
    data class ProtocolError(
        val code: GeminiErrorCode,
        val message: String,
        val retryAfterSeconds: Int? = null,
        val redactedSample: String = ""
    ) : ParsedStreamItem
}

/**
 * Incremental streaming parser for Gemini StreamGenerate (`rt=c`) framed responses.
 * Ports the frame envelope parsing from HanaokaYuzu/Gemini-API with monotonic delta diffing
 * and defensive nested media/thought extraction.
 */
class FramedStreamParser(
    private val differ: DeltaDiffer = DeltaDiffer()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val lineBuffer = StringBuilder(4096)
    private var lineReadCursor = 0
    private var strippedAntiXssi = false
    private var expectedFrameSize: Int? = null
    private val frameAccumulator = StringBuilder(2048)

    private var latestHandle = ConversationHandle()
    private val discoveredMedia = LinkedHashMap<String, GeminiMediaItem>()
    private var sawAnyWrbFrame = false
    private var sawStreamTrailerWarning = false
    private var lastEmittedStatus = ""
    private var rememberedStreamMimeHint = ""
    private var rawSampleCount = 0

    fun currentHandle(): ConversationHandle = latestHandle
    fun currentText(): String = differ.currentText()
    fun currentThought(): String = differ.currentThought()
    fun currentMedia(): List<GeminiMediaItem> = discoveredMedia.values.toList()
    fun sawNonFatalTrailerWarning(): Boolean = sawStreamTrailerWarning

    fun feedChunk(chunk: String): List<ParsedStreamItem> {
        if (chunk.isEmpty()) return emptyList()
        lineBuffer.append(chunk)
        return drainBuffer(finalFlush = false)
    }

    fun finish(): List<ParsedStreamItem> {
        val items = drainBuffer(finalFlush = true).toMutableList()
        if (!sawAnyWrbFrame && items.none { it is ParsedStreamItem.ProtocolError }) {
            val leftover = remainingLineBuffer().trim()
            if (leftover.isNotBlank() && !leftover.startsWith(")]}'")) {
                classifyRawHtmlOrTextFailure(leftover)?.let { items += it }
            }
        }
        val leftoverFrame = frameAccumulator.toString().trim()
        if (leftoverFrame.isNotBlank() && items.none { it is ParsedStreamItem.ProtocolError } && differ.currentText().isBlank()) {
            items += ParsedStreamItem.ProtocolError(
                code = GeminiErrorCode.PROTOCOL_CHANGED,
                message = "Truncated trailing response frame from Gemini.",
                redactedSample = ProtocolRedactor.redactFrameSample(leftoverFrame, 800)
            )
        }
        return items
    }

    private fun remainingLineBuffer(): String =
        if (lineReadCursor >= lineBuffer.length) "" else lineBuffer.substring(lineReadCursor)

    private fun compactLineBufferIfNeeded() {
        if (lineReadCursor >= lineBuffer.length) {
            lineBuffer.setLength(0)
            lineReadCursor = 0
        } else if (lineReadCursor > 8192 && lineReadCursor * 2 >= lineBuffer.length) {
            lineBuffer.delete(0, lineReadCursor)
            lineReadCursor = 0
        }
    }

    private fun drainBuffer(finalFlush: Boolean): List<ParsedStreamItem> {
        val results = mutableListOf<ParsedStreamItem>()
        while (true) {
            val nl = lineBuffer.indexOf('\n', startIndex = lineReadCursor)
            val line = if (nl >= 0) {
                val end = if (nl > lineReadCursor && lineBuffer[nl - 1] == '\r') nl - 1 else nl
                val part = lineBuffer.substring(lineReadCursor, end)
                lineReadCursor = nl + 1
                part
            } else if (finalFlush && lineReadCursor < lineBuffer.length) {
                val end = if (lineBuffer[lineBuffer.length - 1] == '\r') lineBuffer.length - 1 else lineBuffer.length
                val part = lineBuffer.substring(lineReadCursor, end)
                lineBuffer.setLength(0)
                lineReadCursor = 0
                part
            } else {
                compactLineBufferIfNeeded()
                break
            }

            if (!strippedAntiXssi && line.trim() == ")]}'") {
                strippedAntiXssi = true
                continue
            }
            strippedAntiXssi = true

            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            if (expectedFrameSize == null && frameAccumulator.isEmpty() && trimmed.all { it.isDigit() }) {
                expectedFrameSize = trimmed.toIntOrNull()
                continue
            }

            if (expectedFrameSize != null) {
                if (frameAccumulator.isNotEmpty()) frameAccumulator.append('\n')
                frameAccumulator.append(line)
                val accText = frameAccumulator.toString().trim()
                if (accText.startsWith("[") && isLikelyCompleteJsonArray(accText)) {
                    val parsed = runCatching { json.parseToJsonElement(accText) }.getOrNull()
                    if (parsed != null) {
                        frameAccumulator.setLength(0)
                        expectedFrameSize = null
                        results += handleParsedEnvelope(parsed, accText)
                    }
                }
            } else {
                if (trimmed.startsWith("[") && frameAccumulator.isEmpty() && isLikelyCompleteJsonArray(trimmed)) {
                    val parsed = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
                    if (parsed != null) {
                        results += handleParsedEnvelope(parsed, trimmed)
                    } else {
                        frameAccumulator.append(line)
                    }
                } else {
                    if (frameAccumulator.isNotEmpty()) frameAccumulator.append('\n')
                    frameAccumulator.append(line)
                    val accText = frameAccumulator.toString().trim()
                    if (accText.startsWith("[") && isLikelyCompleteJsonArray(accText)) {
                        val parsed = runCatching { json.parseToJsonElement(accText) }.getOrNull()
                        if (parsed != null) {
                            frameAccumulator.setLength(0)
                            results += handleParsedEnvelope(parsed, accText)
                        }
                    }
                }
            }
        }
        return results
    }

    /** Fast O(n) check avoiding repeated expensive json.parseToJsonElement() calls on incomplete multi-line frames. */
    private fun isLikelyCompleteJsonArray(s: String): Boolean {
        val lastNonWs = s.trimEnd().lastOrNull() ?: return false
        if (lastNonWs != ']') return false
        var depth = 0
        var inString = false
        var escaped = false
        for (ch in s) {
            if (escaped) {
                escaped = false
                continue
            }
            if (inString) {
                when (ch) {
                    '\\' -> escaped = true
                    '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth < 0) return false
                }
            }
        }
        return depth == 0 && !inString
    }

    private fun handleParsedEnvelope(root: JsonElement, rawFrame: String): List<ParsedStreamItem> {
        val out = mutableListOf<ParsedStreamItem>()
        val outerArray = root as? JsonArray ?: return out

        // Some fixtures unwrap directly; standard rt=c sends [[ "wrb.fr", null, "<innerJson>" ], [ "e", ... ]]
        val frames = if (outerArray.firstOrNull() is JsonPrimitive) listOf(outerArray) else outerArray.mapNotNull { it as? JsonArray }

        for (frame in frames) {
            val frameType = (frame.getOrNull(0) as? JsonPrimitive)?.content.orEmpty()
            if (frameType == "e") {
                val errCode = (frame.getOrNull(1) as? JsonPrimitive)?.intOrNull
                if (errCode != null && errCode != 0 && errCode != 4) {
                    val hasProgress = latestHandle.conversationId.isNotBlank() ||
                        differ.currentText().isNotBlank() ||
                        discoveredMedia.isNotEmpty()
                    // gRPC 15 (DATA_LOSS) and mid-turn 1/2/13 trailers occur when Gemini Web finishes
                    // async media (Lyria music, images, canvas) or truncates the trailing chunk while
                    // the complete turn is already stored on Google's side. Keep draining and reconcile!
                    if (errCode == 15 || (hasProgress && (errCode == 1 || errCode == 2 || errCode == 13))) {
                        sawStreamTrailerWarning = true
                        emitStatusIfChanged("Syncing final result…", out)
                    } else {
                        out += classifyNumericError(errCode, rawFrame)
                    }
                }
                continue
            }
            if (frameType != "wrb.fr") continue
            sawAnyWrbFrame = true

            // Check wrb.fr slot 5 error object only if slot 2 payload is null AND slot 5 contains a real error
            val payloadStr = (frame.getOrNull(2) as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (payloadStr.isNullOrBlank()) {
                val errBlock = frame.getOrNull(5)
                if (errBlock != null && errBlock !is JsonNull && looksLikeRealErrorBlock(errBlock)) {
                    out += classifyWrbErrorBlock(errBlock, rawFrame)
                }
                continue
            }

            val innerRoot = runCatching { json.parseToJsonElement(payloadStr) }.getOrNull() as? JsonArray
            if (innerRoot == null) {
                if (differ.currentText().isBlank() && rawSampleCount++ < 2) {
                    out += ParsedStreamItem.ProtocolError(
                        code = GeminiErrorCode.PROTOCOL_CHANGED,
                        message = "Gemini client needs an update: unexpected frame body.",
                        redactedSample = ProtocolRedactor.redactFrameSample(rawFrame)
                    )
                }
                continue
            }

            // 1. Metadata tuple: innerRoot[1] = [cid, rid]
            val metaArr = innerRoot.getOrNull(1) as? JsonArray
            val cid = (metaArr?.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
            val rid = (metaArr?.getOrNull(1) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
            val titleHint = (innerRoot.getOrNull(2) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()

            // 2. Candidates: innerRoot[4]
            val candidates = innerRoot.getOrNull(4) as? JsonArray
            val primaryCand = candidates?.firstOrNull() as? JsonArray

            val rcid = (primaryCand?.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
            if (cid.isNotBlank() || rid.isNotBlank() || rcid.isNotBlank()) {
                val updated = latestHandle.copy(
                    conversationId = cid.ifBlank { latestHandle.conversationId },
                    responseId = rid.ifBlank { latestHandle.responseId },
                    choiceId = rcid.ifBlank { latestHandle.choiceId },
                    remoteTitle = titleHint.ifBlank { latestHandle.remoteTitle }
                )
                if (updated != latestHandle) {
                    latestHandle = updated
                    out += ParsedStreamItem.HandleUpdate(updated)
                }
            }

            // 3. Candidate text parts: primaryCand[1][0] (extract real media URLs before sanitizing placeholders)
            val textArray = primaryCand?.getOrNull(1) as? JsonArray
            val rawCumulativeText = extractCandidateText(textArray)
            val frameMimeHint = when {
                rawCumulativeText.contains("music_generation_content", ignoreCase = true) -> "audio/x-music"
                rawCumulativeText.contains("audio_generation_content", ignoreCase = true) -> "audio/*"
                rawCumulativeText.contains("video_generation_content", ignoreCase = true) -> "video/*"
                else -> ""
            }
            if (frameMimeHint.isNotBlank()) {
                rememberedStreamMimeHint = frameMimeHint
            }
            val streamMimeHint = frameMimeHint.ifBlank { rememberedStreamMimeHint }
            val cumulativeText = GeminiTextSanitizer.sanitizeStreamingText(rawCumulativeText)
            if (cumulativeText.isNotEmpty() || differ.currentText().isNotEmpty()) {
                val prev = differ.currentText()
                val delta = differ.pushText(cumulativeText)
                if (delta.isNotEmpty() || (cumulativeText.isNotEmpty() && cumulativeText != prev)) {
                    out += ParsedStreamItem.TextUpdate(delta = delta, fullTextSoFar = differ.currentText())
                }
            }

            // 4. Visible thinking (Gemini-API reads candidate[37][0][0] or candidate thinking block)
            val thoughtText = extractThoughtText(primaryCand)
            if (thoughtText.isNotEmpty()) {
                val prevT = differ.currentThought()
                val tDelta = differ.pushThought(thoughtText)
                if (tDelta.isNotEmpty() || thoughtText != prevT) {
                    out += ParsedStreamItem.ThoughtUpdate(delta = tDelta, fullThoughtSoFar = differ.currentThought())
                }
            }

            // 5. Structured media FIRST (explicit audio/music/video MIME slots win over bare URL heuristics)
            val structuredMedia = extractMediaItems(primaryCand, innerRoot, streamMimeHint)
            structuredMedia.forEach { item ->
                recordDiscoveredMedia(item, out)
            }
            // Fallback: scan raw text for media URLs not already emitted from structured slots
            if (rawCumulativeText.isNotBlank() &&
                (rawCumulativeText.contains("http", ignoreCase = true) ||
                    rawCumulativeText.contains("data:", ignoreCase = true) ||
                    rawCumulativeText.contains("googleusercontent.com", ignoreCase = true) ||
                    rawCumulativeText.contains("/rd-gg", ignoreCase = true) ||
                    rawCumulativeText.contains("/gg-dl/", ignoreCase = true))
            ) {
                extractMediaFromText(rawCumulativeText, streamMimeHint).forEach { item ->
                    recordDiscoveredMedia(item, out)
                }
            }

            // 6. Live Gemini activity status (real thinking headline, media generation, search, canvas)
            val liveStatus = extractLiveStatusLabel(
                rawCumulativeText = rawCumulativeText,
                thoughtText = differ.currentThought(),
                hasMedia = discoveredMedia.isNotEmpty(),
                latestMedia = discoveredMedia.values.lastOrNull(),
                isWritingText = cumulativeText.length > 24
            )
            if (!liveStatus.isNullOrBlank()) {
                emitStatusIfChanged(liveStatus, out)
            }
        }
        return out
    }

    private fun recordDiscoveredMedia(item: GeminiMediaItem, out: MutableList<ParsedStreamItem>) {
        val canonicalKey = canonicalMediaKey(item.url)
        val existingEntry = discoveredMedia.entries.firstOrNull { (k, v) ->
            k == item.id || canonicalMediaKey(v.url) == canonicalKey
        }
        if (existingEntry == null) {
            discoveredMedia[item.id] = item
            out += ParsedStreamItem.MediaFound(item)
            return
        }
        val existing = existingEntry.value
        val upgradeKind = existing.kind == GeminiMediaKind.IMAGE && item.kind != GeminiMediaKind.IMAGE
        val addCover = existing.coverArtUrl.isBlank() && item.coverArtUrl.isNotBlank() &&
            canonicalMediaKey(item.coverArtUrl) != canonicalKey
        val upgradeTitle = (existing.title.isBlank() || existing.title.equals(existing.kind.name, ignoreCase = true)) &&
            item.title.isNotBlank() && !item.title.equals(item.kind.name, ignoreCase = true)
        if (upgradeKind || addCover || upgradeTitle) {
            val merged = existing.copy(
                kind = if (upgradeKind) item.kind else existing.kind,
                mimeType = if (upgradeKind && item.mimeType.isNotBlank()) item.mimeType else existing.mimeType,
                coverArtUrl = if (addCover) item.coverArtUrl else existing.coverArtUrl,
                title = if (upgradeTitle) item.title else existing.title
            )
            if (merged != existing) {
                discoveredMedia[existingEntry.key] = merged
                out += ParsedStreamItem.MediaFound(merged)
            }
        }
    }

    private fun canonicalMediaKey(url: String): String {
        val norm = GeminiTextSanitizer.normalizeCandidateMediaUrl(url)
        if (norm.startsWith("data:", ignoreCase = true)) return norm.take(120)
        val withoutFrag = norm.substringBefore('#').substringBefore('?')
        val lower = withoutFrag.lowercase()
        val isGoogleCdn = lower.contains("googleusercontent.com") ||
            lower.contains("usercontent.google.com") ||
            lower.contains("ggpht.com")
        return if (isGoogleCdn) {
            // Only strip trailing Google resize parameters like =s512, =w1024-h1024, =s0
            withoutFrag.replace(Regex("""=[swh]\d+[^/]*$"""), "").lowercase()
        } else {
            withoutFrag.lowercase()
        }
    }

    private fun emitStatusIfChanged(label: String, out: MutableList<ParsedStreamItem>) {
        val clean = label.trim().take(72)
        if (clean.isNotEmpty() && clean != lastEmittedStatus) {
            lastEmittedStatus = clean
            out += ParsedStreamItem.StatusUpdate(clean)
        }
    }

    private fun extractLiveStatusLabel(
        rawCumulativeText: String,
        thoughtText: String,
        hasMedia: Boolean,
        latestMedia: GeminiMediaItem?,
        isWritingText: Boolean
    ): String? {
        // 1. Live generated media placeholder hints directly from Gemini
        if (rawCumulativeText.contains("music_generation_content", ignoreCase = true)) {
            return if (hasMedia) "Track ready" else "Composing track…"
        }
        if (rawCumulativeText.contains("audio_generation_content", ignoreCase = true)) {
            return if (hasMedia) "Audio ready" else "Creating audio…"
        }
        if (rawCumulativeText.contains("image_generation_content", ignoreCase = true)) {
            return if (hasMedia) "Image ready" else "Creating image…"
        }
        if (rawCumulativeText.contains("video_generation_content", ignoreCase = true)) {
            return if (hasMedia) "Video ready" else "Generating video…"
        }
        if (rawCumulativeText.contains("immersive_entry_chip", ignoreCase = true)) {
            return "Building interactive creation…"
        }
        if (rawCumulativeText.contains("google_search_content", ignoreCase = true)) {
            return "Searching the web…"
        }
        if (rawCumulativeText.contains("youtube_content", ignoreCase = true)) {
            return "Checking YouTube…"
        }
        if (rawCumulativeText.contains("map_content", ignoreCase = true)) {
            return "Checking Maps…"
        }
        // 2. If real media just arrived, reflect it immediately
        if (latestMedia != null) {
            val noun = when (latestMedia.kind) {
                GeminiMediaKind.MUSIC -> "Track ready"
                GeminiMediaKind.PODCAST -> "Podcast ready"
                GeminiMediaKind.VOICEOVER -> "Voiceover ready"
                GeminiMediaKind.AUDIO -> "Audio ready"
                GeminiMediaKind.VIDEO -> "Video ready"
                GeminiMediaKind.IMAGE -> "Image ready"
            }
            return noun
        }
        // 3. Extract the most recent Gemini bold thinking step headline (e.g. **Composing neo-soul chords**)
        if (thoughtText.isNotBlank() && !isWritingText) {
            val headline = THINKING_HEADLINE_REGEX.findAll(thoughtText)
                .lastOrNull()
                ?.groupValues?.getOrNull(1)
                ?.trim()
                ?.take(56)
            if (!headline.isNullOrBlank()) return headline
            return "Thinking…"
        }
        // 4. Reflect active code/response writing while keeping phase clear
        if (isWritingText) {
            val fenceCount = rawCumulativeText.windowed(3).count { it == "```" }
            if (fenceCount % 2 == 1) return "Writing code…"
            return "Writing response…"
        }
        return null
    }

    private fun looksLikeRealErrorBlock(errBlock: JsonElement): Boolean {
        val text = errBlock.toString()
        if (text == "[]" || text == "{}" || text == "[null]") return false
        val lower = text.lowercase()
        return "1052" in text || "1050" in text || "1037" in text || "1060" in text || "1013" in text ||
            "429" in text || "unauthenticated" in lower || "login" in lower || "xsrf" in lower ||
            "rate limit" in lower || "usage limit" in lower || "reached your limit" in lower ||
            "overload" in lower || "high demand" in lower || "unavailable" in lower ||
            "upgrade" in lower || "google ai ultra" in lower || "google ai pro" in lower ||
            "error" in lower
    }

    private fun extractCandidateText(textArray: JsonArray?): String {
        if (textArray == null || textArray.isEmpty()) return ""
        val first = textArray.getOrNull(0) as? JsonPrimitive
        if (first != null && first.isString) {
            // Usually cand[1][0] is the full cumulative response string; preserve exact string unless extra parts add content
            val extras = if (textArray.size > 1) {
                textArray.drop(1).mapNotNull { extractStructuredTextPart(it).takeIf { s -> s.isNotBlank() } }
            } else emptyList()
            return if (extras.isEmpty()) first.content else (listOf(first.content) + extras).joinToString("\n\n")
        }
        return textArray.mapNotNull { extractStructuredTextPart(it).takeIf { s -> s.isNotBlank() } }
            .joinToString("\n")
    }

    private fun extractStructuredTextPart(el: JsonElement, depth: Int = 0): String {
        if (depth > 4) return ""
        return when (el) {
            is JsonPrimitive -> if (el.isString) el.content else ""
            is JsonArray -> el.mapNotNull { extractStructuredTextPart(it, depth + 1).takeIf { s -> s.isNotBlank() } }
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
                    } else {
                        direct
                    }
                } else {
                    el.values.mapNotNull { extractStructuredTextPart(it, depth + 1).takeIf { s -> s.isNotBlank() } }
                        .joinToString("\n")
                }
            }
            else -> ""
        }
    }

    private fun extractThoughtText(cand: JsonArray?): String {
        if (cand == null) return ""
        val slot37 = cand.getOrNull(37) ?: return ""
        val direct = (((slot37 as? JsonArray)?.getOrNull(0) as? JsonArray)?.getOrNull(0) as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
        if (!direct.isNullOrBlank()) return direct
        val alt = ((slot37 as? JsonArray)?.getOrNull(0) as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (!alt.isNullOrBlank()) return alt
        val parts = mutableListOf<String>()
        collectThoughtStrings(slot37, parts, depth = 0)
        return parts.joinToString("\n\n").trim()
    }

    private fun collectThoughtStrings(el: JsonElement, out: MutableList<String>, depth: Int) {
        if (depth > 5) return
        when (el) {
            is JsonPrimitive -> {
                if (el.isString && el.content.isNotBlank()) {
                    out += el.content
                }
            }
            is JsonArray -> el.forEach { collectThoughtStrings(it, out, depth + 1) }
            else -> Unit
        }
    }

    private fun extractMediaFromText(
        rawText: String,
        defaultMimeHint: String = ""
    ): List<GeminiMediaItem> {
        val out = mutableListOf<GeminiMediaItem>()
        val urlsSeen = LinkedHashSet<String>()
        val parts = if (rawText.contains("```")) rawText.split("```") else listOf(rawText)
        parts.forEachIndexed { idx, segment ->
            if (idx % 2 == 1) return@forEachIndexed
            MD_LINK_MEDIA_REGEX.findAll(segment).forEach { m ->
                val isImageBang = m.groupValues[1] == "!"
                val label = m.groupValues[2].trim()
                val url = m.groupValues[3].trim()
                val hint = if (isImageBang) "image/*" else defaultMimeHint
                tryBuildMediaItem(url, out, urlsSeen, siblingTitleHint = label, mimeHint = hint)
            }
            BARE_URL_MEDIA_REGEX.findAll(segment).forEach { m ->
                val url = m.value.trimEnd('.', ',', ';', ':')
                val normalized = GeminiTextSanitizer.normalizeCandidateMediaUrl(url)
                val lower = normalized.lowercase()
                val looksLikeGeneratedGoogleMedia = lower.contains("googleusercontent.com/gg") ||
                    lower.contains("googleusercontent.com/rd-gg") ||
                    lower.contains("googleusercontent.com/aida") ||
                    lower.contains("contrib.googleusercontent.com/") ||
                    lower.contains("contribution.usercontent.google.com/") ||
                    lower.contains("storage.googleapis.com/")
                val looksLikeDirectMediaExt = lower.substringBefore('?').substringBefore('#').let { p ->
                    p.endsWith(".png") || p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".webp") ||
                        p.endsWith(".mp3") || p.endsWith(".m4a") || p.endsWith(".wav") || p.endsWith(".ogg") ||
                        p.endsWith(".aac") || p.endsWith(".opus") || p.endsWith(".flac") ||
                        p.endsWith(".mp4") || p.endsWith(".webm")
                }
                if (looksLikeGeneratedGoogleMedia || looksLikeDirectMediaExt) {
                    tryBuildMediaItem(normalized, out, urlsSeen, mimeHint = defaultMimeHint)
                }
            }
        }
        return out
    }

    private fun extractMediaItems(
        cand: JsonArray?,
        innerRoot: JsonArray?,
        defaultMimeHint: String = ""
    ): List<GeminiMediaItem> {
        val found = mutableListOf<GeminiMediaItem>()
        val urlsSeen = LinkedHashSet<String>()

        if (cand != null) {
            // Structured attachment/part entries inside cand[1] beyond plain index 0 string
            val slot1 = cand.getOrNull(1) as? JsonArray
            if (slot1 != null) {
                slot1.forEachIndexed { idx, el ->
                    if (idx > 0 || el !is JsonPrimitive) {
                        scanJsonForMedia(el, found, urlsSeen, siblingMimeHint = defaultMimeHint)
                    }
                }
            }
            // Generated images array (cand[12][7][0] in HanaokaYuzu/Gemini-API) and web images (cand[12][1])
            val slot12 = cand.getOrNull(12)
            if (slot12 != null) {
                scanJsonForMedia(slot12, found, urlsSeen, siblingMimeHint = defaultMimeHint)
            }
            // Scan remaining higher-index extension slots (e.g., music, voiceover, podcast, video gate)
            for (idx in 13 until cand.size) {
                val el = cand.getOrNull(idx) ?: continue
                if (idx == 37) continue // thinking slot already extracted
                scanJsonForMedia(el, found, urlsSeen, siblingMimeHint = defaultMimeHint)
            }
        }
        if (innerRoot != null) {
            for (idx in 5 until innerRoot.size) {
                val el = innerRoot.getOrNull(idx) ?: continue
                scanJsonForMedia(el, found, urlsSeen, siblingMimeHint = defaultMimeHint)
            }
        }
        return found
    }

    private fun isExplicitImageUrl(url: String): Boolean {
        val low = url.lowercase()
        if (low.startsWith("data:image/")) return true
        val path = low.substringBefore('?').substringBefore('#')
        return path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg") ||
            path.endsWith(".webp") || path.endsWith(".gif")
    }

    private fun isExplicitAudioOrVideoUrl(url: String): Boolean {
        val low = url.lowercase()
        if (low.startsWith("data:audio/") || low.startsWith("data:video/")) return true
        val path = low.substringBefore('?').substringBefore('#')
        return path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".wav") ||
            path.endsWith(".ogg") || path.endsWith(".aac") || path.endsWith(".opus") ||
            path.endsWith(".flac") || path.endsWith(".mp4") || path.endsWith(".webm")
    }

    private fun scanJsonForMedia(
        element: JsonElement,
        out: MutableList<GeminiMediaItem>,
        urlsSeen: MutableSet<String>,
        siblingTitleHint: String = "",
        siblingCoverHint: String = "",
        siblingMimeHint: String = ""
    ) {
        when (element) {
            is JsonArray -> {
                val stringPrimitives = element.mapNotNull {
                    (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()
                }
                val rawDetectedMime = stringPrimitives.firstOrNull { str ->
                    val low = str.lowercase()
                    low.startsWith("image/") || low.startsWith("audio/") || low.startsWith("video/")
                }.orEmpty()
                val detectedMime = if (siblingMimeHint.equals("audio/x-music", ignoreCase = true) &&
                    rawDetectedMime.startsWith("audio/", ignoreCase = true)
                ) siblingMimeHint else rawDetectedMime.ifBlank { siblingMimeHint }
                val isAudioOrVideo = detectedMime.startsWith("audio/", ignoreCase = true) ||
                    detectedMime.startsWith("video/", ignoreCase = true)
                val primaryAudioUrl = if (isAudioOrVideo) {
                    stringPrimitives.firstOrNull { str ->
                        val low = str.lowercase()
                        (low.startsWith("http://") || low.startsWith("https://")) &&
                            !isExplicitImageUrl(low) &&
                            (isExplicitAudioOrVideoUrl(low) ||
                                low.contains("googleusercontent.com/gg") ||
                                low.contains("googleusercontent.com/rd-gg") ||
                                low.contains("contribution.usercontent.google.com/"))
                    }
                } else null
                // Only pick an explicit image URL (never the audio URL itself!) as cover art.
                val detectedCover = stringPrimitives.firstOrNull { str ->
                    val low = str.lowercase()
                    (low.startsWith("http://") || low.startsWith("https://")) &&
                        str != primaryAudioUrl &&
                        !isExplicitAudioOrVideoUrl(low) &&
                        !GeminiTextSanitizer.isIgnoredMediaUrl(low) &&
                        (isExplicitImageUrl(low) ||
                            (primaryAudioUrl != null &&
                                (low.contains("googleusercontent.com/gg") || low.contains("googleusercontent.com/rd-gg"))))
                }.orEmpty().ifBlank { siblingCoverHint }
                val detectedTitle = stringPrimitives.firstOrNull { str ->
                    str.length in 3..80 &&
                        !str.startsWith("http://") &&
                        !str.startsWith("https://") &&
                        !str.startsWith("data:") &&
                        !str.startsWith("c_") &&
                        !str.startsWith("r_") &&
                        !str.startsWith("rc_") &&
                        !str.startsWith("image/") &&
                        !str.startsWith("audio/") &&
                        !str.startsWith("video/") &&
                        str.any { ch -> ch.isLetter() } &&
                        !str.contains("/")
                }.orEmpty().ifBlank { siblingTitleHint }
                element.forEach { child ->
                    val childStr = (child as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
                    // Do not emit an audio/video item's cover image URL as a duplicate audio/video card!
                    if (isAudioOrVideo && childStr.isNotEmpty() && detectedCover.isNotEmpty() && childStr == detectedCover) {
                        return@forEach
                    }
                    if (isAudioOrVideo && childStr.isNotEmpty() && isExplicitImageUrl(childStr) && !isExplicitAudioOrVideoUrl(childStr)) {
                        return@forEach
                    }
                    scanJsonForMedia(child, out, urlsSeen, detectedTitle, detectedCover, detectedMime)
                }
            }
            is JsonObject -> {
                val objTitle = listOf("title", "name", "alt", "altText", "label", "caption").firstNotNullOfOrNull { k ->
                    (element[k] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content?.trim()?.take(80)
                }.orEmpty().ifBlank { siblingTitleHint }
                val objCover = listOf("coverArtUrl", "coverUrl", "cover", "thumbnail", "thumbnailUrl", "poster").firstNotNullOfOrNull { k ->
                    (element[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let {
                        val norm = GeminiTextSanitizer.normalizeCandidateMediaUrl(it)
                        if ((norm.startsWith("http://") || norm.startsWith("https://")) && !isExplicitAudioOrVideoUrl(norm)) norm else null
                    }
                }.orEmpty().ifBlank { siblingCoverHint }
                val rawObjMime = listOf("mimeType", "mime_type", "contentType", "type").firstNotNullOfOrNull { k ->
                    (element[k] as? JsonPrimitive)?.takeIf { it.isString && it.content.contains('/') }?.content?.trim()
                }.orEmpty()
                val objMime = if (siblingMimeHint.equals("audio/x-music", ignoreCase = true) &&
                    rawObjMime.startsWith("audio/", ignoreCase = true)
                ) siblingMimeHint else rawObjMime.ifBlank { siblingMimeHint }
                val isAudioOrVideo = objMime.startsWith("audio/", ignoreCase = true) ||
                    objMime.startsWith("video/", ignoreCase = true)
                val coverKeys = setOf("coverarturl", "coverurl", "cover", "thumbnail", "thumbnailurl", "poster")
                element.entries.forEach { (k, child) ->
                    if (isAudioOrVideo && k.lowercase() in coverKeys) return@forEach
                    scanJsonForMedia(child, out, urlsSeen, objTitle, objCover, objMime)
                }
            }
            is JsonPrimitive -> {
                if (!element.isString) return
                tryBuildMediaItem(
                    rawInput = element.content.trim(),
                    out = out,
                    urlsSeen = urlsSeen,
                    siblingTitleHint = siblingTitleHint,
                    siblingCoverHint = siblingCoverHint,
                    mimeHint = siblingMimeHint
                )
            }
            else -> Unit
        }
    }

    private fun tryBuildMediaItem(
        rawInput: String,
        out: MutableList<GeminiMediaItem>,
        urlsSeen: MutableSet<String>,
        siblingTitleHint: String = "",
        siblingCoverHint: String = "",
        mimeHint: String = ""
    ) {
        val raw = GeminiTextSanitizer.normalizeCandidateMediaUrl(rawInput)
        val isHttp = raw.startsWith("https://") || raw.startsWith("http://")
        val isData = raw.startsWith("data:image/", ignoreCase = true) ||
            raw.startsWith("data:audio/", ignoreCase = true) ||
            raw.startsWith("data:video/", ignoreCase = true)
        if (!isHttp && !isData) return
        val lower = raw.lowercase()
        // Ignore internal Google placeholders, branding, search, redirect, favicon, and avatar URLs
        if (GeminiTextSanitizer.isIgnoredMediaUrl(lower)) {
            return
        }
        val pathWithoutQuery = lower.substringBefore('?').substringBefore('#')
        val mimeLower = mimeHint.lowercase()
        val titleLower = siblingTitleHint.lowercase()
        val isExplicitImgExt = pathWithoutQuery.endsWith(".png") || pathWithoutQuery.endsWith(".jpg") ||
            pathWithoutQuery.endsWith(".jpeg") || pathWithoutQuery.endsWith(".webp") ||
            pathWithoutQuery.endsWith(".gif")
        val isGoogleMediaHost = lower.contains("googleusercontent.com/gg") ||
            lower.contains("googleusercontent.com/rd-gg") ||
            lower.contains("googleusercontent.com/aida") ||
            lower.contains("contrib.googleusercontent.com/") ||
            lower.contains("contribution.usercontent.google.com/") ||
            lower.contains("storage.googleapis.com/")
        val kind = when {
            // Explicit image data URIs or extensions always win over inherited audio/video hints
            lower.startsWith("data:image/") || isExplicitImgExt -> GeminiMediaKind.IMAGE
            // Respect explicit audio/video MIME types so gg/rd-gg audio streams aren't misclassified as images
            lower.startsWith("data:audio/") || mimeLower.startsWith("audio/") -> when {
                lower.contains("podcast") || titleLower.contains("podcast") -> GeminiMediaKind.PODCAST
                lower.contains("voiceover") || titleLower.contains("voiceover") -> GeminiMediaKind.VOICEOVER
                mimeLower == "audio/x-music" || lower.contains("lyria") || lower.contains("music") ||
                    titleLower.contains("track") || titleLower.contains("song") ||
                    titleLower.contains("music") || titleLower.contains("beat") -> GeminiMediaKind.MUSIC
                else -> GeminiMediaKind.AUDIO
            }
            mimeLower.startsWith("video/") -> GeminiMediaKind.VIDEO
            lower.contains("podcast") && (pathWithoutQuery.endsWith(".mp3") || pathWithoutQuery.endsWith(".m4a") ||
                pathWithoutQuery.endsWith(".wav") || pathWithoutQuery.endsWith(".ogg") || lower.contains("googleusercontent.com") || lower.contains("usercontent.google.com")) -> GeminiMediaKind.PODCAST
            lower.contains("lyria") || ((lower.contains("music") || titleLower.startsWith("music:")) && (pathWithoutQuery.endsWith(".mp3") || pathWithoutQuery.endsWith(".m4a") ||
                pathWithoutQuery.endsWith(".wav") || pathWithoutQuery.endsWith(".ogg") || lower.contains("googleusercontent.com") || lower.contains("usercontent.google.com"))) -> GeminiMediaKind.MUSIC
            lower.contains("voiceover") && (pathWithoutQuery.endsWith(".mp3") || pathWithoutQuery.endsWith(".wav") || pathWithoutQuery.endsWith(".m4a")) -> GeminiMediaKind.VOICEOVER
            pathWithoutQuery.endsWith(".mp3") || pathWithoutQuery.endsWith(".m4a") ||
                pathWithoutQuery.endsWith(".wav") || pathWithoutQuery.endsWith(".ogg") ||
                pathWithoutQuery.endsWith(".aac") || pathWithoutQuery.endsWith(".opus") ||
                pathWithoutQuery.endsWith(".flac") -> GeminiMediaKind.AUDIO
            pathWithoutQuery.endsWith(".mp4") || pathWithoutQuery.endsWith(".webm") ||
                (lower.contains("veo") && (lower.contains("googleusercontent.com") || lower.contains("usercontent.google.com"))) -> GeminiMediaKind.VIDEO
            isGoogleMediaHost ||
                lower.contains("generated_image") ||
                mimeLower.startsWith("image/") -> GeminiMediaKind.IMAGE
            else -> null
        } ?: return

        val canonicalKey = canonicalMediaKey(raw)
        if (!urlsSeen.add(canonicalKey)) return
        val mime = when {
            kind == GeminiMediaKind.IMAGE -> when {
                lower.startsWith("data:image/jpeg") || pathWithoutQuery.endsWith(".jpg") || pathWithoutQuery.endsWith(".jpeg") -> "image/jpeg"
                pathWithoutQuery.endsWith(".webp") -> "image/webp"
                pathWithoutQuery.endsWith(".gif") -> "image/gif"
                else -> "image/png"
            }
            mimeLower == "audio/x-music" -> "audio/mpeg"
            mimeLower.startsWith("audio/") || mimeLower.startsWith("video/") -> mimeLower
            kind == GeminiMediaKind.VIDEO -> "video/mp4"
            else -> when {
                pathWithoutQuery.endsWith(".wav") -> "audio/wav"
                pathWithoutQuery.endsWith(".m4a") -> "audio/mp4"
                pathWithoutQuery.endsWith(".ogg") -> "audio/ogg"
                pathWithoutQuery.endsWith(".flac") -> "audio/flac"
                pathWithoutQuery.endsWith(".aac") -> "audio/aac"
                else -> "audio/mpeg"
            }
        }
        val cleanCover = if (kind != GeminiMediaKind.IMAGE && siblingCoverHint.isNotBlank()) {
            val normCover = GeminiTextSanitizer.normalizeCandidateMediaUrl(siblingCoverHint)
            if (normCover != raw &&
                canonicalMediaKey(normCover) != canonicalKey &&
                !isExplicitAudioOrVideoUrl(normCover) &&
                !GeminiTextSanitizer.isIgnoredMediaUrl(normCover)
            ) normCover else ""
        } else ""
        val defaultTitle = kind.name.lowercase().replaceFirstChar { it.uppercase() }
        out += GeminiMediaItem(
            id = shortHash(canonicalKey),
            kind = kind,
            url = raw,
            mimeType = mime,
            title = siblingTitleHint.ifBlank { defaultTitle },
            coverArtUrl = cleanCover
        )
    }

    private fun classifyWrbErrorBlock(errBlock: JsonElement, rawFrame: String): ParsedStreamItem.ProtocolError {
        val text = errBlock.toString()
        val lower = text.lowercase()
        val code = when {
            "1052" in text || "unauthenticated" in lower || "login" in lower -> GeminiErrorCode.AUTH_EXPIRED
            "1050" in text || "token" in lower || "xsrf" in lower -> GeminiErrorCode.TOKEN_STALE
            "1037" in text || "1060" in text || "429" in text ||
                "rate limit" in lower || "usage limit" in lower || "reached your limit" in lower -> GeminiErrorCode.RATE_LIMITED
            "plan" in lower || "upgrade" in lower || "google ai ultra" in lower || "google ai pro" in lower ->
                GeminiErrorCode.CAPABILITY_UNAVAILABLE
            "overload" in lower || "high demand" in lower || "unavailable" in lower || "1013" in text ->
                GeminiErrorCode.BUSY
            else -> GeminiErrorCode.PROTOCOL_CHANGED
        }
        val friendly = when (code) {
            GeminiErrorCode.AUTH_EXPIRED -> "Your Gemini session expired. Reconnect to continue."
            GeminiErrorCode.TOKEN_STALE -> "Session token refreshed; retrying turn."
            GeminiErrorCode.RATE_LIMITED -> "This Gemini account or tier reached its usage limit."
            GeminiErrorCode.CAPABILITY_UNAVAILABLE -> "This feature requires an eligible Google AI plan on your account."
            GeminiErrorCode.BUSY -> "Gemini is busy right now."
            else -> "Gemini client needs an update to read this response."
        }
        return ParsedStreamItem.ProtocolError(
            code = code,
            message = friendly,
            redactedSample = ProtocolRedactor.redactFrameSample(rawFrame)
        )
    }

    private fun classifyNumericError(errCode: Int, rawFrame: String): ParsedStreamItem.ProtocolError {
        val code = when (errCode) {
            16 -> GeminiErrorCode.AUTH_EXPIRED
            8 -> GeminiErrorCode.RATE_LIMITED
            14 -> GeminiErrorCode.BUSY
            else -> GeminiErrorCode.PROTOCOL_CHANGED
        }
        val msg = when (code) {
            GeminiErrorCode.AUTH_EXPIRED -> "Session expired (error $errCode)."
            GeminiErrorCode.RATE_LIMITED -> "Usage limit reached (error $errCode)."
            GeminiErrorCode.BUSY -> "Gemini is busy (error $errCode)."
            else -> "Gemini client needs an update (error $errCode)."
        }
        return ParsedStreamItem.ProtocolError(
            code = code,
            message = msg,
            redactedSample = ProtocolRedactor.redactFrameSample(rawFrame)
        )
    }

    private fun classifyRawHtmlOrTextFailure(raw: String): ParsedStreamItem.ProtocolError? {
        val lower = raw.lowercase()
        val code = when {
            "servicelogin" in lower || "accounts.google.com" in lower -> GeminiErrorCode.AUTH_EXPIRED
            "before you continue" in lower || "consent.google" in lower -> GeminiErrorCode.CONSENT_OR_REGION
            "429" in lower || "too many requests" in lower -> GeminiErrorCode.RATE_LIMITED
            else -> GeminiErrorCode.PROTOCOL_CHANGED
        }
        val msg = when (code) {
            GeminiErrorCode.AUTH_EXPIRED -> "Your Gemini session signed out."
            GeminiErrorCode.CONSENT_OR_REGION -> "Google consent or region verification interrupted the stream."
            GeminiErrorCode.RATE_LIMITED -> "Gemini rate limit reached."
            else -> "Gemini client needs an update: non-framed response received."
        }
        return ParsedStreamItem.ProtocolError(
            code = code,
            message = msg,
            redactedSample = ProtocolRedactor.redactFrameSample(raw, 1200)
        )
    }

    private fun shortHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val MD_LINK_MEDIA_REGEX = Regex(
            """(!?)\[([^\]]*)]\(\s*((?:https?:|//|/(?:gg|gg-dl|rd-gg|rd-gg-dl|aida)/)[^\s)]+|data:(?:image|audio|video)/[^\s)]+)\s*\)""",
            RegexOption.IGNORE_CASE
        )
        private val BARE_URL_MEDIA_REGEX = Regex(
            """(?:https?://|//(?:lh\d*|contrib|contribution)\.(?:googleusercontent|google|ggpht|storage\.googleapis)\.com/|/(?:gg-dl|gg|rd-gg-dl|rd-gg|aida)/)[^\s\)\]>,"'`]+""",
            RegexOption.IGNORE_CASE
        )
        private val THINKING_HEADLINE_REGEX = Regex("""\*\*([^*\n]{3,64})\*\*""")

        fun classifyHttpFailure(statusCode: Int, body: String, retryAfterHeader: String? = null): ParsedStreamItem.ProtocolError {
            val retrySec = retryAfterHeader?.trim()?.toIntOrNull()
            val lower = body.lowercase()
            val code = when {
                statusCode == 401 -> GeminiErrorCode.AUTH_EXPIRED
                statusCode == 403 && ("xsrf" in lower || "token" in lower) -> GeminiErrorCode.TOKEN_STALE
                statusCode == 403 && ("consent" in lower || "region" in lower) -> GeminiErrorCode.CONSENT_OR_REGION
                statusCode == 403 -> GeminiErrorCode.AUTH_EXPIRED
                statusCode == 429 -> GeminiErrorCode.RATE_LIMITED
                statusCode in 500..599 -> GeminiErrorCode.BUSY
                else -> GeminiErrorCode.NETWORK
            }
            val msg = when (code) {
                GeminiErrorCode.AUTH_EXPIRED -> "Session expired (HTTP $statusCode). Please reconnect."
                GeminiErrorCode.TOKEN_STALE -> "Session request token expired (HTTP $statusCode)."
                GeminiErrorCode.RATE_LIMITED -> "Gemini usage limit reached (HTTP 429)."
                GeminiErrorCode.BUSY -> "Gemini is busy (HTTP $statusCode)."
                GeminiErrorCode.CONSENT_OR_REGION -> "Google consent or region check required (HTTP $statusCode)."
                else -> "Network error (HTTP $statusCode)."
            }
            return ParsedStreamItem.ProtocolError(
                code = code,
                message = msg,
                retryAfterSeconds = retrySec,
                redactedSample = ProtocolRedactor.redactFrameSample(body, 800)
            )
        }
    }
}
