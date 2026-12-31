package com.example.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Expressive, genuine activity verbs symbolizing what AIO is actually doing at each step.
 */
enum class TurnActivityVerb(val active: String, val past: String) {
    THINKING("Thinking", "Thought"),
    IMAGINING("Imagining", "Imagined"),
    COMPUTING("Computing", "Computed"),
    SEARCHING("Searching", "Searched"),
    READING("Reading", "Read"),
    PIVOTING("Pivoting", "Pivoted"),
    CRAFTING("Crafting", "Crafted"),
    CHECKING("Checking", "Checked"),
    REFINING("Refining", "Refined"),
    COMPOSING("Composing", "Composed"),
    BUILDING("Building", "Built"),
    SYNCING("Syncing", "Synced"),
    ORGANIZING("Organizing", "Organized");

    companion object {
        fun fromName(raw: String): TurnActivityVerb =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: THINKING
    }
}

data class TurnActivityStep(
    val label: String,
    val detail: String = "",
    val status: String = "active" // "active" | "done" | "failed"
)

sealed class TurnSegment {
    abstract val id: String

    data class Prose(
        override val id: String,
        val text: String
    ) : TurnSegment()

    data class Activity(
        override val id: String,
        val verb: TurnActivityVerb,
        val label: String,
        val summary: String = "",
        val isActive: Boolean = false,
        val isFailed: Boolean = false,
        val steps: List<TurnActivityStep> = emptyList(),
        val elapsedSec: Int? = null
    ) : TurnSegment()
}

object TurnActivityVerbResolver {
    fun verbForTool(toolName: String, detail: String = ""): TurnActivityVerb {
        val name = toolName.trim().lowercase()
        val det = detail.trim().lowercase()
        return when {
            name.contains("web_search") || name.contains("grep") || name.contains("search_") -> TurnActivityVerb.SEARCHING
            name.contains("read_url") || name.contains("read_file") || name.contains("read_symbol") ||
                name.contains("read_region") || name.contains("read_local") || name.contains("list_files") ||
                name.contains("repo_map") || name.contains("repo_tree") || name.contains("overview") -> TurnActivityVerb.READING
            name.contains("generate_image") || name.contains("create_image") || name.contains("image_generation") ||
                name.contains("vector_icon") || name.contains("css_icon") -> TurnActivityVerb.IMAGINING
            name.contains("music") || name.contains("song") || name.contains("voice") || name.contains("speech") -> TurnActivityVerb.COMPOSING
            name.contains("todo_write") || name.contains("plan_") || name.contains("plan.") -> TurnActivityVerb.ORGANIZING
            name.contains("apply_patch") || name.contains("patch_") || name.contains("edit") -> TurnActivityVerb.REFINING
            name.contains("preview_verify") || name.contains("check") || name.contains("validate") ||
                name.contains("shell") -> TurnActivityVerb.CHECKING
            name.contains("build_apk") || name.contains("codespace") -> TurnActivityVerb.BUILDING
            name.contains("sync") || name.contains("save_memory") -> TurnActivityVerb.SYNCING
            name.contains("write_file") || name.contains("scaffold") || name.contains("aio_attach") -> {
                if (det.contains("math") || det.contains("physics") || det.contains("shader")) TurnActivityVerb.COMPUTING
                else TurnActivityVerb.CRAFTING
            }
            det.contains("retry") || det.contains("pivot") || det.contains("fallback") || det.contains("recover") -> TurnActivityVerb.PIVOTING
            else -> TurnActivityVerb.CRAFTING
        }
    }

    fun verbForThinkingText(text: String): TurnActivityVerb {
        val lower = text.lowercase()
        return when {
            lower.contains("wait") || lower.contains("actually") || lower.contains("instead") ||
                lower.contains("fallback") || lower.contains("pivot") || lower.contains("retry") -> TurnActivityVerb.PIVOTING
            lower.contains("visual") || lower.contains("palette") || lower.contains("animation") ||
                lower.contains("motion") || lower.contains("scene") || lower.contains("aesthetic") ||
                lower.contains("design") -> TurnActivityVerb.IMAGINING
            lower.contains("math") || lower.contains("bezier") || lower.contains("formula") ||
                lower.contains("matrix") || lower.contains("shader") || lower.contains("physics") ||
                lower.contains("coord") -> TurnActivityVerb.COMPUTING
            lower.contains("search") || lower.contains("look up") -> TurnActivityVerb.SEARCHING
            lower.contains("error") || lower.contains("bug") || lower.contains("verify") ||
                lower.contains("check") -> TurnActivityVerb.CHECKING
            else -> TurnActivityVerb.THINKING
        }
    }
}

