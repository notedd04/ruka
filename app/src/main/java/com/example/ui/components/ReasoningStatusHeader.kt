package com.example.ui.components

import android.animation.ValueAnimator
import android.content.Intent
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.core.content.FileProvider
import com.example.ai.MilestoneStatus
import com.example.ai.RoadmapMilestone
import com.example.engine.PlanActivityEntry
import com.example.engine.PlanPoint
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import kotlinx.coroutines.launch
import java.io.File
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
        if (trace.isBlank()) return emptyList()
        val ordered = mutableListOf<Pair<Int, String>>()

        TAG_HEADER_REGEX.findAll(trace).forEach { m ->
            cleanHeading(m.groupValues[1])?.let { ordered.add(m.range.first to it) }
        }
        MD_HEADER_REGEX.findAll(trace).forEach { m ->
            cleanHeading(m.groupValues[1])?.let { ordered.add(m.range.first to it) }
        }
        BOLD_HEADER_REGEX.findAll(trace).forEach { m ->
            val start = m.range.first
            val atLineStart = start == 0 || trace[start - 1] == '\n' ||
                (start >= 2 && trace.substring((start - 4).coerceAtLeast(0), start).trim().let { it.isEmpty() || it == "-" || it == "*" || it.endsWith(".") })
            val candidate = m.groupValues[1]
            if (atLineStart || candidate.split(' ').size <= 7) {
                cleanHeading(candidate)?.let { ordered.add(start to it) }
            }
        }
        if (ordered.isEmpty()) {
            NUMBERED_HEADER_REGEX.findAll(trace).forEach { m ->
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
        val cleanTrace = reasoningTrace.trim()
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
        val cleanTrace = reasoningTrace.trim()
        val nodes = mutableListOf<TimelineStepNode>()
        val seen = HashSet<String>()

        fun addStep(rawLabel: String, isActive: Boolean = false, overrideStyle: TimelineNodeStyle? = null) {
            val clean = rawLabel
                .replace(Regex("""\s+"""), " ")
                .trim()
                .trimEnd('…')
                .trim()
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
                ?.replace("Running ", "")
                ?.trim()
                ?.trimEnd('…', '.')
                ?.trim()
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
    messageKey: Any = "stream",
    elapsedSeconds: Int? = null,
    waitingModelLabel: String? = null,
    focusingStepHint: String? = null,
    isError: Boolean = false,
    onOpenSummarySheet: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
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

    val hasAnyTimeline = summary.hasExpandableTrace || timelineNodes.isNotEmpty()
    if (!isStreaming && !hasAnyTimeline) return

    val canOpenSummary = hasAnyTimeline || isStreaming
    // Colour appears ONLY for an error; otherwise neutral dot.
    val accent = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

    val displayStatus = remember(
        summary,
        activeToolStatus,
        focusingStepHint,
        isStreaming,
        liveElapsedSec,
        elapsedSeconds,
        waitingModelLabel,
        reasoningTrace,
        streamingContent
    ) {
        if (isStreaming) {
            val rawHint = focusingStepHint?.trim().orEmpty().ifBlank { activeToolStatus?.trim().orEmpty() }
            val fixedVocabulary = when {
                !waitingModelLabel.isNullOrBlank() && liveElapsedSec >= 8 && streamingContent.isBlank() ->
                    "Gemini is still working"
                rawHint.contains("read", ignoreCase = true) || rawHint.contains("list", ignoreCase = true) ||
                    rawHint.contains("search", ignoreCase = true) || rawHint.contains("grep", ignoreCase = true) ->
                    "Reading a file"
                rawHint.contains("write", ignoreCase = true) || rawHint.contains("patch", ignoreCase = true) ||
                    rawHint.contains("edit", ignoreCase = true) || rawHint.contains("create", ignoreCase = true) ||
                    summary.kind == ActivityKind.BUILDING ->
                    "Writing a file"
                rawHint.contains("check", ignoreCase = true) || rawHint.contains("verify", ignoreCase = true) ||
                    rawHint.contains("lint", ignoreCase = true) || rawHint.contains("test", ignoreCase = true) ||
                    summary.kind == ActivityKind.VERIFYING ->
                    "Running a check"
                streamingContent.isNotBlank() ->
                    "Writing the reply"
                else -> "Thinking"
            }
            if (liveElapsedSec > 0) "$fixedVocabulary · ${liveElapsedSec}s" else fixedVocabulary
        } else {
            val completedSec = elapsedSeconds?.takeIf { it > 0 }
            when {
                completedSec != null && summary.steps.size >= 2 ->
                    "Worked ${completedSec}s · ${summary.steps.size} steps"
                completedSec != null ->
                    "Worked ${completedSec}s"
                else -> summary.statusLabel
            }
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (onOpenSummarySheet == null && isExpanded) 90f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "reasoning_chevron_rotation"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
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

            AnimatedContent(
                targetState = displayStatus,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                label = "reasoning_status_label",
                modifier = Modifier.weight(1f, fill = false)
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = if (isStreaming) FontWeight.Medium else FontWeight.Normal,
                        fontSize = 14.sp
                    ),
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else if (isStreaming) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (canOpenSummary) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = when {
                        onOpenSummarySheet != null -> "Open work summary"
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
            enter = fadeIn(tween(160)) + expandVertically(tween(180)),
            exit = fadeOut(tween(130)) + shrinkVertically(tween(150))
        ) {
            val cleanRaw = reasoningTrace.trim()
            val effectiveNodes = timelineNodes.ifEmpty {
                listOf(
                    TimelineStepNode(
                        label = displayStatus,
                        style = ReasoningStatusParser.classifyNodeStyle(displayStatus),
                        isActive = isStreaming
                    )
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(10.dp),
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
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    effectiveNodes.forEach { node ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = if (node.isActive && isStreaming) "▸" else "•",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (node.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = node.label,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = if (node.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (cleanRaw.isNotBlank()) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                        Text(
                            text = formatReasoningBody(cleanRaw, MaterialTheme.colorScheme.onSurface),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reasoning_trace_panel")
                        )
                    }
                }
            }
        }
    }
}

/**
 * 85%-height structured Work Summary modal bottom sheet (`Steps`, `Files`, `Checks`, and Dev-only `Thinking`).
 * Backed by a virtualized `LazyColumn` so 5,000-line logs open cleanly without stutter.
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
    statusChip: String = if (isActive) "Running" else "Passed",
    totalSeconds: Int = 0,
    modelAndAccountCaption: String = "",
    outcomeSentence: String = "",
    filesChangedCount: Int = 0,
    checksPassedCount: Int = 0,
    checksTotalCount: Int = 0,
    findings: List<WorkCheckFindingUi> = emptyList(),
    fileChanges: List<WorkFileChangeUi> = emptyList(),
    workSteps: List<WorkStepUi> = emptyList(),
    userRequestPreview: String = "",
    developerMode: Boolean = false,
    onOpenDuskLine: (file: String, line: Int) -> Unit = { _, _ -> },
    onFixFinding: (WorkCheckFindingUi) -> Unit = {},
    onUndoFile: (file: String) -> Unit = {},
    onUndoAllFiles: () -> Unit = {},
    onStop: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val stepsListState = rememberLazyListState()

    val effectiveSteps = remember(workSteps, nodes, activityByPoint, planPoints) {
        if (workSteps.isNotEmpty()) {
            workSteps
        } else if (activityByPoint.isNotEmpty()) {
            activityByPoint.flatMap { (pointId, entries) ->
                val ptLabel = planPoints.firstOrNull { it.id == pointId }?.let { "${it.id} ${it.title}" } ?: pointId
                entries.mapIndexed { idx, act ->
                    WorkStepUi(
                        id = "${pointId}_$idx",
                        title = act.title,
                        category = "Writing",
                        durationMs = 0L,
                        ok = act.ok,
                        outputPreview = act.detail,
                        planStepLabel = ptLabel
                    )
                }
            }
        } else {
            nodes.mapIndexed { idx, n ->
                WorkStepUi(
                    id = "node_$idx",
                    title = n.label,
                    category = when (n.style) {
                        TimelineNodeStyle.FILE_CREATE -> "Writing"
                        TimelineNodeStyle.TERMINAL -> "Running a check"
                        TimelineNodeStyle.SEARCH -> "Searching"
                        TimelineNodeStyle.TOOL -> "Fetching"
                        TimelineNodeStyle.DOT -> "Reading"
                    },
                    durationMs = 0L,
                    ok = true,
                    outputPreview = n.detail
                )
            }
        }
    }

    val sanitizedTrace = remember(rawTrace) { stripStandingRulesAndRawPrompt(sanitizeTraceForDisplay(rawTrace)) }
    val tabs = remember(developerMode) {
        if (developerMode) listOf("Steps", "Files", "Checks", "Thinking")
        else listOf("Steps", "Files", "Checks")
    }
    var selectedTab by remember(developerMode) { mutableIntStateOf(0) }
    var overflowExpanded by remember { mutableStateOf(false) }

    val badgeTone = when (statusChip.lowercase()) {
        "failed" -> AioBadgeTone.DANGER
        "stopped" -> AioBadgeTone.NEUTRAL
        "running" -> AioBadgeTone.ACCENT
        else -> AioBadgeTone.POSITIVE
    }

    val firstFailureIdx = remember(effectiveSteps) { effectiveSteps.indexOfFirst { !it.ok } }
    val maxStepDurationMs = remember(effectiveSteps) {
        effectiveSteps.maxOfOrNull { it.durationMs }?.coerceAtLeast(1L) ?: 1L
    }

    val reportMarkdown = remember(
        userRequestPreview,
        outcomeSentence,
        effectiveSteps,
        findings,
        fileChanges,
        modelAndAccountCaption,
        totalSeconds,
        statusChip
    ) {
        buildString {
            appendLine("# Work summary ($statusChip)")
            if (modelAndAccountCaption.isNotBlank()) appendLine("- **Model:** $modelAndAccountCaption")
            if (totalSeconds > 0) appendLine("- **Duration:** ${totalSeconds}s")
            if (userRequestPreview.isNotBlank()) {
                appendLine("\n## Request")
                appendLine(userRequestPreview.take(400))
            }
            if (outcomeSentence.isNotBlank()) {
                appendLine("\n## Outcome")
                appendLine(outcomeSentence)
            }
            appendLine("\n## Steps (${effectiveSteps.size})")
            effectiveSteps.forEachIndexed { idx, s ->
                val st = if (s.ok) "PASS" else "FAIL"
                appendLine("${idx + 1}. [$st] ${s.title}${if (s.durationMs > 0) " (${s.durationMs}ms)" else ""}")
            }
            if (fileChanges.isNotEmpty()) {
                appendLine("\n## Files (${fileChanges.size})")
                fileChanges.forEach { f -> appendLine("- `${f.path}` (+${f.addedLines} -${f.removedLines})") }
            }
            if (findings.isNotEmpty()) {
                appendLine("\n## Findings (${findings.size})")
                findings.forEach { f -> appendLine("- `${f.file}:${f.line}` [${f.severity}] ${f.message}") }
            }
        }.trim()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
                .testTag("summary_timeline_sheet")
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("summary_sheet_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_summary)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = SpaceGroteskFamily),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        AioStatusBadge(text = statusChip, tone = badgeTone)
                        if (totalSeconds > 0) {
                            Text(
                                text = "${totalSeconds}s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (modelAndAccountCaption.isNotBlank()) {
                        Text(
                            text = modelAndAccountCaption,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { overflowExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("summary_overflow_btn")
                    ) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More summary actions")
                    }
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Copy report") },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                clipboard.setText(AnnotatedString(reportMarkdown))
                                Toast.makeText(context, "Copied work report", Toast.LENGTH_SHORT).show()
                            }
                        )
                        if (developerMode && sanitizedTrace.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Copy raw log") },
                                leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    clipboard.setText(AnnotatedString(sanitizedTrace))
                                    Toast.makeText(context, "Copied raw log", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Share as file") },
                            leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                runCatching {
                                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                    val f = File(dir, "aio_work_summary.md").apply { writeText(reportMarkdown) }
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/markdown"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share work summary"))
                                }
                            }
                        )
                    }
                }
            }

            // Outcome block
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (outcomeSentence.isNotBlank()) {
                    Text(
                        text = outcomeSentence,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "${effectiveSteps.size} steps · ${maxOf(filesChangedCount, fileChanges.size)} files changed · $checksPassedCount/$checksTotalCount checks passed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AioSegmentedRow(
                options = tabs,
                selectedIndex = selectedTab.coerceIn(0, tabs.lastIndex),
                onSelect = { selectedTab = it },
                testTagPrefix = "summary_tab",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Virtualized content area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (tabs.getOrElse(selectedTab) { "Steps" }) {
                    "Steps" -> {
                        if (effectiveSteps.isEmpty() && roadmapMilestones.isEmpty()) {
                            Box(modifier = Modifier.padding(16.dp)) {
                                AioEmptyState(
                                    icon = Icons.Outlined.Schedule,
                                    heading = stringResource(R.string.summary_empty_steps),
                                    sentence = "This reply finished without running workspace or shell steps."
                                )
                            }
                        } else {
                            LazyColumn(
                                state = stepsListState,
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (firstFailureIdx >= 0) {
                                    item(key = "jump_fail") {
                                        TextButton(
                                            onClick = {
                                                scope.launch { stepsListState.animateScrollToItem(firstFailureIdx + 1) }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Jump to first failure")
                                        }
                                    }
                                }
                                if (roadmapMilestones.isNotEmpty()) {
                                    items(roadmapMilestones, key = { "rm_${it.label}" }) { m ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = when (m.status) {
                                                    MilestoneStatus.COMPLETED -> Icons.Outlined.Check
                                                    MilestoneStatus.FAILED -> Icons.Outlined.ErrorOutline
                                                    else -> Icons.Outlined.Schedule
                                                },
                                                contentDescription = null,
                                                tint = if (m.status == MilestoneStatus.FAILED) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                },
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = m.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                                itemsIndexed(effectiveSteps, key = { i, s -> "${s.id}_$i" }) { _, step ->
                                    ExpandableWorkStepRow(
                                        step = step,
                                        maxDurationMs = maxStepDurationMs
                                    )
                                }
                            }
                        }
                    }

                    "Files" -> {
                        if (fileChanges.isEmpty()) {
                            Box(modifier = Modifier.padding(16.dp)) {
                                AioEmptyState(
                                    icon = Icons.Outlined.NoteAdd,
                                    heading = "No files changed",
                                    sentence = "File edits and snapshots in .history/ appear here during build tasks."
                                )
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                item(key = "undo_all") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(
                                            onClick = onUndoAllFiles,
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Undo all (.history/)")
                                        }
                                    }
                                }
                                items(fileChanges, key = { it.path }) { fc ->
                                    WorkFileChangeRow(
                                        change = fc,
                                        onOpenInDusk = { onOpenDuskLine(fc.path, 1) },
                                        onUndo = { onUndoFile(fc.path) }
                                    )
                                }
                            }
                        }
                    }

                    "Checks" -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "checks_summary_card") {
                                ChecksResultCard(
                                    passed = findings.isEmpty() && statusChip.equals("Passed", ignoreCase = true),
                                    findings = findings,
                                    onOpenDuskLine = onOpenDuskLine,
                                    onFixInChat = onFixFinding
                                )
                            }
                        }
                    }

                    "Thinking" -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "thinking_disclaimer") {
                                Text(
                                    text = "Model reasoning, may be wrong",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (sanitizedTrace.isBlank()) {
                                item(key = "thinking_empty") {
                                    AioEmptyState(
                                        icon = Icons.Outlined.AutoAwesome,
                                        heading = "No reasoning captured",
                                        sentence = "Gemini did not return a separate reasoning block for this turn."
                                    )
                                }
                            } else {
                                itemsIndexed(sanitizedTrace.lines().chunked(40), key = { idx, _ -> "th_$idx" }) { _, chunk ->
                                    Text(
                                        text = chunk.joinToString("\n"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isActive) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Work is currently running",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    AioSecondaryButton(
                        text = "Stop",
                        onClick = onStop,
                        icon = Icons.Outlined.Stop,
                        modifier = Modifier.testTag("summary_pinned_stop_btn")
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandableWorkStepRow(
    step: WorkStepUi,
    maxDurationMs: Long
) {
    var expanded by remember(step.id) { mutableStateOf(false) }
    var showFullOutput by remember(step.id) { mutableStateOf(false) }
    val outputLines = remember(step.outputPreview) { step.outputPreview.lines() }
    val durationFraction = (step.durationMs.toFloat() / maxDurationMs.toFloat()).coerceIn(0.05f, 1f)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (!step.ok) MaterialTheme.colorScheme.error.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = when (step.category) {
                        "Writing" -> Icons.Outlined.NoteAdd
                        "Running a check" -> Icons.Outlined.Terminal
                        "Searching", "Fetching" -> Icons.Outlined.Public
                        else -> Icons.Outlined.Schedule
                    },
                    contentDescription = null,
                    tint = if (step.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = step.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (step.planStepLabel.isNotBlank() || step.attemptCount > 1) {
                        Text(
                            text = buildList {
                                if (step.planStepLabel.isNotBlank()) add(step.planStepLabel)
                                if (step.attemptCount > 1) {
                                    add("Tried ${step.attemptCount} times")
                                }
                                if (step.repeatedSameFailure) add("Repeated failure")
                            }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (step.repeatedSameFailure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (step.durationMs > 0) {
                    Text(
                        text = "${(step.durationMs / 1000.0).let { String.format(java.util.Locale.US, "%.1fs", it) }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AioStatusBadge(
                    text = if (step.ok) "Done" else "Failed",
                    tone = if (step.ok) AioBadgeTone.POSITIVE else AioBadgeTone.DANGER
                )
            }
            if (step.durationMs > 0) {
                LinearProgressIndicator(
                    progress = { durationFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (step.inputSummary.isNotBlank()) {
                    Text(
                        text = "Input: ${step.inputSummary}",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (outputLines.isNotEmpty() && step.outputPreview.isNotBlank()) {
                    val visibleOutput = if (showFullOutput) step.outputPreview else outputLines.take(6).joinToString("\n")
                    Text(
                        text = visibleOutput,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (outputLines.size > 6) {
                        TextButton(
                            onClick = { showFullOutput = !showFullOutput },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(if (showFullOutput) "Show less" else "Show all (${outputLines.size} lines)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkFileChangeRow(
    change: WorkFileChangeUi,
    onOpenInDusk: () -> Unit,
    onUndo: () -> Unit
) {
    var showDiff by remember(change.path) { mutableStateOf(false) }
    var showFullDiff by remember(change.path) { mutableStateOf(false) }
    val diffLines = remember(change.diffPreview) { change.diffPreview.lines() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { showDiff = !showDiff },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = change.path,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "+${change.addedLines} -${change.removedLines}",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onOpenInDusk,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Open in Dusk") }
                if (change.canUndo) {
                    IconButton(onClick = onUndo, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo file")
                    }
                }
            }
            if (showDiff && change.diffPreview.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val visibleDiff = if (showFullDiff) change.diffPreview else diffLines.take(6).joinToString("\n")
                Text(
                    text = visibleDiff,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (diffLines.size > 6) {
                    TextButton(
                        onClick = { showFullDiff = !showFullDiff },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (showFullDiff) "Show less" else "Show all")
                    }
                }
            }
        }
    }
}

private fun stripStandingRulesAndRawPrompt(trace: String): String =
    trace.lineSequence()
        .filterNot { line ->
            val l = line.trim().lowercase()
            l.startsWith("critical output rule") ||
                l.startsWith("standing rules") ||
                l.startsWith("shared vocabulary") ||
                l.contains("<system_rules>")
        }
        .joinToString("\n")
        .trim()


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
                        shape = RoundedCornerShape(999.dp)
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
    TRACE_INTERNAL_TAG_REGEX.replace(trace, "")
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
