package com.example.ui.components

import android.animation.ValueAnimator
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.AudioPlaybackState
import com.example.engine.CreationProject
import com.example.engine.TurnActivityVerb
import com.example.engine.TurnSegment
import kotlin.math.PI
import kotlin.math.sin

/**
 * Playful 3-dot jumping indicator (game-like staggered bounce) signifying active work.
 * Automatically renders calm static dots when system animations are disabled.
 */
@Composable
fun JumpingDotsIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    dotSize: Dp = 4.5.dp,
    spacing: Dp = 3.5.dp,
    bounceHeightPx: Float = 9f
) {
    val animationsEnabled = remember {
        runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }
    if (!animationsEnabled) {
        Row(
            modifier = modifier.testTag("jumping_dots_indicator"),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(dotSize)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(color.copy(alpha = 0.72f))
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "aio_jumping_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 920, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aio_jumping_dots_phase"
    )

    Row(
        modifier = modifier
            .height((dotSize.value + 6f).dp)
            .testTag("jumping_dots_indicator"),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until 3) {
            val offset = (phase + i * 0.22f) % 1f
            val wave = sin(offset * 2f * PI).toFloat().coerceAtLeast(0f)
            val ty = -wave * bounceHeightPx
            val scale = 0.85f + wave * 0.30f
            val alpha = 0.45f + wave * 0.55f
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        translationY = ty
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(color)
            )
        }
    }
}

/**
 * Compact Claude-style inline activity row:
 * - Collapsed: `>` chevron + expressive verb/label (e.g., Thinking / Searching / Pivoting / Imagining / Computing)
 *   + 3 jumping dots while active.
 * - Expanded on tap: shows completed step history + what is currently happening right now.
 */
@Composable
fun InlineActivitySegmentRow(
    segment: TurnSegment.Activity,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    var expanded by remember(segment.id) { mutableStateOf(initiallyExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "activity_chevron_${segment.id}"
    )

    val labelText = remember(segment.label, segment.verb, segment.isActive, segment.steps.size) {
        val raw = segment.label.trim()
        when {
            raw.isNotBlank() -> raw
            segment.isActive -> segment.verb.active
            else -> segment.verb.past
        }
    }

    val accentColor = when {
        segment.isFailed -> MaterialTheme.colorScheme.error
        segment.isActive -> MaterialTheme.colorScheme.primary
        segment.verb == TurnActivityVerb.PIVOTING -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val hasExpandableDetails = segment.summary.isNotBlank() || segment.steps.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("activity_segment_${segment.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = hasExpandableDetails) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    expanded = !expanded
                }
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .testTag("activity_segment_row_${segment.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = if (expanded) "Collapse activity" else "Expand activity",
                tint = accentColor.copy(alpha = 0.85f),
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = chevronRotation }
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (segment.isActive) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 13.sp
                ),
                color = if (segment.isActive) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (segment.isActive) {
                JumpingDotsIndicator(
                    color = accentColor,
                    dotSize = 4.dp,
                    spacing = 3.dp,
                    bounceHeightPx = 7f,
                    modifier = Modifier.padding(start = 2.dp)
                )
            } else if (segment.isFailed) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = "Step had an issue",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp)
                )
            } else if (segment.elapsedSec != null && segment.elapsedSec > 0) {
                Text(
                    text = "${segment.elapsedSec}s",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            if (!segment.isActive && segment.verb.name != "THINKING" && !labelText.equals(segment.verb.past, ignoreCase = true) && !labelText.equals(segment.verb.active, ignoreCase = true)) {
                Surface(
                    shape = RoundedCornerShape(2.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = segment.verb.past,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded && hasExpandableDetails,
            enter = expandVertically(tween(110)) + fadeIn(tween(90)),
            exit = shrinkVertically(tween(95)) + fadeOut(tween(80))
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, bottom = 6.dp)
                    .testTag("activity_segment_detail_${segment.id}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (segment.steps.isNotEmpty()) {
                        segment.steps.forEach { step ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .width(18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when (step.status) {
                                        "active" -> JumpingDotsIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            dotSize = 3.2.dp,
                                            spacing = 2.dp,
                                            bounceHeightPx = 5f
                                        )
                                        "failed" -> Icon(
                                            imageVector = Icons.Outlined.ErrorOutline,
                                            contentDescription = "Failed",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        else -> Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Completed",
                                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(
                                        text = step.label,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (step.status == "active") FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (step.detail.isNotBlank() && step.detail != step.label) {
                                        Text(
                                            text = step.detail,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    } else if (segment.summary.isNotBlank()) {
                        Text(
                            text = segment.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Renders interleaved chronological segments:
 * `>` Activity -> Prose -> `>` Tool Activity -> Prose -> `>` Activity -> Artifact Card.
 */
@Composable
fun InterleavedTurnContent(
    segments: List<TurnSegment>,
    isStreaming: Boolean,
    foldLongReplies: Boolean,
    starredCreationIds: Set<String>,
    onToggleStarCreation: (contentHash: String, title: String, rawSource: String) -> Unit,
    onOpenArkInStudio: (CreationProject) -> Unit,
    onOpenDuskFile: (projectId: String, relativePath: String) -> Unit,
    onSendFollowUp: (String) -> Unit,
    hideInlineDeviceActionCards: Boolean,
    audioPlaybackState: AudioPlaybackState,
    onTogglePlayAudio: (String) -> Unit,
    onSeekAudio: (Int) -> Unit,
    suppressStreamingDraftCard: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        segments.forEachIndexed { idx, seg ->
            val isLast = idx == segments.lastIndex
            when (seg) {
                is TurnSegment.Activity -> {
                    InlineActivitySegmentRow(
                        segment = seg,
                        initiallyExpanded = false
                    )
                }
                is TurnSegment.Prose -> {
                    val display = remember(seg.text, isStreaming, isLast) {
                        val stripped = com.example.ai.PromptInjectionBuilder.stripPlanBlocks(seg.text)
                        if (isStreaming && isLast) {
                            com.example.gemini.protocol.GeminiTextSanitizer.sanitizeStreamingText(stripped)
                        } else {
                            com.example.gemini.protocol.GeminiTextSanitizer.sanitizeFinalText(stripped)
                        }
                    }
                    if (display.isNotBlank()) {
                        MarkdownMessageContent(
                            markdown = display,
                            isStreaming = isStreaming && isLast,
                            foldLongReplies = foldLongReplies && isLast,
                            suppressStreamingDraftCard = suppressStreamingDraftCard && isLast,
                            starredCreationIds = starredCreationIds,
                            onToggleStarCreation = onToggleStarCreation,
                            onOpenArkInStudio = onOpenArkInStudio,
                            onOpenDuskFile = onOpenDuskFile,
                            onSendFollowUp = onSendFollowUp,
                            hideInlineDeviceActionCards = hideInlineDeviceActionCards,
                            audioPlaybackState = audioPlaybackState,
                            onTogglePlayAudio = onTogglePlayAudio,
                            onSeekAudio = onSeekAudio
                        )
                    }
                }
            }
        }
    }
}
