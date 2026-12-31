package com.example.ui.components

import android.animation.ValueAnimator
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Verified
import com.example.ai.MilestoneStatus
import com.example.ai.RoadmapMilestone
import com.example.engine.AutoTodoItem
import com.example.engine.AutoTodoParser
import com.example.engine.AutoTodoStatus
import com.example.engine.PlanActivityEntry
import com.example.engine.PlanPoint
import com.example.engine.PlanPointStatus
import com.example.engine.ToolActivityFormatter
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.delay

enum class ActivityKind {
    THINKING,
    BUILDING,
    VERIFYING,
    RESPONDING,
    DONE
}

data class ReasoningSummary(
    val statusLabel: String,
    val steps: List<String>,
    val kind: ActivityKind,
    val hasExpandableTrace: Boolean
)

enum class TimelineNodeStyle {
    DOT,
    FILE_CREATE,
    TERMINAL,
    SEARCH,
    TOOL
}

data class TimelineStepNode(
    val label: String,
    val style: TimelineNodeStyle = TimelineNodeStyle.DOT,
    val isActive: Boolean = false,
    val detail: String = ""
)

/**
 * Pure parser for extracting concise, model-authored activity headings and chronological timeline
 * steps from live or completed reasoning traces and streaming output.
 *
 * Inline collapsed row:
 *   (icon) "Designing physics loop"  >
 *
 * Tapping opens a crisp Summary modal timeline of steps, file creations, and Codespace actions.
 */
object ReasoningStatusParser {

