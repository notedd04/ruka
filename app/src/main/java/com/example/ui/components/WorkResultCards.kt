package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.EditorialGreenDark
import com.example.ui.theme.EditorialGreenLight
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import java.io.File

enum class WorkOutcomeStatus(val label: String) {
    RUNNING("Running"),
    PASSED("Passed"),
    FAILED("Failed"),
    STOPPED("Stopped")
}

data class WorkStepUi(
    val id: String,
    val title: String,
    val category: String = "Reading", // Reading, Writing, Running a check, Searching, Fetching
    val durationMs: Long = 0L,
    val ok: Boolean = true,
    val inputSummary: String = "",
    val outputPreview: String = "",
    val planStepLabel: String = "",
    val attemptCount: Int = 1,
    val attempts: List<WorkStepAttemptUi> = emptyList(),
    val repeatedSameFailure: Boolean = false
)

data class WorkStepAttemptUi(
    val attemptNumber: Int,
    val ok: Boolean,
    val durationMs: Long,
    val output: String
)

data class WorkFileChangeUi(
    val path: String,
    val addedLines: Int,
    val removedLines: Int,
    val diffPreview: String = "",
    val canUndo: Boolean = true
)

data class WorkCheckFindingUi(
    val file: String,
    val line: Int,
    val message: String,
    val severity: String = "ERROR"
)

data class PreviewCardUi(
    val creationId: String,
    val title: String,
    val thumbnailPath: String? = null,
    val filePath: String = "",
    val isUnfinished: Boolean = false,
    val unfinishedReason: String = ""
)

enum class RateLimitAskAction {
    SWITCH_MODEL,
    SWITCH_ACCOUNT,
    WAIT_FOR_RESET,
    DISMISS
}

data class RateLimitAskPromptUi(
    val limitedModelLabel: String,
    val fallbackModelLabel: String?,
    val nextHealthyAccountLabel: String?,
    val resetTimeFormatted: String?,
    val accountLabel: String,
    val nextAccountId: String? = null,
    val nextModelId: String? = null
)

data class EmptyReplyPromptUi(
    val messageId: String,
    val userPrompt: String,
    val modelLabel: String,
    val attemptCount: Int = 2,
    val canContinueOnSite: Boolean = true
)

