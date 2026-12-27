package com.example.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.example.ai.MilestoneStatus
import com.example.ai.RoadmapMilestone
import com.example.data.local.SyncCursorEntity
import com.example.engine.PlanPoint
import com.example.engine.PlanPointStatus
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
 * Calm build-stage progress card (`Plan · Design · Build · Check`, or `Revise` pill for
 * follow-up edits) with optional live milestone checklist and Proceed trigger — zero fake
 * percentages or stacked progress cards.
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
    syncCursor: SyncCursorEntity? = null,
    onProceedPlan: (() -> Unit)? = null,
    onRetryBlockedPoint: ((String) -> Unit)? = null,
    onSkipBlockedPoint: ((String) -> Unit)? = null,
    onEditPlanPoint: ((pointId: String, newTitle: String, newCheckHint: String?) -> Unit)? = null,
    onRevertPlanChange: (() -> Unit)? = null,
    onAskAboutBlockedPoint: ((PlanPoint) -> Unit)? = null
) {
    val activeCursor = syncCursor?.takeIf {
        it.activeBuildJobId.isNotBlank() && !it.activeBuildPhase.equals("IDLE", ignoreCase = true)
    }
    val verifyFailed = activeCursor?.activeBuildPhase.equals("VERIFY_FAILED", ignoreCase = true) ||
        (activeCursor?.issueCount ?: 0) > 0 ||
        (roadmapState?.focusingOnStep?.contains("Verify Failed", ignoreCase = true) == true)
    val cursorPhase = remember(activeCursor?.activeBuildPhase) {
        when (activeCursor?.activeBuildPhase?.uppercase()) {
            "SCOPE", "PLAN" -> AgenticPhase.PLAN
            "VISUALIZATION", "ROADMAP", "DESIGN" -> AgenticPhase.DESIGN
            "EXECUTION", "BUILDING", "BUILD" -> AgenticPhase.BUILD
            "VERIFICATION", "VERIFY_FAILED", "VERIFIED", "CHECK" -> AgenticPhase.CHECK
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
            isFinalizing || isVerifying -> AgenticPhase.CHECK
            progressPercent < 25 -> AgenticPhase.PLAN
            progressPercent < 50 -> AgenticPhase.DESIGN
            progressPercent < 85 -> AgenticPhase.BUILD
            else -> AgenticPhase.CHECK
        }
    }

    val isRevision = roadmapState?.isRevision == true
    val stageFractionTarget = when {
        isFinalizing && !verifyFailed -> 1f
        isRevision -> when (effectivePhase) {
            AgenticPhase.PLAN, AgenticPhase.DESIGN -> 0.34f
            AgenticPhase.BUILD -> 0.68f
            AgenticPhase.CHECK -> if (verifyFailed) 0.85f else 1f
        }
        else -> when (effectivePhase) {
            AgenticPhase.PLAN -> 0.25f
            AgenticPhase.DESIGN -> 0.50f
            AgenticPhase.BUILD -> 0.78f
            AgenticPhase.CHECK -> if (verifyFailed) 0.88f else 1f
        }
    }
    val animatedFraction by animateFloatAsState(
        targetValue = stageFractionTarget.coerceIn(0.08f, 1f),
        animationSpec = tween(durationMillis = 280, easing = LinearEasing),
        label = "roadmap_stage_fraction"
    )
    val animatorsEnabled = remember {
        runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }
    val pulseAlpha = if (animatorsEnabled && !isFinalizing) {
        val infinite = rememberInfiniteTransition(label = "draft_stage_pulse")
        val a by infinite.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "draft_dot_alpha"
        )
        a
    } else {
        1f
    }

    val hasWorkspaceRoadmap = roadmapState != null || activeCursor != null
    val focusStep = remember(roadmapState, activeCursor, draftTitle, effectivePhase, isFinalizing, isVerifying, resolvedCategory, hasWorkspaceRoadmap) {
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
                hasWorkspaceRoadmap -> "${effectivePhase.label} · ${resolvedCategory.label}"
                else -> "Writing ${resolvedCategory.label.lowercase()}"
            }
    }

    val stageStatusTag = when {
        verifyFailed -> "CHECK ISSUE"
        isFinalizing -> "READY"
        isVerifying -> "CHECKING"
        isRevision -> stringResource(R.string.revise_pill_label).uppercase()
        hasWorkspaceRoadmap -> effectivePhase.label.uppercase()
        else -> "WRITING"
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
                    text = if (isRevision) {
                        "${stringResource(R.string.revise_pill_label).uppercase()} · ${kindLabel.ifBlank { resolvedCategory.label }.uppercase()}"
                    } else {
                        kindLabel.ifBlank { resolvedCategory.label }.uppercase()
                    },
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    color = if (verifyFailed) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shape = RoundedCornerShape(2.dp)
                ) {
                    Text(
                        text = stageStatusTag,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        color = if (verifyFailed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .testTag("creation_draft_stage_pill")
                    )
                }
            }

            if (hasWorkspaceRoadmap) {
                if (isRevision) {
                    val reviseSteps = listOf(
                        "Read" to (effectivePhase.index > AgenticPhase.DESIGN.index),
                        "Patch" to (effectivePhase.index > AgenticPhase.BUILD.index),
                        "Check" to isFinalizing
                    )
                    val activeReviseIdx = when (effectivePhase) {
                        AgenticPhase.PLAN, AgenticPhase.DESIGN -> 0
                        AgenticPhase.BUILD -> 1
                        AgenticPhase.CHECK -> 2
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        reviseSteps.forEachIndexed { idx, (label, done) ->
                            val isCurrent = !isFinalizing && idx == activeReviseIdx
                            StageStepPill(
                                label = label,
                                isDone = done,
                                isCurrent = isCurrent,
                                pulseAlpha = pulseAlpha,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AgenticPhase.entries.forEach { phase ->
                            val isDone = isFinalizing || phase.index < effectivePhase.index
                            val isCurrent = !isFinalizing && phase.index == effectivePhase.index
                            StageStepPill(
                                label = phase.label,
                                isDone = isDone,
                                isCurrent = isCurrent,
                                pulseAlpha = pulseAlpha,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            val barFraction = if (hasWorkspaceRoadmap) {
                animatedFraction
            } else {
                (progressPercent.coerceIn(8, 100) / 100f)
            }
            LinearProgressIndicator(
                progress = { barFraction },
                color = if (verifyFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Square,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )

            var editingPoint by remember { mutableStateOf<PlanPoint?>(null) }
            editingPoint?.let { pt ->
                var draftTitle by remember(pt) { mutableStateOf(pt.title) }
                var draftCheck by remember(pt) { mutableStateOf(pt.checkHint) }
                AlertDialog(
                    onDismissRequest = { editingPoint = null },
                    title = { Text("Edit ${pt.id}", fontFamily = SpaceGroteskFamily) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = draftTitle,
                                onValueChange = { draftTitle = it },
                                label = { Text("Step title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("point_edit_title_input")
                            )
                            OutlinedTextField(
                                value = draftCheck,
                                onValueChange = { draftCheck = it },
                                label = { Text("Verification check") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("point_edit_check_input")
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val cleanTitle = draftTitle.trim()
                                if (cleanTitle.isNotBlank()) {
                                    onEditPlanPoint?.invoke(pt.id, cleanTitle, draftCheck.trim().ifBlank { null })
                                }
                                editingPoint = null
                            },
                            modifier = Modifier.testTag("point_edit_save_btn")
                        ) {
                            Text("Save")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { editingPoint = null }) {
                            Text("Cancel")
                        }
                    }
                )
            }

            val changeNotice = roadmapState?.recentChangeNotice
            if (!changeNotice.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("roadmap_plan_changed_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Plan changed: $changeNotice",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (roadmapState.canRevertPlanChange && onRevertPlanChange != null) {
                            TextButton(
                                onClick = onRevertPlanChange,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("roadmap_revert_plan_btn")
                            ) {
                                Text("Revert")
                            }
                        }
                    }
                }
            }

            val planPointsById = remember(roadmapState?.planPoints) {
                roadmapState?.planPoints.orEmpty().associateBy { it.id }
            }
            val realMilestones: List<RoadmapMilestone> = remember(roadmapState, isFinalizing) {
                val explicit = roadmapState?.milestones.orEmpty()
                if (explicit.isNotEmpty()) {
                    explicit
                } else {
                    val activeIdx = roadmapState?.activeStepIndex ?: 0
                    roadmapState?.steps.orEmpty().mapIndexed { idx, label ->
                        val status = when {
                            isFinalizing -> MilestoneStatus.COMPLETED
                            idx < activeIdx -> MilestoneStatus.COMPLETED
                            idx == activeIdx -> MilestoneStatus.IN_PROGRESS
                            else -> MilestoneStatus.PENDING
                        }
                        RoadmapMilestone(id = "P${idx + 1}", label = label, status = status)
                    }
                }
            }
            if (realMilestones.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("roadmap_milestones_list")
                ) {
                    realMilestones.take(10).forEach { milestone ->
                        val backingPoint = planPointsById[milestone.id]
                        val isVerifyingPoint = backingPoint?.status == PlanPointStatus.VERIFYING ||
                            (!isFinalizing && roadmapState?.verifyingPointId == milestone.id)
                        val isSkippedPoint = backingPoint?.status == PlanPointStatus.SKIPPED
                        val isBlockedPoint = backingPoint?.status == PlanPointStatus.BLOCKED ||
                            milestone.status == MilestoneStatus.FAILED
                        val stepDone = !isVerifyingPoint && !isSkippedPoint && milestone.status == MilestoneStatus.COMPLETED
                        val stepActive = !isVerifyingPoint && !isBlockedPoint && milestone.status == MilestoneStatus.IN_PROGRESS
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                when {
                                    isVerifyingPoint -> CircularProgressIndicator(
                                        strokeWidth = 1.8.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp).testTag("point_verifying_${milestone.id}")
                                    )
                                    isSkippedPoint -> Text(
                                        text = "–",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    stepDone -> Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Done",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    isBlockedPoint -> Icon(
                                        imageVector = Icons.Outlined.ErrorOutline,
                                        contentDescription = "Blocked",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    stepActive -> Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .alpha(pulseAlpha)
                                            .clip(RoundedCornerShape(1.5.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    else -> Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(MaterialTheme.colorScheme.outlineVariant)
                                    )
                                }
                                Text(
                                    text = milestone.label,
                                    fontFamily = SpaceGroteskFamily,
                                    fontSize = 12.sp,
                                    fontWeight = if (stepActive || isVerifyingPoint) FontWeight.SemiBold else FontWeight.Normal,
                                    color = when {
                                        isBlockedPoint -> MaterialTheme.colorScheme.error
                                        isVerifyingPoint || stepActive -> MaterialTheme.colorScheme.onSurface
                                        isSkippedPoint -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                        stepDone -> MaterialTheme.colorScheme.onSurfaceVariant
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isVerifyingPoint) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(2.dp)
                                    ) {
                                        Text(
                                            text = "Verifying",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (backingPoint != null && onEditPlanPoint != null && !isFinalizing) {
                                    IconButton(
                                        onClick = { editingPoint = backingPoint },
                                        modifier = Modifier.size(48.dp).testTag("point_edit_btn_${backingPoint.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "Edit ${backingPoint.id}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            if (isBlockedPoint && backingPoint != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.32f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp).testTag("point_blocked_card_${backingPoint.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (backingPoint.reason.isNotBlank()) {
                                            Text(
                                                text = backingPoint.reason,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (onRetryBlockedPoint != null) {
                                                OutlinedButton(
                                                    onClick = { onRetryBlockedPoint(backingPoint.id) },
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("point_retry_${backingPoint.id}")
                                                ) {
                                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Retry", fontSize = 11.sp)
                                                }
                                            }
                                            if (onSkipBlockedPoint != null) {
                                                TextButton(
                                                    onClick = { onSkipBlockedPoint(backingPoint.id) },
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("point_skip_${backingPoint.id}")
                                                ) {
                                                    Text("Skip", fontSize = 11.sp)
                                                }
                                            }
                                            if (onEditPlanPoint != null) {
                                                TextButton(
                                                    onClick = { editingPoint = backingPoint },
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("point_blocked_edit_${backingPoint.id}")
                                                ) {
                                                    Text("Edit", fontSize = 11.sp)
                                                }
                                            }
                                            if (onAskAboutBlockedPoint != null) {
                                                TextButton(
                                                    onClick = { onAskAboutBlockedPoint(backingPoint) },
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("point_ask_${backingPoint.id}")
                                                ) {
                                                    Text("Ask Me", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (hasWorkspaceRoadmap) {
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hasWorkspaceRoadmap) {
                        stringResource(R.string.roadmap_focusing_prefix, focusStep)
                    } else {
                        focusStep
                    },
                    fontFamily = if (hasWorkspaceRoadmap) JetBrainsMonoFamily else SpaceGroteskFamily,
                    fontSize = if (hasWorkspaceRoadmap) 11.5.sp else 12.5.sp,
                    lineHeight = 16.sp,
                    color = if (hasWorkspaceRoadmap) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("roadmap_focusing_label")
                )

                if (roadmapState?.awaitingProceed == true && onProceedPlan != null) {
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = onProceedPlan,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("roadmap_proceed_btn")
                    ) {
                        Text(stringResource(R.string.roadmap_proceed_cta))
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StageStepPill(
    label: String,
    isDone: Boolean,
    isCurrent: Boolean,
    pulseAlpha: Float,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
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
                    .size(6.dp)
                    .alpha(pulseAlpha)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            else -> Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }
        Text(
            text = label,
            fontFamily = SpaceGroteskFamily,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 11.sp,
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