/**
 * Encodes/decodes interleaved [TurnSegment] timelines inside message `reasoningTrace`
 * with zero Room database migration required, matching `AutoTodoParser`'s marker convention.
 */
object TurnTimelineCodec {
    private val MARKER_REGEX = Regex("""\[\[TURN_SEGMENTS_JSON:(\[[\s\S]*?\])\]\]""")
    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    fun encodeTraceMarker(
        segments: List<TurnSegment>,
        omitTrailingProse: Boolean = false
    ): String {
        val nonEmpty = segments.filter { seg ->
            when (seg) {
                is TurnSegment.Prose -> seg.text.isNotBlank()
                is TurnSegment.Activity -> seg.label.isNotBlank() || seg.summary.isNotBlank() || seg.steps.isNotEmpty()
            }
        }
        if (nonEmpty.isEmpty()) return ""
        val trimmedList = if (omitTrailingProse && nonEmpty.lastOrNull() is TurnSegment.Prose) {
            nonEmpty.dropLast(1)
        } else {
            nonEmpty
        }
        if (trimmedList.isEmpty()) return ""
        val elements = buildList {
            for (seg in trimmedList.takeLast(24)) {
                when (seg) {
                    is TurnSegment.Prose -> {
                        val trimmed = seg.text.trim()
                        if (trimmed.isNotEmpty()) {
                            add(
                                JsonObject(
                                    mapOf(
                                        "t" to JsonPrimitive("p"),
                                        "id" to JsonPrimitive(seg.id),
                                        "x" to JsonPrimitive(trimmed.take(120_000))
                                    )
                                )
                            )
                        }
                    }
                    is TurnSegment.Activity -> {
                        val stepsArr = JsonArray(
                            seg.steps.takeLast(12).map { st ->
                                JsonObject(
                                    mapOf(
                                        "l" to JsonPrimitive(st.label.take(120)),
                                        "d" to JsonPrimitive(st.detail.take(260)),
                                        "s" to JsonPrimitive(st.status)
                                    )
                                )
                            }
                        )
                        add(
                            JsonObject(
                                mapOf(
                                    "t" to JsonPrimitive("a"),
                                    "id" to JsonPrimitive(seg.id),
                                    "v" to JsonPrimitive(seg.verb.name),
                                    "l" to JsonPrimitive(seg.label.take(96)),
                                    "m" to JsonPrimitive(seg.summary.take(360)),
                                    "f" to JsonPrimitive(seg.isFailed),
                                    "e" to JsonPrimitive(seg.elapsedSec ?: -1),
                                    "steps" to stepsArr
                                )
                            )
                        )
                    }
                }
            }
        }
        return if (elements.isEmpty()) "" else "[[TURN_SEGMENTS_JSON:${JsonArray(elements)}]]"
    }