@Composable
fun SlimBuildProgressStrip(
    currentStepIndex: Int,
    totalSteps: Int,
    stepLabel: String,
    onOpenSummary: () -> Unit,
    onStop: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenSummary)
            .testTag("slim_build_progress_strip")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Build,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (totalSteps > 0) {
                        "Step ${currentStepIndex.coerceAtLeast(1)} of $totalSteps · $stepLabel"
                    } else {
                        stepLabel
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (onStop != null) {
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("slim_build_stop_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Stop,
                            contentDescription = "Stop build",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = "Open work summary",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (totalSteps > 0) {
                LinearProgressIndicator(
                    progress = { (currentStepIndex.toFloat() / totalSteps.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }
        }
    }
}

@Composable
fun CollapsedWorkCard(
    elapsedSeconds: Int,
    filesChangedCount: Int,
    stepsCount: Int,
    status: WorkOutcomeStatus,
    onOpenSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalAioVisualTokens.current.isDark
    val statusColor = when (status) {
        WorkOutcomeStatus.PASSED -> if (isDark) EditorialGreenDark else EditorialGreenLight
        WorkOutcomeStatus.FAILED -> MaterialTheme.colorScheme.error
        WorkOutcomeStatus.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
        WorkOutcomeStatus.RUNNING -> MaterialTheme.colorScheme.primary
    }
    val summaryParts = buildList {
        add(if (elapsedSeconds > 0) "Worked ${elapsedSeconds} s" else "Worked")
        if (filesChangedCount > 0) {
            add("Changed $filesChangedCount ${if (filesChangedCount == 1) "file" else "files"}")
        } else if (stepsCount > 0) {
            add("$stepsCount ${if (stepsCount == 1) "step" else "steps"}")
        }
        when (status) {
            WorkOutcomeStatus.PASSED -> add("Checks passed")
            WorkOutcomeStatus.FAILED -> add("Checks failed")
            WorkOutcomeStatus.STOPPED -> add("Stopped")
            WorkOutcomeStatus.RUNNING -> add("Working")
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenSummary)
            .testTag("collapsed_work_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = when (status) {
                    WorkOutcomeStatus.PASSED -> Icons.Outlined.CheckCircle
                    WorkOutcomeStatus.FAILED -> Icons.Outlined.ErrorOutline
                    else -> Icons.Outlined.Build
                },
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = summaryParts.joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Open work summary",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun PreviewArtifactCard(
    title: String,
    thumbnailPath: String?,
    isUnfinished: Boolean = false,
    unfinishedReason: String = "",
    onOpenPreview: () -> Unit,
    onFullScreen: () -> Unit,
    onExportOrShare: () -> Unit,
    onFixInChat: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isUnfinished) MaterialTheme.colorScheme.error.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("preview_artifact_card")
    ) {
        Column {
            if (!thumbnailPath.isNullOrBlank() && File(thumbnailPath).exists()) {
                AsyncImage(
                    model = File(thumbnailPath),
                    contentDescription = "$title preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clickable(onClick = onOpenPreview)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title.ifBlank { "Creation preview" },
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = SpaceGroteskFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isUnfinished) {
                        AioStatusBadge(text = "Needs fix", tone = AioBadgeTone.DANGER)
                    } else {
                        AioStatusBadge(text = "Ready", tone = AioBadgeTone.POSITIVE)
                    }
                }
                if (isUnfinished) {
                    Text(
                        text = unfinishedReason.ifBlank { "This preview looks unfinished." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    if (onFixInChat != null) {
                        AioPrimaryButton(
                            text = "Fix in chat",
                            onClick = onFixInChat,
                            icon = Icons.Outlined.Build,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("preview_fix_in_chat_btn")
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AioPrimaryButton(
                            text = "Open preview",
                            onClick = onOpenPreview,
                            icon = Icons.Outlined.PlayArrow,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("preview_open_btn")
                        )
                        IconButton(
                            onClick = onFullScreen,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("preview_fullscreen_btn")
                        ) {
                            Icon(Icons.Outlined.Fullscreen, contentDescription = "Full screen")
                        }
                        IconButton(
                            onClick = onExportOrShare,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("preview_share_btn")
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = "Export or share")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilesChangedCard(
    files: List<WorkFileChangeUi>,
    onOpenInDusk: (String) -> Unit,
    onUndoFile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (files.isEmpty()) return
    AioSettingsGroup(
        title = "Files changed (${files.size})",
        modifier = modifier.testTag("files_changed_card")
    ) {
        files.forEachIndexed { idx, file ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable { onOpenInDusk(file.path) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = file.path,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "+${file.addedLines} -${file.removedLines}",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = { onOpenInDusk(file.path) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Open")
                }
                if (file.canUndo) {
                    IconButton(
                        onClick = { onUndoFile(file.path) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = "Undo ${file.path}"
                        )
                    }
                }
            }
            if (idx < files.lastIndex) AioGroupDivider()
        }
    }
}

@Composable
fun ChecksResultCard(
    passed: Boolean,
    findings: List<WorkCheckFindingUi>,
    onOpenDuskLine: (file: String, line: Int) -> Unit,
    onFixInChat: (WorkCheckFindingUi) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalAioVisualTokens.current.isDark
    val passColor = if (isDark) EditorialGreenDark else EditorialGreenLight
    AioSettingsGroup(
        title = "Check results",
        modifier = modifier.testTag("checks_result_card")
    ) {
        if (passed && findings.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = passColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Passed",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = passColor
                )
            }
        } else {
            val shownFindings = findings.ifEmpty {
                listOf(
                    WorkCheckFindingUi(
                        file = "",
                        line = 0,
                        message = "A check failed without reporting a specific finding (checker bug).",
                        severity = "ERROR"
                    )
                )
            }
            shownFindings.forEachIndexed { idx, f ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = f.file.isNotBlank()) {
                            onOpenDuskLine(f.file, f.line.coerceAtLeast(1))
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (f.file.isNotBlank()) {
                        Text(
                            text = if (f.line > 0) "${f.file}:${f.line}" else f.file,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        text = f.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { onFixInChat(f) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Fix in chat")
                        }
                    }
                }
                if (idx < shownFindings.lastIndex) AioGroupDivider()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NextStepChipsRow(
    chips: List<String>,
    onSelectChip: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (chips.isEmpty()) return
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("next_step_chips_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        chips.take(3).forEachIndexed { idx, chip ->
            Surface(
                onClick = { onSelectChip(chip) },
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("next_step_chip_$idx")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = chip,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun FailureActionCard(
    cause: String,
    attemptsCount: Int = 1,
    onFix: (() -> Unit)? = null,
    onRetryDifferently: (() -> Unit)? = null,
    onAskMe: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("failure_action_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (attemptsCount > 1) "Action paused after $attemptsCount tries" else "Action could not finish",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = cause,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onFix != null) {
                    AioPrimaryButton(
                        text = "Fix manually",
                        onClick = onFix,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (onRetryDifferently != null) {
                    AioSecondaryButton(
                        text = "Retry",
                        onClick = onRetryDifferently,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (onAskMe != null) {
                    AioSecondaryButton(
                        text = "Ask me",
                        onClick = onAskMe,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun SingleApprovalCard(
    actionSentence: String,
    onApprove: () -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("single_approval_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = actionSentence,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AioPrimaryButton(
                    text = "Approve",
                    onClick = onApprove,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("single_approval_approve_btn")
                )
                AioSecondaryButton(
                    text = "Not now",
                    onClick = onNotNow,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("single_approval_not_now_btn")
                )
            }
        }
    }
}

@Composable
fun PinnedPlanCard(
    planMarkdown: String,
    isBuildStarted: Boolean,
    isPlanReadyForApproval: Boolean,
    onProceed: () -> Unit,
    onRevisePlan: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember(isBuildStarted) { mutableStateOf(!isBuildStarted) }
    var showReviseField by remember { mutableStateOf(false) }
    var reviseDraft by remember { mutableStateOf("") }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("pinned_plan_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(2.dp),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isBuildStarted) Icons.Outlined.CheckCircle else Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isBuildStarted) "Implementation Plan" else "Proposed Plan",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isBuildStarted -> "Active · Tap to ${if (expanded) "collapse" else "view"}"
                            isPlanReadyForApproval -> "Ready for review · Tap to ${if (expanded) "collapse" else "review"}"
                            else -> "Draft · Tap to ${if (expanded) "collapse" else "review"}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse plan" else "Expand plan",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
                    MarkdownMessageContent(
                        markdown = planMarkdown,
                        isStreaming = false,
                        foldLongReplies = true
                    )
                }
                if (isPlanReadyForApproval && !isBuildStarted) {
                    if (showReviseField) {
                        OutlinedTextField(
                            value = reviseDraft,
                            onValueChange = { reviseDraft = it },
                            label = { Text("What should change in this plan?") },
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showReviseField) {
                            TextButton(
                                onClick = {
                                    showReviseField = false
                                    reviseDraft = ""
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Cancel")
                            }
                            Spacer(Modifier.weight(1f))
                            AioPrimaryButton(
                                text = "Send revision",
                                onClick = {
                                    if (reviseDraft.isNotBlank()) {
                                        onRevisePlan(reviseDraft.trim())
                                        showReviseField = false
                                        reviseDraft = ""
                                    }
                                },
                                enabled = reviseDraft.isNotBlank(),
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        } else {
                            AioSecondaryButton(
                                text = "Revise",
                                onClick = { showReviseField = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                            AioPrimaryButton(
                                text = "Proceed",
                                onClick = onProceed,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("plan_proceed_btn")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyReplyCard(
    promptUi: EmptyReplyPromptUi,
    onRetry: () -> Unit,
    onPickOtherModel: () -> Unit,
    onContinueOnSite: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("empty_reply_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "No answer came back",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "${promptUi.modelLabel} finished without returning text or media. You can retry or choose another model.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AioPrimaryButton(
                    text = "Retry",
                    onClick = onRetry,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("empty_reply_retry_btn")
                )
                AioSecondaryButton(
                    text = "Try another model",
                    onClick = onPickOtherModel,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("empty_reply_pick_model_btn")
                )
            }
            if (promptUi.canContinueOnSite && onContinueOnSite != null) {
                TextButton(
                    onClick = onContinueOnSite,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("empty_reply_continue_site_btn")
                ) {
                    Text("Continue on Gemini site")
                }
            }
        }
    }
}

@Composable
fun RateLimitAskDialog(
    promptUi: RateLimitAskPromptUi,
    onAction: (RateLimitAskAction) -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${promptUi.limitedModelLabel} reached its limit",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val detail = buildString {
                    append("Usage limit reached for account ${promptUi.accountLabel}.")
                    if (!promptUi.resetTimeFormatted.isNullOrBlank()) {
                        append(" Resets at ${promptUi.resetTimeFormatted}.")
                    }
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "What would you like to do?",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!promptUi.fallbackModelLabel.isNullOrBlank()) {
                    AioPrimaryButton(
                        text = "Continue with ${promptUi.fallbackModelLabel}",
                        onClick = { onAction(RateLimitAskAction.SWITCH_MODEL) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rate_limit_action_model")
                    )
                }
                if (!promptUi.nextHealthyAccountLabel.isNullOrBlank()) {
                    AioSecondaryButton(
                        text = "Switch to ${promptUi.nextHealthyAccountLabel}",
                        onClick = { onAction(RateLimitAskAction.SWITCH_ACCOUNT) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rate_limit_action_account")
                    )
                }
                if (!promptUi.resetTimeFormatted.isNullOrBlank()) {
                    AioSecondaryButton(
                        text = "Wait until ${promptUi.resetTimeFormatted}",
                        onClick = { onAction(RateLimitAskAction.WAIT_FOR_RESET) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rate_limit_action_wait")
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("rate_limit_action_dismiss")
            ) {
                Text("Dismiss")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TurnCheckpointActionBar(
    checkpoint: com.example.engine.TurnCheckpointSummary,
    onRollbackTurn: () -> Unit,
    onPolish: () -> Unit,
    onRebuildClean: () -> Unit,
    modifier: Modifier = Modifier,
    canUndo: Boolean = checkpoint.canRollback,
    showPolish: Boolean = true,
    showRebuild: Boolean = true
) {
    val statusTone = when (checkpoint.verifyStatus) {
        com.example.engine.CheckpointVerifyStatus.PASSED -> AioBadgeTone.POSITIVE
        com.example.engine.CheckpointVerifyStatus.FAILED -> AioBadgeTone.DANGER
        com.example.engine.CheckpointVerifyStatus.ROLLED_BACK -> AioBadgeTone.NEUTRAL
        com.example.engine.CheckpointVerifyStatus.PENDING -> AioBadgeTone.INFO
    }
    val statusLabel = when (checkpoint.verifyStatus) {
        com.example.engine.CheckpointVerifyStatus.PASSED -> "VERIFIED"
        com.example.engine.CheckpointVerifyStatus.FAILED -> "CHECK FAILED"
        com.example.engine.CheckpointVerifyStatus.ROLLED_BACK -> "RESTORED"
        com.example.engine.CheckpointVerifyStatus.PENDING -> "CHECKPOINT"
    }
    val borderColor = if (checkpoint.verifyStatus == com.example.engine.CheckpointVerifyStatus.FAILED) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("turn_checkpoint_action_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AioStatusBadge(text = statusLabel, tone = statusTone)
                val filesCount = checkpoint.modifiedFiles.size
                val meta = buildString {
                    if (filesCount > 0) {
                        append("$filesCount ${if (filesCount == 1) "file" else "files"}")
                    }
                    if (checkpoint.verifySummary.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(checkpoint.verifySummary.take(64))
                    }
                }.ifBlank { "Auto-checkpoint captured" }
                Text(
                    text = meta,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (canUndo) {
                    OutlinedButton(
                        onClick = onRollbackTurn,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("turn_checkpoint_undo_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = "Undo Turn",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Undo Turn", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (showPolish) {
                    OutlinedButton(
                        onClick = onPolish,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("turn_checkpoint_polish_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoFixHigh,
                            contentDescription = "Polish Mode",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Polish", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (showRebuild) {
                    Button(
                        onClick = onRebuildClean,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (checkpoint.verifyStatus == com.example.engine.CheckpointVerifyStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("turn_checkpoint_rebuild_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Rebuild Clean",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Rebuild Clean", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
