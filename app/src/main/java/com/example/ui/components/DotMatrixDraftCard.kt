package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.AgenticPhase
import com.example.ai.AgenticRoadmapState
import com.example.data.local.SyncCursorEntity
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class StreamingDraftInfo(
    val title: String,
    val kindLabel: String,
    val progressPercent: Int,
    val isFinalizing: Boolean = false,
    val isVerifying: Boolean = false,
    val category: ArtifactCategory = ArtifactCategory.GENERAL_AIO,
    val lifecycleState: ThumbnailLifecycleState = ThumbnailLifecycleState.CLASSIFYING
)

private val TITLE_JSON_REGEX = Regex(""""title"\s*:\s*"([^"]+)"""")
private val KIND_JSON_REGEX = Regex(""""kind"\s*:\s*"([^"]+)"""")

private val INLINE_AIO_TITLE_REGEX = Regex(
    """(?:^|\s)@title[ \t]+(.+?)(?=\s+@(?:kind|subtitle|base|use|theme|palette|font|orientation)\b|\s*<|\r|\n|$)""",
    RegexOption.IGNORE_CASE
)
private val INLINE_AIO_KIND_REGEX = Regex("""(?:^|\s)@kind[ \t]+(\S+)""", RegexOption.IGNORE_CASE)

fun estimateDraftProgressPercent(bodyLength: Int): Int {
    if (bodyLength <= 0) return 12
    val scaled = 12 + (sqrt(bodyLength.toFloat()) * 2.15f).roundToInt()
    return scaled.coerceIn(12, 99)
}

fun detectStreamingDraftInfo(lang: String, partialBody: String): StreamingDraftInfo? {
    val cleanLang = lang.lowercase().trim()
    val linesCount = partialBody.lines().size
    val isActionFence = cleanLang in setOf("aio-action", "action", "tool", "device-action", "aio-widget", "widget")
    if (isActionFence) return null
    val trimmedHead = partialBody.trimStart().take(360)
    val looksLikeWebOrAio = trimmedHead.contains("<!doctype", ignoreCase = true) ||
        trimmedHead.contains("<html", ignoreCase = true) ||
        trimmedHead.contains("@title", ignoreCase = true) ||
        trimmedHead.contains("@kind", ignoreCase = true) ||
        trimmedHead.contains("<svg", ignoreCase = true)
    val isArkOrWeb = cleanLang in setOf("aio-ark", "aio", "ark", "html", "svg", "htm") || looksLikeWebOrAio
    val isSubstantialCode = linesCount >= 3 && cleanLang != "json"
    if (!isArkOrWeb && !isSubstantialCode) return null

    val title = TITLE_JSON_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        .ifBlank { INLINE_AIO_TITLE_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank { Regex("(?m)^title:[ \\t]*(.+)$", RegexOption.IGNORE_CASE).find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank { Regex("<title>([^<\\n]{1,42})</title>", RegexOption.IGNORE_CASE).find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank {
            when (cleanLang) {
                "aio-ark", "aio" -> ""
                "html", "htm" -> "Interactive Draft"
                "svg" -> "Vector Graphic"
                else -> "${cleanLang.uppercase().ifBlank { "Code" }} Draft"
            }
        }
    val rawKind = KIND_JSON_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        .ifBlank { INLINE_AIO_KIND_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank { Regex("(?m)^kind:[ \\t]*(\\S+)", RegexOption.IGNORE_CASE).find(partialBody)?.groupValues?.getOrNull(1).orEmpty() }

    val resolvedArk = com.example.engine.AioCreationCatalog.resolve(rawKind)
    val classified = ArtifactClassifier.classify(
        title = title,
        rawKind = rawKind,
        arkCategory = resolvedArk,
        fileNameOrExt = cleanLang,
        partialSource = partialBody
    )
    val pct = estimateDraftProgressPercent(partialBody.length)
    val lifecycle = when {
        classified.category == ArtifactCategory.GENERAL_AIO && partialBody.length < 180 -> ThumbnailLifecycleState.GENERAL
        classified.category == ArtifactCategory.GENERAL_AIO -> ThumbnailLifecycleState.CLASSIFYING
        pct < 40 -> ThumbnailLifecycleState.CATEGORY_ASSIGNED
        else -> ThumbnailLifecycleState.PROVISIONAL
    }

    val kindLabel = if (classified.category != ArtifactCategory.GENERAL_AIO) {
        classified.category.badge
    } else if (cleanLang == "aio-ark" || cleanLang == "aio") {
        "AIO"
    } else {
        cleanLang.uppercase().ifBlank { "DRAFT" }
    }

    return StreamingDraftInfo(
        title = title,
        kindLabel = kindLabel,
        progressPercent = pct,
        category = classified.category,
        lifecycleState = lifecycle
    )
}

/**
 * Compact 5-phase agentic roadmap & build progress card (`Scope` → `Visualization` →
 * `Roadmap` → `Execution` → `Verification`) with a clean `0–100%` bar and active step focus.
 */
@Composable
fun DotMatrixDraftCard(
    progressPercent: Int,
    draftTitle: String = "Making your creation",
    kindLabel: String = "DRAFT",
    isFinalizing: Boolean = false,
    isVerifying: Boolean = false,
    modifier: Modifier = Modifier,
    categoryHint: ArtifactCategory? = null,
    lifecycleHint: ThumbnailLifecycleState? = null,
    roadmapState: AgenticRoadmapState? = null,
    syncCursor: SyncCursorEntity? = null
) {
    val activeCursor = syncCursor?.takeIf {
        it.activeBuildJobId.isNotBlank() && !it.activeBuildPhase.equals("IDLE", ignoreCase = true)
    }
    val verifyFailed = activeCursor?.activeBuildPhase.equals("VERIFY_FAILED", ignoreCase = true) ||
        (activeCursor?.issueCount ?: 0) > 0 ||
        (roadmapState?.focusingOnStep?.contains("Verify Failed", ignoreCase = true) == true)
    val cursorPhase = remember(activeCursor?.activeBuildPhase) {
        when (activeCursor?.activeBuildPhase?.uppercase()) {
            "SCOPE" -> AgenticPhase.SCOPE
            "VISUALIZATION" -> AgenticPhase.VISUALIZATION
            "ROADMAP" -> AgenticPhase.ROADMAP
            "EXECUTION", "BUILDING" -> AgenticPhase.EXECUTION
            "VERIFICATION", "VERIFY_FAILED", "VERIFIED" -> AgenticPhase.VERIFICATION
            else -> null
        }
    }
    val resolvedCategory = remember(categoryHint, kindLabel, draftTitle) {
        categoryHint ?: ArtifactClassifier.classify(title = draftTitle, rawKind = kindLabel).category
    }
    val effectivePhase = remember(roadmapState, cursorPhase, isFinalizing, isVerifying, progressPercent, activeCursor) {
        when {
            roadmapState != null -> roadmapState.phase
            cursorPhase != null -> cursorPhase
            isFinalizing || isVerifying -> AgenticPhase.VERIFICATION
            progressPercent < 22 -> AgenticPhase.SCOPE
            progressPercent < 42 -> AgenticPhase.VISUALIZATION
            progressPercent < 60 -> AgenticPhase.ROADMAP
            else -> AgenticPhase.EXECUTION
        }
    }
    val rawPct = roadmapState?.progressPercent
        ?: activeCursor?.progressPercent?.takeIf { it > 0 }
        ?: progressPercent
    val effectivePct = if (isFinalizing && !verifyFailed && effectivePhase == AgenticPhase.VERIFICATION) {
        100
    } else if (verifyFailed) {
        rawPct.coerceIn(2, 95)
    } else {
        rawPct.coerceIn(2, 99)
    }
    val animatedFraction by animateFloatAsState(
        targetValue = (effectivePct / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 280, easing = LinearEasing),
        label = "roadmap_progress_fraction"
    )
    val focusStep = remember(roadmapState, activeCursor, draftTitle, effectivePhase, isFinalizing, isVerifying, resolvedCategory) {
        roadmapState?.focusingOnStep?.trim()?.takeIf { it.isNotBlank() }
            ?: activeCursor?.focusingOn?.trim()?.takeIf { it.isNotBlank() }
            ?: draftTitle.trim().takeIf {
                it.isNotBlank() &&
                    !it.equals("Making your creation", ignoreCase = true) &&
                    !it.startsWith("Drafting ", ignoreCase = true)
            }
            ?: when {
                isFinalizing -> "Finalizing package & runtime"
                isVerifying -> "Inspecting DOM & runtime checks"
                else -> "${effectivePhase.label} · ${resolvedCategory.label}"
            }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .testTag("creation_draft_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = kindLabel.ifBlank { resolvedCategory.label }.uppercase(),
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = "$effectivePct%",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("creation_draft_progress_pill")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AgenticPhase.entries.forEach { phase ->
                    val isDone = isFinalizing || phase.index < effectivePhase.index
                    val isCurrent = !isFinalizing && phase.index == effectivePhase.index
                    val shortPhaseName = when (phase) {
                        AgenticPhase.SCOPE -> "Scope"
                        AgenticPhase.VISUALIZATION -> "Visual"
                        AgenticPhase.ROADMAP -> "Roadmap"
                        AgenticPhase.EXECUTION -> "Build"
                        AgenticPhase.VERIFICATION -> "Verify"
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when {
                            isDone -> Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(11.dp)
                            )
                            isCurrent -> Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            else -> Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                        Text(
                            text = shortPhaseName,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            color = when {
                                isCurrent -> MaterialTheme.colorScheme.primary
                                isDone -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            }
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { animatedFraction },
                color = MaterialTheme.colorScheme.onSurface,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
            )

            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            Text(
                text = stringResource(R.string.roadmap_focusing_prefix, focusStep),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("roadmap_focusing_label")
            )
        }
    }
}