    private val BOLD_HEADER_REGEX = Regex("""\*\*([^*\n]{3,72})\*\*""")
    private val MD_HEADER_REGEX = Regex("""(?m)^\s{0,3}#{1,4}\s+([^\n]{3,72})$""")
    private val TAG_HEADER_REGEX = Regex("""(?i)\[(?:status|step|activity)\s*:\s*([^\]\n]{3,72})\]""")
    private val NUMBERED_HEADER_REGEX = Regex("""(?m)^\s*\d{1,2}[.)]\s+\*{0,2}([A-Z][^.\n:]{2,56})(?:[:.\n]|\*{2})""")
    private val JSON_TITLE_REGEX = Regex(""""title"\s*:\s*"([^"\n]{1,42})"""")
    private val AIO_TITLE_REGEX = Regex("""(?m)^(?:@title|title:)[ \t]*([^\n]{1,42})$""")
    private val HTML_TITLE_REGEX = Regex("""<title>([^<\n]{1,42})</title>""", RegexOption.IGNORE_CASE)

    /** Returns de-duplicated, ordered step headings extracted from a reasoning trace. */
    fun extractHeadings(trace: String): List<String> {
        val clean = AutoTodoParser.stripTraceMarker(trace)
        if (clean.isBlank()) return emptyList()
        val ordered = mutableListOf<Pair<Int, String>>()

        TAG_HEADER_REGEX.findAll(clean).forEach { m ->
            cleanHeading(m.groupValues[1])?.let { ordered.add(m.range.first to it) }
        }
        MD_HEADER_REGEX.findAll(clean).forEach { m ->
            cleanHeading(m.groupValues[1])?.let { ordered.add(m.range.first to it) }
        }
        BOLD_HEADER_REGEX.findAll(clean).forEach { m ->
            val start = m.range.first
            val atLineStart = start == 0 || clean[start - 1] == '\n' ||
                (start >= 2 && clean.substring((start - 4).coerceAtLeast(0), start).trim().let { it.isEmpty() || it == "-" || it == "*" || it.endsWith(".") })
            val candidate = m.groupValues[1]
            if (atLineStart || candidate.split(' ').size <= 7) {
                cleanHeading(candidate)?.let { ordered.add(start to it) }
            }
        }
        if (ordered.isEmpty()) {
            NUMBERED_HEADER_REGEX.findAll(clean).forEach { m ->
                cleanHeading(m.groupValues[1])?.let { ordered.add(m.range.first to it) }
            }
        }

        ordered.sortBy { it.first }
        val result = ArrayList<String>(ordered.size)
        val seen = HashSet<String>()
        for ((_, label) in ordered) {
            val key = label.lowercase()
            if (seen.add(key)) {
                result.add(label)
            }
        }
        return result
    }

    /** Computes the single-line status label & activity kind for either live streaming or saved messages. */
    fun summarize(
        reasoningTrace: String,
        streamingContent: String = "",
        isStreaming: Boolean = false
    ): ReasoningSummary {
        val cleanTrace = AutoTodoParser.stripTraceMarker(reasoningTrace).trim()
        val headings = extractHeadings(cleanTrace)
        val hasTrace = cleanTrace.isNotBlank()

        if (!isStreaming) {
            val label = when {
                headings.size >= 2 -> "${headings.last()} · ${headings.size} steps"
                headings.size == 1 -> headings.first()
                cleanTrace.startsWith("Reasoning tokens used:", ignoreCase = true) -> cleanTrace
                hasTrace -> firstPhraseFallback(cleanTrace) ?: "Thought process"
                else -> "Thought process"
            }
            return ReasoningSummary(
                statusLabel = label,
                steps = headings,
                kind = ActivityKind.DONE,
                hasExpandableTrace = hasTrace
            )
        }

        val isAutoFixing = headings.lastOrNull()?.let { last ->
            last.contains("auto-fix", ignoreCase = true) ||
                last.contains("repairing", ignoreCase = true) ||
                last.contains("verifying", ignoreCase = true)
        } == true
        val fenceState = inspectCreationFenceState(streamingContent)
        if (isAutoFixing && (fenceState.insideCreationFence || fenceState.hasClosedCreationFence)) {
            val titlePart = fenceState.title?.let { "Verifying $it" } ?: "Verifying & fixing code"
            return ReasoningSummary(
                statusLabel = titlePart,
                steps = headings,
                kind = ActivityKind.VERIFYING,
                hasExpandableTrace = hasTrace
            )
        }
        if (fenceState.insideCreationFence) {
            val titlePart = fenceState.title?.let { "Building $it" } ?: "Building creation"
            return ReasoningSummary(
                statusLabel = titlePart,
                steps = headings,
                kind = ActivityKind.BUILDING,
                hasExpandableTrace = hasTrace
            )
        }

        if (fenceState.hasClosedCreationFence) {
            return ReasoningSummary(
                statusLabel = fenceState.title?.let { "Finishing $it" } ?: "Finishing up",
                steps = headings,
                kind = ActivityKind.RESPONDING,
                hasExpandableTrace = hasTrace
            )
        }

        if (streamingContent.isNotBlank()) {
            val label = if (headings.isNotEmpty() && streamingContent.length < 40) {
                headings.last()
            } else {
                "Writing response"
            }
            return ReasoningSummary(
                statusLabel = label,
                steps = headings,
                kind = ActivityKind.RESPONDING,
                hasExpandableTrace = hasTrace
            )
        }

        val liveHeading = headings.lastOrNull() ?: firstPhraseFallback(cleanTrace) ?: "Thinking"
        return ReasoningSummary(
            statusLabel = liveHeading,
            steps = headings,
            kind = ActivityKind.THINKING,
            hasExpandableTrace = hasTrace
        )
    }

    /**
     * Builds structured chronological timeline nodes for the Summary modal bottom sheet.
     */
    fun buildTimelineNodes(
        reasoningTrace: String,
        streamingContent: String = "",
        isStreaming: Boolean = false,
        activeToolStatus: String? = null
    ): List<TimelineStepNode> {
        val cleanTrace = AutoTodoParser.stripTraceMarker(reasoningTrace).trim()
        val nodes = mutableListOf<TimelineStepNode>()
        val seen = HashSet<String>()

        fun addStep(rawLabel: String, isActive: Boolean = false, overrideStyle: TimelineNodeStyle? = null) {
            val clean = ToolActivityFormatter.humanizeStepLabel(rawLabel)
            if (clean.length < 3) return
            val key = clean.lowercase()
            if (!seen.add(key)) return
            nodes += TimelineStepNode(
                label = clean,
                style = overrideStyle ?: classifyNodeStyle(clean),
                isActive = isActive
            )
        }

        // 1. Collect chronological [step: ...] and heading markers directly in order of appearance
        val markerMatches = mutableListOf<Pair<Int, String>>()
        TAG_HEADER_REGEX.findAll(cleanTrace).forEach { m ->
            val raw = m.groupValues[1].trim()
            if (raw.length >= 3) markerMatches += m.range.first to raw
        }
        MD_HEADER_REGEX.findAll(cleanTrace).forEach { m ->
            cleanHeading(m.groupValues[1])?.let { markerMatches += m.range.first to it }
        }
        BOLD_HEADER_REGEX.findAll(cleanTrace).forEach { m ->
            val start = m.range.first
            val atLineStart = start == 0 || cleanTrace[start - 1] == '\n' ||
                (start >= 2 && cleanTrace.substring((start - 4).coerceAtLeast(0), start).trim().let {
                    it.isEmpty() || it == "-" || it == "*" || it.endsWith(".")
                })
            val candidate = m.groupValues[1]
            if (atLineStart || candidate.split(' ').size <= 7) {
                cleanHeading(candidate)?.let { markerMatches += start to it }
            }
        }
        markerMatches.sortBy { it.first }
        markerMatches.forEach { (_, text) -> addStep(text) }

        // 2. If few structured headings exist, break prose paragraphs into crisp timeline entries
        if (nodes.size < 2 && cleanTrace.isNotBlank() && !cleanTrace.startsWith("Reasoning tokens used:", ignoreCase = true)) {
            val sanitizedTrace = cleanTrace
                .replace(Regex("""\[\[STAGE_DRAFT:[\s\S]*?(?:\[\[/STAGE_DRAFT]]|$)""", RegexOption.IGNORE_CASE), "")
                .replace(TAG_HEADER_REGEX, "")
                .trim()
            sanitizedTrace.lineSequence()
                .map { it.trim().removePrefix("- ").removePrefix("* ").replace(Regex("""[*_`#]+"""), "").trim() }
                .filter { it.length in 10..120 && !it.startsWith("<") && !it.startsWith("{") }
                .take(18)
                .forEach { line ->
                    val sentence = line.substringBefore(". ").trim().trimEnd('.')
                    if (sentence.length >= 8) {
                        addStep("$sentence.")
                    }
                }
        }

        // 3. Append active tool or live thinking node while streaming
        if (isStreaming) {
            val cleanTool = activeToolStatus
                ?.let { ToolActivityFormatter.humanizeStepLabel(it) }
                ?.takeIf { it.isNotBlank() }
            if (!cleanTool.isNullOrBlank()) {
                val existingIdx = nodes.indexOfLast { it.label.equals(cleanTool, ignoreCase = true) }
                if (existingIdx >= 0) {
                    nodes[existingIdx] = nodes[existingIdx].copy(isActive = true)
                } else {
                    addStep(cleanTool, isActive = true)
                }
            } else {
                val fenceState = inspectCreationFenceState(streamingContent)
                val liveLabel = if (fenceState.insideCreationFence && !fenceState.title.isNullOrBlank()) {
                    "Creating ${fenceState.title}"
                } else {
                    "Thinking"
                }
                val liveStyle = if (fenceState.insideCreationFence) TimelineNodeStyle.FILE_CREATE else TimelineNodeStyle.DOT
                if (nodes.lastOrNull()?.label?.equals(liveLabel, ignoreCase = true) == true) {
                    nodes[nodes.lastIndex] = nodes.last().copy(isActive = true, style = liveStyle)
                } else {
                    nodes += TimelineStepNode(label = liveLabel, style = liveStyle, isActive = true)
                }
            }
        }

        return nodes
    }

    fun classifyNodeStyle(label: String): TimelineNodeStyle {
        val lower = label.lowercase()
        return when {
            lower.startsWith("creating ") ||
                lower.startsWith("writing ") ||
                lower.contains(".html") ||
                lower.contains(".aio") ||
                lower.contains(".py") ||
                lower.contains(".kt") ||
                lower.contains(".ts") ||
                lower.contains(".json") -> TimelineNodeStyle.FILE_CREATE
            lower.contains("executing") ||
                lower.contains("run in codespace") ||
                lower.contains("running command") ||
                lower.contains("playwright") ||
                lower.contains("shell") ||
                lower.contains("pytest") -> TimelineNodeStyle.TERMINAL
            lower.contains("search") ||
                lower.contains("read webpage") ||
                lower.contains("reading link") -> TimelineNodeStyle.SEARCH
            lower.contains("codespace") ||
                lower.contains("github") ||
                lower.contains("offload") ||
                lower.contains("drive") ||
                lower.contains("calendar") ||
                lower.contains("gmail") -> TimelineNodeStyle.TOOL
            else -> TimelineNodeStyle.DOT
        }
    }

    private data class FenceState(
        val insideCreationFence: Boolean,
        val hasClosedCreationFence: Boolean,
        val title: String?
    )

    private fun inspectCreationFenceState(content: String): FenceState {
        if (content.isBlank() || !content.contains("```")) {
            return FenceState(false, false, null)
        }
        val lines = content.replace("\r\n", "\n").lines()
        var inFence = false
        var currentLang = ""
        var currentBodyStart = 0
        var hasClosedCreation = false
        var lastTitle: String? = null
        val explicitCreationLangs = setOf("aio-ark", "aio", "ark", "html", "htm", "svg")
        fun isCreationFence(lang: String, body: String): Boolean {
            if (lang in explicitCreationLangs) return true
            if (lang == "aio-action" || lang == "action" || lang == "tool" || lang == "aio-widget") return false
            val head = body.trimStart().take(360)
            return head.contains("<!doctype html", ignoreCase = true) ||
                head.contains("<html", ignoreCase = true) ||
                head.startsWith("@title") ||
                head.contains("\n@kind") ||
                (lang in setOf("json", "") && head.contains("\"code\"") && (head.contains("<html", ignoreCase = true) || head.contains("<!doctype", ignoreCase = true) || head.contains("<canvas", ignoreCase = true))) ||
                (lang in setOf("ts", "typescript") && (head.contains("from '@aio/") || head.contains("from \"@aio/")))
        }

        val bodyBuilder = StringBuilder()
        for (idx in lines.indices) {
            val t = lines[idx].trim()
            if (t.startsWith("```")) {
                if (!inFence) {
                    inFence = true
                    currentLang = t.removePrefix("```").trim().lowercase()
                    currentBodyStart = idx + 1
                    bodyBuilder.clear()
                } else {
                    if (isCreationFence(currentLang, bodyBuilder.toString())) {
                        hasClosedCreation = true
                        extractDraftTitle(bodyBuilder.toString())?.let { lastTitle = it }
                    }
                    inFence = false
                    currentLang = ""
                }
            } else if (inFence && bodyBuilder.length < 1600) {
                if (idx > currentBodyStart) bodyBuilder.append('\n')
                bodyBuilder.append(lines[idx])
            }
        }
        val insideCreation = inFence && isCreationFence(currentLang, bodyBuilder.toString())
        if (insideCreation) {
            extractDraftTitle(bodyBuilder.toString())?.let { lastTitle = it }
        }
        return FenceState(
            insideCreationFence = insideCreation,
            hasClosedCreationFence = hasClosedCreation,
            title = lastTitle
        )
    }

    private fun extractDraftTitle(body: String): String? {
        val raw = JSON_TITLE_REGEX.find(body)?.groupValues?.getOrNull(1)
            ?: AIO_TITLE_REGEX.find(body)?.groupValues?.getOrNull(1)
            ?: HTML_TITLE_REGEX.find(body)?.groupValues?.getOrNull(1)
            ?: return null
        return raw.trim().take(28).ifBlank { null }
    }

    private fun cleanHeading(raw: String): String? {
        val cleaned = raw
            .replace(Regex("""[*_`#]+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd(':', '.', '-', '—')
            .trim()
        if (cleaned.length < 3) return null
        val lower = cleaned.lowercase()
        val isPromptInstructionLeak = lower == "one short control guide" ||
            lower.startsWith("one crisp intro") ||
            lower.startsWith("critical output rule") ||
            lower.startsWith("engineering checklist") ||
            lower.startsWith("silent staged architecture") ||
            lower.startsWith("creative direction") ||
            lower.startsWith("final synthesis rule") ||
            lower.startsWith("autonomous read rule")
        if (isPromptInstructionLeak) return null
        if (cleaned.length > 48) {
            val cut = cleaned.take(48).substringBeforeLast(' ', cleaned.take(48))
            return "$cut…"
        }
        return cleaned
    }

    private fun firstPhraseFallback(trace: String): String? {
        if (trace.length < 12) return null
        val firstLine = trace.lineSequence()
            .map { it.trim().removePrefix("- ").removePrefix("* ") }
            .firstOrNull { it.length >= 6 && !it.startsWith("```") }
            ?: return null
        val sentence = firstLine.substringBefore('.').substringBefore('\n').trim()
        if (sentence.length in 6..44) return cleanHeading(sentence)
        return null
    }
}

/**
 * Sleek, minimal inline reasoning/activity status row:
 *   (clock/spinner icon) "Designing physics loop"  >
 *
 * Strictly collapsed by default during both streaming and finished turns.
 * Tapping expands/collapses an inline monospace accordion panel directly below.
 */
@Composable
fun ReasoningStatusHeader(
    reasoningTrace: String,
    streamingContent: String = "",
    isStreaming: Boolean = false,
    activeToolStatus: String? = null,
    autoTodos: List<AutoTodoItem> = emptyList(),
    messageKey: Any = "stream",
    elapsedSeconds: Int? = null,
    waitingModelLabel: String? = null,
    focusingStepHint: String? = null,
    onOpenSummarySheet: (() -> Unit)? = null,
    onOpenTimelineSheet: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAioVisualTokens.current
    val haptic = LocalHapticFeedback.current
    var isExpanded by remember(messageKey) { mutableStateOf(false) }
    var liveElapsedSec by remember(messageKey, isStreaming) { mutableIntStateOf(0) }

    LaunchedEffect(isStreaming, messageKey) {
        if (!isStreaming) return@LaunchedEffect
        liveElapsedSec = 0
        while (true) {
            delay(1000L)
            liveElapsedSec++
        }
    }

    val effectiveTodos = remember(autoTodos, reasoningTrace) {
        autoTodos.ifEmpty { AutoTodoParser.extractFromTrace(reasoningTrace) }
    }

    val summary = remember(reasoningTrace, streamingContent, isStreaming) {
        ReasoningStatusParser.summarize(
            reasoningTrace = reasoningTrace,
            streamingContent = streamingContent,
            isStreaming = isStreaming
        )
    }

    val timelineNodes = remember(reasoningTrace, streamingContent, isStreaming, activeToolStatus) {
        ReasoningStatusParser.buildTimelineNodes(
            reasoningTrace = reasoningTrace,
            streamingContent = streamingContent,
            isStreaming = isStreaming,
            activeToolStatus = activeToolStatus
        )
    }

    val hasAnyTimeline = summary.hasExpandableTrace || timelineNodes.isNotEmpty() || effectiveTodos.isNotEmpty()
    if (!isStreaming && !hasAnyTimeline) return

    val canOpenSummary = hasAnyTimeline || isStreaming
    val accent = when (summary.kind) {
        ActivityKind.THINKING -> MaterialTheme.colorScheme.primary
        ActivityKind.BUILDING -> MaterialTheme.colorScheme.primary
        ActivityKind.VERIFYING -> MaterialTheme.colorScheme.tertiary
        ActivityKind.RESPONDING -> MaterialTheme.colorScheme.secondary
        ActivityKind.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val todoHint = remember(effectiveTodos) { AutoTodoParser.formatCompactStatus(effectiveTodos) }
    val displayStatus = remember(
        summary,
        activeToolStatus,
        todoHint,
        effectiveTodos,
        focusingStepHint,
        isStreaming,
        liveElapsedSec,
        elapsedSeconds,
        waitingModelLabel,
        reasoningTrace,
        streamingContent
    ) {
        if (isStreaming) {
            val cleanTool = activeToolStatus
                ?.let { raw ->
                    when {
                        raw.equals("Gemini is generating…", ignoreCase = true) -> ""
                        raw.equals("Waiting for Gemini…", ignoreCase = true) -> "Connecting"
                        else -> ToolActivityFormatter.humanizeStepLabel(raw)
                    }
                }
                ?.takeIf { it.isNotBlank() }
            val base = when {
                !cleanTool.isNullOrBlank() -> cleanTool
                !todoHint.isNullOrBlank() -> todoHint
                reasoningTrace.isBlank() && streamingContent.isBlank() && !waitingModelLabel.isNullOrBlank() ->
                    "Thinking"
                else -> ToolActivityFormatter.humanizeStepLabel(summary.statusLabel).ifBlank { "Thinking" }
            }
            if (liveElapsedSec > 0) "$base · ${liveElapsedSec}s" else base
        } else {
            val completedSec = elapsedSeconds?.takeIf { it > 0 }
            val humanLabel = ToolActivityFormatter.humanizeStepLabel(summary.statusLabel)
            when {
                effectiveTodos.isNotEmpty() -> {
                    val done = effectiveTodos.count { it.status == AutoTodoStatus.COMPLETED }
                    if (completedSec != null) "Completed $done of ${effectiveTodos.size} steps · ${completedSec}s"
                    else "Completed $done of ${effectiveTodos.size} steps"
                }
                completedSec != null && summary.steps.size >= 2 ->
                    "Worked through ${summary.steps.size} steps · ${completedSec}s"
                completedSec != null && humanLabel.equals("Thought process", ignoreCase = true) ->
                    "Thought for ${completedSec}s"
                completedSec != null && humanLabel.isNotBlank() ->
                    "$humanLabel · ${completedSec}s"
                humanLabel.isNotBlank() -> humanLabel
                else -> "Completed"
            }
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (onOpenSummarySheet == null && isExpanded) 90f else 0f,
        animationSpec = tween(durationMillis = 110),
        label = "reasoning_chevron_rotation"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .then(
                    if (canOpenSummary) {
                        Modifier.clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (onOpenSummarySheet != null) {
                                onOpenSummarySheet()
                            } else {
                                isExpanded = !isExpanded
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 2.dp, vertical = 6.dp)
                .testTag(if (isStreaming) "streaming_reasoning_toggle" else "reasoning_status_toggle"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActivityStatusIcon(
                kind = summary.kind,
                isStreaming = isStreaming,
                accent = accent
            )

            val statusTextParts = remember(displayStatus) {
                val sepIdx = displayStatus.lastIndexOf(" · ")
                if (sepIdx > 0 && displayStatus.substring(sepIdx + 3).endsWith("s") &&
                    displayStatus.substring(sepIdx + 3).dropLast(1).all { it.isDigit() }
                ) {
                    displayStatus.substring(0, sepIdx) to displayStatus.substring(sepIdx)
                } else {
                    displayStatus to ""
                }
            }

            AnimatedContent(
                targetState = statusTextParts.first,
                transitionSpec = {
                    (fadeIn(tween(110)) togetherWith fadeOut(tween(80)))
                },
                label = "reasoning_status_label",
                modifier = Modifier.weight(1f, fill = false)
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = if (isStreaming) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.5.sp,
                        letterSpacing = 0.1.sp
                    ),
                    color = if (isStreaming) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.94f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (statusTextParts.second.isNotEmpty()) {
                Text(
                    text = statusTextParts.second,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f),
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (canOpenSummary) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = when {
                        onOpenSummarySheet != null -> "Open summary timeline"
                        isExpanded -> "Collapse thinking steps"
                        else -> "Expand thinking steps"
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier
                        .size(17.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded && canOpenSummary,
            enter = fadeIn(tween(100)) + expandVertically(tween(120)),
            exit = fadeOut(tween(85)) + shrinkVertically(tween(100))
        ) {
            val effectiveNodes = timelineNodes.ifEmpty {
                listOf(
                    TimelineStepNode(
                        label = displayStatus.substringBefore(" · "),
                        style = ReasoningStatusParser.classifyNodeStyle(displayStatus),
                        isActive = isStreaming
                    )
                )
            }
            val pastLabels = effectiveNodes.filter { !it.isActive }.map { it.label }
            val activeLabel = effectiveNodes.firstOrNull { it.isActive }?.label
                ?: activeToolStatus?.let { ToolActivityFormatter.humanizeStepLabel(it) }
            val proseSummary = remember(pastLabels, activeLabel, isStreaming, effectiveTodos) {
                if (effectiveTodos.isNotEmpty()) {
                    val done = effectiveTodos.filter { it.status == AutoTodoStatus.COMPLETED }.map { it.content }
                    val current = effectiveTodos.firstOrNull { it.status == AutoTodoStatus.IN_PROGRESS }?.content
                    ToolActivityFormatter.buildSummarySentence(done, current)
                } else {
                    ToolActivityFormatter.buildSummarySentence(
                        pastLabels = pastLabels,
                        activeLabel = if (isStreaming) activeLabel else null
                    )
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(12.dp),
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 6.dp)
                    .testTag("reasoning_inline_accordion")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("reasoning_trace_panel"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (proseSummary.isNotBlank()) {
                        Text(
                            text = proseSummary,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = SpaceGroteskFamily,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (effectiveTodos.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auto_todo_checklist")
                        ) {
                            effectiveTodos.forEach { todo ->
                                val isDone = todo.status == AutoTodoStatus.COMPLETED
                                val isCurrent = todo.status == AutoTodoStatus.IN_PROGRESS
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    when {
                                        isDone -> Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = "Completed",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        isCurrent -> Box(
                                            modifier = Modifier
                                                .size(14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                        else -> Box(
                                            modifier = Modifier.size(14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.outlineVariant)
                                            )
                                        }
                                    }
                                    Text(
                                        text = todo.content,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = SpaceGroteskFamily,
                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                            textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = when {
                                            isCurrent -> MaterialTheme.colorScheme.onSurface
                                            isDone -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    } else if (effectiveNodes.size > 1 || proseSummary.isBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            effectiveNodes.take(8).forEach { node ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (node.isActive && isStreaming) 7.dp else 5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (node.isActive && isStreaming) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                            )
                                    )
                                    Text(
                                        text = node.label,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = SpaceGroteskFamily,
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.sp,
                                            fontWeight = if (node.isActive && isStreaming) FontWeight.Medium else FontWeight.Normal
                                        ),
                                        color = if (node.isActive && isStreaming) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    val timelineOpener = onOpenTimelineSheet ?: onOpenSummarySheet
                    if (timelineOpener != null && (effectiveNodes.size >= 2 || effectiveTodos.isNotEmpty())) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = timelineOpener,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 48.dp)
                                    .testTag("reasoning_open_timeline_btn")
                            ) {
                                Text(
                                    text = "View timeline",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean vertical timeline modal bottom sheet (`×  Summary`) displaying step nodes connected by
 * vertical track lines, file-creation/tool icons, a pulsing bottom active dot, and optional
 * collapsible technical notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryTimelineSheet(
    nodes: List<TimelineStepNode>,
    rawTrace: String = "",
    isActive: Boolean = false,
    title: String = "Work summary",
    roadmapMilestones: List<RoadmapMilestone> = emptyList(),
    planPoints: List<PlanPoint> = emptyList(),
    activityByPoint: Map<String, List<PlanActivityEntry>> = emptyMap(),
    planPhaseLabel: String = "",
    isCurrentProjectPlan: Boolean = false,
    developerMode: Boolean = false,
    onStop: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Steps, 1: Files, 2: Checks, 3: Thinking (Dev)

    val sheetBg = MaterialTheme.colorScheme.surface
    val activeAccent = MaterialTheme.colorScheme.primary
    val sanitizedTrace = remember(rawTrace) { sanitizeTraceForDisplay(rawTrace) }
    val copyLogToast = stringResource(R.string.summary_copied_toast)

    val fileNodes = remember(nodes) { nodes.filter { it.style == TimelineNodeStyle.FILE_CREATE } }
    val checkNodes = remember(nodes) {
        nodes.filter {
            it.style == TimelineNodeStyle.TERMINAL ||
                it.label.contains("check", ignoreCase = true) ||
                it.label.contains("verify", ignoreCase = true) ||
                it.label.contains("lint", ignoreCase = true)
        }
    }
    val passingEvidencePoints = remember(planPoints) {
        planPoints.filter { it.evidence.isNotBlank() }
    }
    val failedActivities = remember(activityByPoint) {
        activityByPoint.values.flatten().filter { !it.ok }
    }
    val checkTotalCount = remember(checkNodes.size, passingEvidencePoints.size, failedActivities.size) {
        checkNodes.size + passingEvidencePoints.size + failedActivities.size
    }
    val tabLabels = remember(developerMode, fileNodes.size, checkTotalCount) {
        buildList {
            add("Steps")
            add(if (fileNodes.isNotEmpty()) "Files (${fileNodes.size})" else "Files")
            add(if (checkTotalCount > 0) "Checks ($checkTotalCount)" else "Checks")
            if (developerMode) add("Thinking")
        }
    }
    val safeSelectedTab = selectedTab.coerceIn(0, tabLabels.lastIndex)
    LaunchedEffect(tabLabels.size) {
        if (selectedTab > tabLabels.lastIndex) {
            selectedTab = tabLabels.lastIndex
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
                .testTag("summary_timeline_sheet")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(48.dp)
                        .testTag("summary_sheet_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_summary),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val summaryMeta = when {
                        isActive -> "Running · ${nodes.size} ${if (nodes.size == 1) "step" else "steps"}"
                        nodes.isEmpty() && planPoints.isEmpty() -> "No activity recorded"
                        planPoints.isNotEmpty() -> {
                            val doneCount = planPoints.count {
                                it.status == PlanPointStatus.DONE || it.status == PlanPointStatus.SKIPPED
                            }
                            "$doneCount/${planPoints.size} plan steps · ${fileNodes.size} files"
                        }
                        else -> "${nodes.size} steps · ${fileNodes.size} files"
                    }
                    Text(
                        text = summaryMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                TextButton(
                    onClick = {
                        val copyText = buildString {
                            append("# $title\n")
                            if (isActive) append("Status: Running\n")
                            if (planPhaseLabel.isNotBlank()) append("Phase: $planPhaseLabel\n")
                            append("Steps: ${nodes.size} · Files: ${fileNodes.size} · Checks: $checkTotalCount\n")
                            if (planPoints.isNotEmpty()) {
                                append("\n## Plan points\n")
                                planPoints.forEach { pt ->
                                    append("- ${pt.status.checkbox} ${pt.id} ${pt.title} (${pt.status.label})")
                                    if (pt.evidence.isNotBlank()) append(" | proof: ${pt.evidence}")
                                    if (pt.reason.isNotBlank()) append(" | note: ${pt.reason}")
                                    append('\n')
                                }
                            } else if (roadmapMilestones.isNotEmpty()) {
                                append("\n## Milestones\n")
                                roadmapMilestones.forEachIndexed { idx, m ->
                                    append("${idx + 1}. [${m.status.name}] ${m.label}\n")
                                }
                            }
                            if (failedActivities.isNotEmpty()) {
                                append("\n## Failures & guards\n")
                                failedActivities.forEach { f ->
                                    append("- [FAIL] ${f.title}")
                                    if (f.detail.isNotBlank()) append(" — ${f.detail}")
                                    append('\n')
                                }
                            }
                            if (nodes.isNotEmpty()) {
                                append("\n## Steps\n")
                                nodes.forEachIndexed { idx, n ->
                                    append("${idx + 1}. ${n.label}")
                                    if (n.detail.isNotBlank()) append(" — ${n.detail}")
                                    append('\n')
                                }
                            }
                            if (developerMode && sanitizedTrace.isNotBlank()) {
                                append("\n## Model reasoning\n")
                                append(sanitizedTrace)
                            }
                        }.trim()
                        clipboard.setText(AnnotatedString(copyText.ifBlank { title }))
                        Toast.makeText(context, copyLogToast, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .heightIn(min = 48.dp)
                        .testTag("summary_copy_log_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Copy",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            // Segmented tab bar with 48dp minimum touch targets
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tabLabels.forEachIndexed { idx, label ->
                        val active = safeSelectedTab == idx
                        Surface(
                            color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                            border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedTab = idx }
                                .testTag("summary_tab_$idx")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (safeSelectedTab) {
                    0 -> {
                        val doneTotal = if (planPoints.isNotEmpty()) {
                            planPoints.count { it.status == PlanPointStatus.DONE || it.status == PlanPointStatus.SKIPPED }
                        } else {
                            roadmapMilestones.count { it.status == MilestoneStatus.COMPLETED }
                        }
                        val grandTotal = if (planPoints.isNotEmpty()) planPoints.size else roadmapMilestones.size
                        val blockedPt = planPoints.firstOrNull { it.status == PlanPointStatus.BLOCKED }

                        if (grandTotal > 0) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = if (isCurrentProjectPlan) "Current project plan" else "Plan progress",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "$doneTotal of $grandTotal steps finished",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        val phaseBadge = planPhaseLabel.ifBlank {
                                            when {
                                                blockedPt != null -> "Blocked"
                                                doneTotal >= grandTotal -> "Done"
                                                isActive -> "Running"
                                                else -> "Active"
                                            }
                                        }
                                        Surface(
                                            color = if (blockedPt != null) MaterialTheme.colorScheme.errorContainer
                                            else MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(2.dp)
                                        ) {
                                            Text(
                                                text = phaseBadge,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (blockedPt != null) MaterialTheme.colorScheme.onErrorContainer
                                                else MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = { (doneTotal.toFloat() / grandTotal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                        color = if (blockedPt != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                    )
                                    if (blockedPt != null && blockedPt.reason.isNotBlank()) {
                                        Text(
                                            text = "Blocked at ${blockedPt.id}: ${blockedPt.reason}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }

                        if (planPoints.isNotEmpty()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("summary_roadmap_milestones")
                            ) {
                                planPoints.forEach { pt ->
                                    val entries = activityByPoint[pt.id].orEmpty()
                                    val borderColor = when (pt.status) {
                                        PlanPointStatus.BLOCKED -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                                        PlanPointStatus.IN_PROGRESS, PlanPointStatus.VERIFYING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, borderColor),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                when (pt.status) {
                                                    PlanPointStatus.DONE -> Icon(
                                                        imageVector = Icons.Outlined.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    PlanPointStatus.BLOCKED -> Icon(
                                                        imageVector = Icons.Outlined.ErrorOutline,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    PlanPointStatus.IN_PROGRESS, PlanPointStatus.VERIFYING -> PulsingTimelineDot(accent = activeAccent)
                                                    else -> Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.outlineVariant)
                                                    )
                                                }
                                                Text(
                                                    text = pt.id,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = JetBrainsMonoFamily,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = pt.title,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontFamily = SpaceGroteskFamily,
                                                        fontWeight = if (pt.status == PlanPointStatus.IN_PROGRESS || pt.status == PlanPointStatus.VERIFYING) FontWeight.SemiBold else FontWeight.Medium
                                                    ),
                                                    color = if (pt.status == PlanPointStatus.BLOCKED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = pt.status.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = when (pt.status) {
                                                        PlanPointStatus.BLOCKED -> MaterialTheme.colorScheme.error
                                                        PlanPointStatus.DONE -> MaterialTheme.colorScheme.primary
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                            if (pt.evidence.isNotBlank()) {
                                                Text(
                                                    text = "Verified: ${pt.evidence}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            } else if (pt.reason.isNotBlank()) {
                                                Text(
                                                    text = pt.reason,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (pt.status == PlanPointStatus.BLOCKED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (entries.isNotEmpty()) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                entries.takeLast(6).forEach { act ->
                                                    Row(
                                                        verticalAlignment = Alignment.Top,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = if (act.ok) "✓" else "!",
                                                            fontFamily = JetBrainsMonoFamily,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (act.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                                        )
                                                        Text(
                                                            text = "${act.title}${if (act.detail.isNotBlank()) " — ${act.detail}" else ""}",
                                                            fontFamily = JetBrainsMonoFamily,
                                                            fontSize = 11.sp,
                                                            lineHeight = 15.sp,
                                                            color = if (act.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (roadmapMilestones.isNotEmpty()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("summary_roadmap_milestones")
                            ) {
                                roadmapMilestones.forEach { m ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        when (m.status) {
                                            MilestoneStatus.COMPLETED -> Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            MilestoneStatus.FAILED -> Icon(
                                                imageVector = Icons.Outlined.ErrorOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            MilestoneStatus.IN_PROGRESS -> PulsingTimelineDot(accent = activeAccent)
                                            MilestoneStatus.PENDING -> Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.outlineVariant)
                                            )
                                        }
                                        Text(
                                            text = m.label,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = SpaceGroteskFamily,
                                                fontWeight = if (m.status == MilestoneStatus.IN_PROGRESS) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            color = when (m.status) {
                                                MilestoneStatus.FAILED -> MaterialTheme.colorScheme.error
                                                MilestoneStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                                                else -> MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        val generalEntries = activityByPoint.entries
                            .filter { (key, list) -> list.isNotEmpty() && planPoints.none { it.id == key } }
                        if (generalEntries.isNotEmpty()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("summary_point_activity_groups")
                            ) {
                                Text(
                                    text = "Other activity",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                generalEntries.forEach { (_, list) ->
                                    list.takeLast(8).forEach { act ->
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = if (act.ok) "✓" else "!",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 11.sp,
                                                color = if (act.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                            )
                                            Text(
                                                text = "${act.title}${if (act.detail.isNotBlank()) " — ${act.detail}" else ""}",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 11.sp,
                                                color = if (act.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (nodes.isNotEmpty()) {
                            Text(
                                text = "Turn timeline",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            Column(modifier = Modifier.fillMaxWidth()) {
                                nodes.forEachIndexed { index, node ->
                                    TimelineNodeRow(
                                        node = node,
                                        showTopLine = index > 0,
                                        showBottomLine = index < nodes.lastIndex,
                                        activeAccent = activeAccent,
                                        isStreamActive = isActive
                                    )
                                }
                            }
                        } else if (planPoints.isEmpty() && roadmapMilestones.isEmpty() && generalEntries.isEmpty()) {
                            SummaryEmptyState(
                                icon = Icons.Outlined.Schedule,
                                title = "No steps yet",
                                subtitle = "Actions and plan milestones will appear here as AIO works."
                            )
                        }
                    }

                    1 -> {
                        if (fileNodes.isEmpty()) {
                            SummaryEmptyState(
                                icon = Icons.Outlined.NoteAdd,
                                title = "No file edits recorded",
                                subtitle = "Files created or patched during this turn will be listed here."
                            )
                        } else {
                            fileNodes.forEach { fn ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.NoteAdd,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = fn.label,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (fn.detail.isNotBlank()) {
                                                Text(
                                                    text = fn.detail,
                                                    fontFamily = JetBrainsMonoFamily,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (checkTotalCount == 0) {
                            SummaryEmptyState(
                                icon = Icons.Outlined.Verified,
                                title = "No verification checks yet",
                                subtitle = "Passing evidence, compiler checks, and guard alerts appear here."
                            )
                        } else {
                            if (passingEvidencePoints.isNotEmpty()) {
                                Text(
                                    text = "Verified plan evidence",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                passingEvidencePoints.forEach { pt ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = "${pt.id} · ${pt.title}",
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = pt.evidence,
                                                    fontFamily = JetBrainsMonoFamily,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (failedActivities.isNotEmpty()) {
                                Text(
                                    text = "Failed checks & guards",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.error
                                )
                                failedActivities.forEach { finding ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ErrorOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = finding.title,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                                if (finding.detail.isNotBlank()) {
                                                    Text(
                                                        text = finding.detail,
                                                        fontFamily = JetBrainsMonoFamily,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (checkNodes.isNotEmpty()) {
                                Text(
                                    text = "Checks & commands",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                checkNodes.forEach { cn ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Terminal,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = cn.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (cn.detail.isNotBlank()) {
                                                    Text(
                                                        text = cn.detail,
                                                        fontFamily = JetBrainsMonoFamily,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        if (!developerMode || sanitizedTrace.isBlank()) {
                            SummaryEmptyState(
                                icon = Icons.Outlined.AutoAwesome,
                                title = "No reasoning trace",
                                subtitle = "Enable Developer Mode to inspect raw model reasoning."
                            )
                        } else {
                            Text(
                                text = "Model reasoning (may be wrong)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("reasoning_trace_panel")
                            ) {
                                Text(
                                    text = formatReasoningBody(sanitizedTrace, MaterialTheme.colorScheme.onSurface),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isActive && onStop != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = onStop,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("summary_stop_btn")
                    ) {
                        Text("Stop run", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun TimelineNodeRow(
    node: TimelineStepNode,
    showTopLine: Boolean,
    showBottomLine: Boolean,
    activeAccent: Color,
    isStreamActive: Boolean
) {
    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Left vertical track column
        Column(
            modifier = Modifier
                .width(22.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .height(6.dp)
                    .background(if (showTopLine) lineColor else Color.Transparent)
            )
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    node.style == TimelineNodeStyle.FILE_CREATE -> Icon(
                        imageVector = Icons.Outlined.NoteAdd,
                        contentDescription = null,
                        tint = if (node.isActive) activeAccent else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                    node.style == TimelineNodeStyle.TERMINAL -> Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = null,
                        tint = if (node.isActive) activeAccent else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                    node.style == TimelineNodeStyle.SEARCH -> Icon(
                        imageVector = Icons.Outlined.Public,
                        contentDescription = null,
                        tint = if (node.isActive) activeAccent else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                    node.style == TimelineNodeStyle.TOOL -> Icon(
                        imageVector = Icons.Outlined.Build,
                        contentDescription = null,
                        tint = if (node.isActive) activeAccent else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                    node.isActive && isStreamActive -> PulsingTimelineDot(accent = activeAccent)
                    else -> Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (node.isActive) activeAccent else dotColor)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (showBottomLine) lineColor else Color.Transparent)
            )
        }

        // Step label + optional badge/detail
        val highlight = node.style != TimelineNodeStyle.DOT || node.isActive
        val styleBadge = when (node.style) {
            TimelineNodeStyle.FILE_CREATE -> "File"
            TimelineNodeStyle.TERMINAL -> "Shell"
            TimelineNodeStyle.SEARCH -> "Search"
            TimelineNodeStyle.TOOL -> "Tool"
            TimelineNodeStyle.DOT -> null
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 2.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = node.label,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 15.5.sp,
                        lineHeight = 22.sp,
                        fontWeight = if (highlight) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = when {
                        node.isActive -> MaterialTheme.colorScheme.onSurface
                        highlight -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.94f)
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                    },
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (styleBadge != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = styleBadge,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (node.detail.isNotBlank()) {
                Text(
                    text = node.detail,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PulsingTimelineDot(accent: Color) {
    val animatorsEnabled = remember {
        runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }
    val alpha: Float
    val scaleRadius: Float
    if (animatorsEnabled) {
        val infinite = rememberInfiniteTransition(label = "timeline_pulse")
        val a by infinite.animateFloat(
            initialValue = 0.50f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 780, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "timeline_pulse_alpha"
        )
        val r by infinite.animateFloat(
            initialValue = 0.72f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 780, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "timeline_pulse_radius"
        )
        alpha = a
        scaleRadius = r
    } else {
        alpha = 1f
        scaleRadius = 0.92f
    }
    Canvas(modifier = Modifier.size(16.dp)) {
        drawCircle(
            color = accent.copy(alpha = 0.22f * alpha),
            radius = 7.dp.toPx() * scaleRadius
        )
        drawCircle(
            color = accent.copy(alpha = alpha),
            radius = 4.2.dp.toPx()
        )
    }
}

@Composable
private fun ActivityStatusIcon(
    kind: ActivityKind,
    isStreaming: Boolean,
    accent: Color
) {
    if (isStreaming) {
        val animatorsEnabled = remember {
            runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
        }
        val pulse: Float = if (animatorsEnabled) {
            val infinite = rememberInfiniteTransition(label = "activity_dot")
            val p by infinite.animateFloat(
                initialValue = 0.42f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "activity_pulse"
            )
            p
        } else {
            0.9f
        }
        Canvas(modifier = Modifier.size(14.dp)) {
            drawCircle(
                color = accent.copy(alpha = 0.20f * pulse),
                radius = 6.2.dp.toPx()
            )
            drawCircle(
                color = accent.copy(alpha = pulse),
                radius = 3.2.dp.toPx()
            )
        }
    } else {
        val icon = when (kind) {
            ActivityKind.BUILDING -> Icons.Outlined.Build
            ActivityKind.RESPONDING -> Icons.Outlined.AutoAwesome
            else -> Icons.Outlined.Schedule
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent.copy(alpha = 0.85f),
            modifier = Modifier.size(15.dp)
        )
    }
}

private val TRACE_INTERNAL_TAG_REGEX = Regex(
    """(?i)\[(?:status|step|activity)\s*:[^\]]+\]|<tool_call>[\s\S]*?(?:</tool_call>|$)|\[\[STAGE_DRAFT:[\s\S]*?(?:\[\[/STAGE_DRAFT]]|$)"""
)

private fun sanitizeTraceForDisplay(trace: String): String =
    TRACE_INTERNAL_TAG_REGEX.replace(AutoTodoParser.stripTraceMarker(trace), "")
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()

private fun formatReasoningBody(trace: String, headingColor: Color) = buildAnnotatedString {
    val clean = sanitizeTraceForDisplay(trace)
    var idx = 0
    while (idx < clean.length) {
        if (clean.startsWith("**", idx)) {
            val end = clean.indexOf("**", idx + 2)
            if (end > idx + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = headingColor)) {
                    append(clean.substring(idx + 2, end))
                }
                idx = end + 2
                continue
            }
        }
        append(clean[idx])
        idx++
    }
}
