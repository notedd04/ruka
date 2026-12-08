package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily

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

/**
 * Pure parser for extracting concise, model-authored activity headings from live or completed
 * reasoning traces and in-flight streaming output so the UI can show a clean collapsed status line:
 *   (icon) "Designing physics loop" ⌄
 */
object ReasoningStatusParser {

    private val BOLD_HEADER_REGEX = Regex("""\*\*([^*\n]{3,72})\*\*""")
    private val MD_HEADER_REGEX = Regex("""(?m)^\s{0,3}#{1,4}\s+([^\n]{3,72})$""")
    private val TAG_HEADER_REGEX = Regex("""(?i)\[(?:status|step|activity)\s*:\s*([^\]\n]{3,64})\]""")
    private val NUMBERED_HEADER_REGEX = Regex("""(?m)^\s*\d{1,2}[.)]\s+\*{0,2}([A-Z][^.\n:]{2,56})(?:[:.\n]|\*{2})""")
    private val FENCE_OPEN_REGEX = Regex("""(?m)^\s*```([a-zA-Z0-9_-]*)""")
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
            // Prefer standalone bold headings (start of line or preceded by blank/newline/bullet)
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

        // Live streaming state analysis — keeps phase monotonic (THINKING -> BUILDING -> VERIFYING -> RESPONDING)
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

        // Pure reasoning phase (no content tokens yet)
        val liveHeading = headings.lastOrNull() ?: firstPhraseFallback(cleanTrace) ?: "Thinking"
        return ReasoningSummary(
            statusLabel = liveHeading,
            steps = headings,
            kind = ActivityKind.THINKING,
            hasExpandableTrace = hasTrace
        )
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
 *   (icon) "Status / custom activity"  ⌄
 *
 * Strictly collapsed by default during both streaming and finished turns.
 * Expands the full scrollable reasoning trace ONLY when tapped.
 */
@Composable
fun ReasoningStatusHeader(
    reasoningTrace: String,
    streamingContent: String = "",
    isStreaming: Boolean = false,
    messageKey: Any = "stream",
    modifier: Modifier = Modifier
) {
    val tokens = LocalAioVisualTokens.current
    val haptic = LocalHapticFeedback.current
    var expanded by remember(messageKey) { mutableStateOf(false) }

    val summary = remember(reasoningTrace, streamingContent, isStreaming) {
        ReasoningStatusParser.summarize(
            reasoningTrace = reasoningTrace,
            streamingContent = streamingContent,
            isStreaming = isStreaming
        )
    }

    if (!isStreaming && !summary.hasExpandableTrace) return

    val canExpand = summary.hasExpandableTrace
    val accent = when (summary.kind) {
        ActivityKind.THINKING -> tokens.glowPrimary
        ActivityKind.BUILDING -> tokens.highlightRim
        ActivityKind.VERIFYING -> Color(0xFF34D399)
        ActivityKind.RESPONDING -> tokens.glowSecondary
        ActivityKind.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val chipBg = if (expanded) {
        if (tokens.isDark) Color.White.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        if (tokens.isDark) Color.White.copy(alpha = 0.03f) else MaterialTheme.colorScheme.surfaceContainerLow
    }
    val chipBorder = if (isStreaming) {
        accent.copy(alpha = if (tokens.isDark) 0.34f else 0.28f)
    } else if (expanded) {
        tokens.glowPrimary.copy(alpha = 0.32f)
    } else {
        if (tokens.isDark) Color.White.copy(alpha = 0.09f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = chipBg,
            border = BorderStroke(1.dp, chipBorder),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .then(
                    if (canExpand) {
                        Modifier.clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            expanded = !expanded
                        }
                    } else {
                        Modifier
                    }
                )
                .testTag(if (isStreaming) "streaming_reasoning_toggle" else "reasoning_status_toggle")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActivityStatusIcon(
                    kind = summary.kind,
                    isStreaming = isStreaming,
                    accent = accent
                )

                AnimatedContent(
                    targetState = summary.statusLabel,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 3 })
                    },
                    label = "reasoning_status_label",
                    modifier = Modifier.weight(1f, fill = false)
                ) { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = if (isStreaming) FontWeight.Medium else FontWeight.Normal,
                            fontSize = 12.5.sp
                        ),
                        color = if (isStreaming) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (canExpand) {
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Collapse reasoning" else "Expand reasoning",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded && canExpand,
            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
        ) {
            Surface(
                color = if (tokens.isDark) Color(0xFF0B0F1A).copy(alpha = 0.90f) else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (tokens.isDark) Color.White.copy(alpha = 0.09f) else MaterialTheme.colorScheme.outlineVariant
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reasoning_trace_panel")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .heightIn(min = 24.dp, max = 220.dp)
                            .background(
                                color = tokens.glowPrimary.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(999.dp)
                            )
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (summary.steps.isNotEmpty()) {
                            Text(
                                text = summary.steps.joinToString("  ·  "),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = tokens.highlightRim.copy(alpha = if (tokens.isDark) 0.90f else 1f)
                            )
                        }
                        Text(
                            text = formatReasoningBody(reasoningTrace.trim(), MaterialTheme.colorScheme.onSurface),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityStatusIcon(
    kind: ActivityKind,
    isStreaming: Boolean,
    accent: Color
) {
    if (isStreaming) {
        val infinite = rememberInfiniteTransition(label = "activity_ring")
        val sweepAngle by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "activity_spin"
        )
        val pulse by infinite.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "activity_pulse"
        )
        Box(
            modifier = Modifier.size(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val stroke = 1.7.dp.toPx()
                val pad = stroke / 2f
                drawCircle(
                    color = accent.copy(alpha = 0.22f),
                    radius = (size.minDimension - stroke) / 2f,
                    style = Stroke(width = stroke)
                )
                drawArc(
                    color = accent.copy(alpha = 0.92f),
                    startAngle = sweepAngle,
                    sweepAngle = 115f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawCircle(
                    color = accent.copy(alpha = pulse),
                    radius = 2.1.dp.toPx()
                )
            }
        }
    } else {
        val icon = when (kind) {
            ActivityKind.BUILDING -> Icons.Outlined.Build
            ActivityKind.RESPONDING -> Icons.Outlined.AutoAwesome
            else -> Icons.Outlined.Psychology
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent.copy(alpha = 0.85f),
            modifier = Modifier.size(15.dp)
        )
    }
}

private fun formatReasoningBody(trace: String, headingColor: Color) = buildAnnotatedString {
    var idx = 0
    while (idx < trace.length) {
        if (trace.startsWith("**", idx)) {
            val end = trace.indexOf("**", idx + 2)
            if (end > idx + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = headingColor)) {
                    append(trace.substring(idx + 2, end))
                }
                idx = end + 2
                continue
            }
        }
        append(trace[idx])
        idx++
    }
}