    fun extractFromTrace(trace: String): List<TurnSegment> {
        if (!trace.contains("[[TURN_SEGMENTS_JSON:")) return emptyList()
        val match = MARKER_REGEX.findAll(trace).lastOrNull() ?: return emptyList()
        return runCatching {
            val arr = jsonParser.parseToJsonElement(match.groupValues[1]) as? JsonArray ?: return emptyList()
            buildList {
                for (i in arr.indices) {
                    val obj = arr[i] as? JsonObject ?: continue
                    val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: "seg_$i"
                    when ((obj["t"] as? JsonPrimitive)?.contentOrNull) {
                        "p" -> {
                            val txt = (obj["x"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                            if (txt.isNotEmpty()) add(TurnSegment.Prose(id = id, text = txt))
                        }
                        "a" -> {
                            val verb = TurnActivityVerb.fromName((obj["v"] as? JsonPrimitive)?.contentOrNull ?: "THINKING")
                            val label = (obj["l"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { verb.past }
                            val summary = (obj["m"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                            val failed = (obj["f"] as? JsonPrimitive)?.booleanOrNull ?: false
                            val elapsedRaw = (obj["e"] as? JsonPrimitive)?.intOrNull ?: -1
                            val stepsArr = obj["steps"] as? JsonArray
                            val steps = buildList {
                                if (stepsArr != null) {
                                    for (j in stepsArr.indices) {
                                        val so = stepsArr[j] as? JsonObject ?: continue
                                        val sl = (so["l"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                                        if (sl.isNotEmpty()) {
                                            add(
                                                TurnActivityStep(
                                                    label = sl,
                                                    detail = (so["d"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty(),
                                                    status = (so["s"] as? JsonPrimitive)?.contentOrNull ?: "done"
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            add(
                                TurnSegment.Activity(
                                    id = id,
                                    verb = verb,
                                    label = label,
                                    summary = summary,
                                    isActive = false,
                                    isFailed = failed,
                                    steps = steps,
                                    elapsedSec = elapsedRaw.takeIf { it > 0 }
                                )
                            )
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun stripTraceMarker(trace: String): String {
        if (!trace.contains("[[TURN_SEGMENTS_JSON:")) return trace
        return MARKER_REGEX.replace(trace, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }
}

/**
 * Thread-safe accumulator producing Claude-style interleaved segments live during an agentic turn:
 * Activity (thinking) -> Prose ("I'll search...") -> Activity (Searching) -> Prose ("Found it, crafting...") -> Activity (Crafting) -> Prose + Artifact.
 */
class TurnTimelineBuilder {
    private val lock = Any()
    private val segments = mutableListOf<TurnSegment>()
    private var seq = 0
    private var currentProseId: String? = null
    private var currentThinkingId: String? = null
    private var thinkingStartMs: Long = 0L

    fun reset() = synchronized(lock) {
        segments.clear()
        seq = 0
        currentProseId = null
        currentThinkingId = null
        thinkingStartMs = 0L
    }

    fun snapshot(): List<TurnSegment> = synchronized(lock) {
        segments.toList()
    }

    fun recordThinking(text: String): List<TurnSegment> = synchronized(lock) {
        val clean = text.trim()
        if (clean.isEmpty()) return@synchronized segments.toList()
        val verb = TurnActivityVerbResolver.verbForThinkingText(clean)
        val parsedSteps = parseThinkingSteps(clean, verb)
        val activeLabel = parsedSteps.lastOrNull()?.label?.takeIf { it.isNotBlank() } ?: verb.active
        val existingIdx = currentThinkingId?.let { tid -> segments.indexOfFirst { it.id == tid } } ?: -1
        if (existingIdx >= 0) {
            val prev = segments[existingIdx] as? TurnSegment.Activity
            if (prev != null && prev.isActive) {
                segments[existingIdx] = prev.copy(
                    verb = verb,
                    label = activeLabel,
                    summary = clean.take(340),
                    steps = parsedSteps
                )
                return@synchronized segments.toList()
            }
        }
        val id = "seg_${++seq}"
        currentThinkingId = id
        currentProseId = null
        thinkingStartMs = System.currentTimeMillis()
        segments += TurnSegment.Activity(
            id = id,
            verb = verb,
            label = activeLabel,
            summary = clean.take(340),
            isActive = true,
            steps = parsedSteps
        )
        segments.toList()
    }

    private fun parseThinkingSteps(clean: String, verb: TurnActivityVerb): List<TurnActivityStep> {
        val matches = mutableListOf<Triple<Int, Int, String>>()
        THINKING_BOLD_HEADING_REGEX.findAll(clean).forEach { m ->
            val h = m.groupValues[1].trim()
            if (h.length >= 3) matches += Triple(m.range.first, m.range.last + 1, h.take(72))
        }
        THINKING_MD_HEADING_REGEX.findAll(clean).forEach { m ->
            val h = m.groupValues[1].trim()
            if (h.length >= 3 && matches.none { kotlin.math.abs(it.first - m.range.first) < 4 }) {
                matches += Triple(m.range.first, m.range.last + 1, h.take(72))
            }
        }
        matches.sortBy { it.first }
        if (matches.isEmpty()) {
            val preview = clean.lineSequence()
                .map { it.trim().removePrefix("**").removeSuffix("**").trim() }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
                .take(64)
            return listOf(
                TurnActivityStep(
                    label = preview.ifBlank { verb.active },
                    detail = clean.take(260),
                    status = "active"
                )
            )
        }
        val steps = ArrayList<TurnActivityStep>(matches.size)
        val seenLabels = HashSet<String>()
        for (i in matches.indices) {
            val (_, bodyStart, label) = matches[i]
            val bodyEnd = if (i + 1 < matches.size) matches[i + 1].first else clean.length
            val detail = if (bodyEnd > bodyStart) {
                clean.substring(bodyStart, bodyEnd).trim().take(220)
            } else ""
            val key = label.lowercase()
            if (!seenLabels.add(key)) {
                val existingIdx = steps.indexOfFirst { it.label.equals(label, ignoreCase = true) }
                if (existingIdx >= 0 && detail.isNotBlank()) {
                    steps[existingIdx] = steps[existingIdx].copy(detail = detail)
                }
                continue
            }
            steps += TurnActivityStep(
                label = label,
                detail = detail,
                status = "done"
            )
        }
        if (steps.isNotEmpty()) {
            val lastIdx = steps.lastIndex
            steps[lastIdx] = steps[lastIdx].copy(status = "active")
        }
        return steps.takeLast(12)
    }

    companion object {
        private val THINKING_BOLD_HEADING_REGEX = Regex("""\*\*([^*\n]{3,72})\*\*""")
        private val THINKING_MD_HEADING_REGEX = Regex("""(?m)^\s{0,3}#{1,4}\s+([^\n]{3,72})$""")
    }

    fun updateStreamingProse(sanitizedText: String): List<TurnSegment> = synchronized(lock) {
        val clean = sanitizedText.trim()
        if (clean.isEmpty()) return@synchronized segments.toList()
        // Seal an active thinking block when prose begins flowing
        currentThinkingId?.let { tid ->
            val tIdx = segments.indexOfFirst { it.id == tid }
            if (tIdx >= 0) {
                val prev = segments[tIdx] as? TurnSegment.Activity
                if (prev != null && prev.isActive) {
                    val elapsed = ((System.currentTimeMillis() - thinkingStartMs) / 1000L).toInt().takeIf { it > 0 }
                    val pastLabel = if (elapsed != null && elapsed > 0) "Thought for ${elapsed}s" else prev.verb.past
                    segments[tIdx] = prev.copy(
                        label = pastLabel,
                        isActive = false,
                        elapsedSec = elapsed,
                        steps = prev.steps.map { if (it.status == "active") it.copy(status = "done") else it }
                    )
                }
            }
            currentThinkingId = null
        }
        val pid = currentProseId
        val existingIdx = if (pid != null) segments.indexOfFirst { it.id == pid } else -1
        if (pid != null && existingIdx >= 0) {
            segments[existingIdx] = TurnSegment.Prose(id = pid, text = clean)
        } else {
            val id = "seg_${++seq}"
            currentProseId = id
            segments += TurnSegment.Prose(id = id, text = clean)
        }
        segments.toList()
    }

    fun startToolActivity(toolName: String, label: String, detail: String = ""): List<TurnSegment> = synchronized(lock) {
        val verb = TurnActivityVerbResolver.verbForTool(toolName, detail)
        val cleanLabel = label.trim().ifBlank { verb.active }
        // Seal current prose & thinking so this tool activity lands directly AFTER what AIO just said
        currentProseId = null
        currentThinkingId?.let { tid ->
            val tIdx = segments.indexOfFirst { it.id == tid }
            if (tIdx >= 0) {
                val prev = segments[tIdx] as? TurnSegment.Activity
                if (prev != null && prev.isActive) {
                    segments[tIdx] = prev.copy(
                        label = prev.verb.past,
                        isActive = false,
                        steps = prev.steps.map { if (it.status == "active") it.copy(status = "done") else it }
                    )
                }
            }
            currentThinkingId = null
        }
        val newStep = TurnActivityStep(label = cleanLabel, detail = detail.trim().take(240), status = "active")
        // Group consecutive tool calls only when no prose appeared between them
        val last = segments.lastOrNull()
        if (last is TurnSegment.Activity && last.verb == verb && last.steps.size < 6) {
            segments[segments.lastIndex] = last.copy(
                label = cleanLabel,
                isActive = true,
                steps = last.steps + newStep
            )
        } else {
            val id = "seg_${++seq}"
            segments += TurnSegment.Activity(
                id = id,
                verb = verb,
                label = cleanLabel,
                summary = "",
                isActive = true,
                steps = listOf(newStep)
            )
        }
        segments.toList()
    }

    fun finishToolActivity(label: String, summary: String, success: Boolean): List<TurnSegment> = synchronized(lock) {
        val idx = segments.indexOfLast { it is TurnSegment.Activity && it.isActive }
        if (idx >= 0) {
            val act = segments[idx] as TurnSegment.Activity
            val cleanSummary = summary.trim().take(320)
            val updatedSteps = if (act.steps.isNotEmpty()) {
                act.steps.mapIndexed { i, st ->
                    if (i == act.steps.lastIndex) {
                        st.copy(
                            detail = cleanSummary.ifBlank { st.detail },
                            status = if (success) "done" else "failed"
                        )
                    } else st
                }
            } else {
                listOf(TurnActivityStep(label = label.ifBlank { act.verb.past }, detail = cleanSummary, status = if (success) "done" else "failed"))
            }
            segments[idx] = act.copy(
                summary = cleanSummary.ifBlank { act.summary },
                isActive = false,
                isFailed = !success,
                steps = updatedSteps
            )
        }
        segments.toList()
    }

    fun recordPivot(reason: String): List<TurnSegment> = synchronized(lock) {
        currentProseId = null
        currentThinkingId = null
        val clean = reason.trim().ifBlank { "Switching approach" }
        val id = "seg_${++seq}"
        segments += TurnSegment.Activity(
            id = id,
            verb = TurnActivityVerb.PIVOTING,
            label = TurnActivityVerb.PIVOTING.active,
            summary = clean.take(240),
            isActive = true,
            steps = listOf(TurnActivityStep(label = clean.take(96), detail = clean.take(240), status = "active"))
        )
        segments.toList()
    }

    /**
     * Synchronizes the final verified/repaired assistant output into the trailing prose segment
     * so saved `TURN_SEGMENTS_JSON` never lags behind `MessageEntity.content`.
     */
    fun replaceFinalProse(finalText: String): List<TurnSegment> = synchronized(lock) {
        val clean = finalText.trim()
        if (clean.isEmpty()) return@synchronized segments.toList()
        // Seal any active thinking/tool step first
        for (i in segments.indices) {
            val seg = segments[i]
            if (seg is TurnSegment.Activity && (seg.isActive || seg.steps.any { it.status == "active" })) {
                val doneLabel = if (seg.label == seg.verb.active) seg.verb.past else seg.label
                segments[i] = seg.copy(
                    label = doneLabel,
                    isActive = false,
                    steps = seg.steps.map { if (it.status == "active") it.copy(status = "done") else it }
                )
            }
        }
        val lastIdx = segments.lastIndex
        if (lastIdx >= 0 && segments[lastIdx] is TurnSegment.Prose) {
            val prev = segments[lastIdx] as TurnSegment.Prose
            segments[lastIdx] = prev.copy(text = clean)
            currentProseId = prev.id
        } else {
            val id = "seg_${++seq}"
            currentProseId = id
            segments += TurnSegment.Prose(id = id, text = clean)
        }
        currentThinkingId = null
        segments.toList()
    }

    fun markAllDone(): List<TurnSegment> = synchronized(lock) {
        for (i in segments.indices) {
            val seg = segments[i]
            if (seg is TurnSegment.Activity && (seg.isActive || seg.steps.any { it.status == "active" })) {
                val doneLabel = if (seg.label == seg.verb.active) seg.verb.past else seg.label
                segments[i] = seg.copy(
                    label = doneLabel,
                    isActive = false,
                    steps = seg.steps.map { if (it.status == "active") it.copy(status = "done") else it }
                )
            }
        }
        currentProseId = null
        currentThinkingId = null
        segments.toList()
    }
}
