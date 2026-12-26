package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.OffloadPhase
import com.example.engine.OffloadRunnerMode
import com.example.engine.OffloadedTaskState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OffloadedTaskCard(
    task: OffloadedTaskState,
    onOpenCreation: (OffloadedTaskState) -> Unit,
    onOpenRepoOrRun: (String) -> Unit,
    onRefreshNow: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAioVisualTokens.current
    var previewScreenshotPath by remember { mutableStateOf<String?>(null) }
    var showSummarySheet by remember { mutableStateOf(false) }

    val phaseColor = when (task.phase) {
        OffloadPhase.VERIFIED -> Color(0xFF34D399)
        OffloadPhase.FAILED -> MaterialTheme.colorScheme.error
        OffloadPhase.PLAYTESTING,
        OffloadPhase.REPAIRING -> Color(0xFF38BDF8)
        else -> MaterialTheme.colorScheme.primary
    }
    val surfaceColor = if (tokens.isDark) Color(0xFF0A0E17) else MaterialTheme.colorScheme.surfaceContainerLow
    val borderColor = if (tokens.isDark) {
        phaseColor.copy(alpha = if (task.phase.isTerminal) 0.42f else 0.34f)
    } else {
        phaseColor.copy(alpha = 0.45f)
    }

    val runnerIcon = when (task.runnerMode) {
        OffloadRunnerMode.CODESPACE_DAEMON -> Icons.Outlined.Terminal
        OffloadRunnerMode.GITHUB_ACTIONS -> Icons.Outlined.CloudDone
        OffloadRunnerMode.HYBRID -> Icons.Outlined.CloudDone
    }

    Surface(
        color = surfaceColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("offloaded_task_card_${task.taskId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = phaseColor.copy(alpha = if (tokens.isDark) 0.16f else 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (!task.phase.isTerminal) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = phaseColor,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (task.phase == OffloadPhase.VERIFIED) Icons.Outlined.Verified else Icons.Outlined.ErrorOutline,
                                contentDescription = task.phase.label,
                                tint = phaseColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = task.title.ifBlank { "Cloud Build Task" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        fontFamily = SpaceGroteskFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = runnerIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${task.runnerMode.label} · #${task.seq}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    color = phaseColor.copy(alpha = if (tokens.isDark) 0.16f else 0.12f),
                    border = BorderStroke(0.8.dp, phaseColor.copy(alpha = 0.38f)),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = task.phase.label.uppercase(),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = phaseColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (!task.phase.isTerminal && onRefreshNow != null) {
                    IconButton(
                        onClick = { onRefreshNow(task.taskId) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("offload_refresh_${task.taskId}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Sync task status",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (!task.phase.isTerminal) {
                LinearProgressIndicator(
                    color = phaseColor,
                    trackColor = phaseColor.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }

            // Offloaded Reasoning Status block — taps open full chronological Summary timeline modal
            Surface(
                color = if (tokens.isDark) Color(0xFF060910) else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showSummarySheet = true }
                    .testTag("offload_summary_toggle_${task.taskId}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Psychology,
                        contentDescription = null,
                        tint = phaseColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = task.reasoningSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = "Open cloud task summary",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            if (task.steps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    task.steps.forEach { step ->
                        val stepDone = step.status.equals("done", ignoreCase = true)
                        val stepActive = step.status.equals("in_progress", ignoreCase = true)
                        val stepFailed = step.status.equals("failed", ignoreCase = true)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            when {
                                stepActive -> CircularProgressIndicator(
                                    strokeWidth = 1.8.dp,
                                    color = phaseColor,
                                    modifier = Modifier.size(13.dp)
                                )
                                stepDone -> Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(14.dp)
                                )
                                stepFailed -> Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(14.dp)
                                )
                                else -> Icon(
                                    imageVector = Icons.Outlined.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (stepDone || stepActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            val recentActivity = remember(task.activity) { task.activity.takeLast(4) }
            if (recentActivity.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (tokens.isDark) Color(0xFF05070D) else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    recentActivity.forEach { item ->
                        Text(
                            text = "[${item.kind.uppercase()}] ${item.summary}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val ver = task.verification
            if (ver.summary.isNotBlank() || ver.passed || ver.consoleErrors.isNotEmpty() || ver.overlapIssues.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VerificationStatusPill(
                        label = if (ver.syntaxOk) "Syntax Verified" else "Syntax Check",
                        ok = ver.syntaxOk
                    )
                    VerificationStatusPill(
                        label = if (ver.nonBlankCanvas) "Render Verified" else "Render Check",
                        ok = ver.nonBlankCanvas
                    )
                    VerificationStatusPill(
                        label = if (ver.overlapIssues.isEmpty()) "HUD Clear" else "${ver.overlapIssues.size} Overlap(s)",
                        ok = ver.overlapIssues.isEmpty()
                    )
                    if (ver.consoleErrors.isNotEmpty()) {
                        VerificationStatusPill(
                            label = "${ver.consoleErrors.size} Console Err",
                            ok = false
                        )
                    }
                }
            }

            if (task.localScreenshotPaths.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(task.localScreenshotPaths.distinct(), key = { it }) { path ->
                        OffloadScreenshotThumbnail(
                            path = path,
                            onClick = { previewScreenshotPath = path }
                        )
                    }
                }
            }

            if (task.errorMessage.isNotBlank()) {
                Text(
                    text = task.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            val hasLocalArtifact = task.localArtifactPath.isNotBlank() || task.localCreationId.isNotBlank()
            val targetUrl = task.workflowRunUrl.ifBlank {
                if (task.repoFullName.isNotBlank()) "https://github.com/${task.repoFullName}" else ""
            }
            if (hasLocalArtifact || targetUrl.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (hasLocalArtifact) {
                        Button(
                            onClick = { onOpenCreation(task) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("offload_open_creation_${task.taskId}")
                        ) {
                            Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Creation", maxLines = 1, softWrap = false)
                        }
                    }
                    if (targetUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { onOpenRepoOrRun(targetUrl) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .then(if (hasLocalArtifact) Modifier.weight(1f) else Modifier.fillMaxWidth())
                                .heightIn(min = 48.dp)
                                .testTag("offload_view_repo_${task.taskId}")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (task.workflowRunUrl.isNotBlank()) "View Run" else "View Repo",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }

    previewScreenshotPath?.let { path ->
        Dialog(onDismissRequest = { previewScreenshotPath = null }) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val bmp by produceState<ImageBitmap?>(initialValue = null, key1 = path) {
                        value = withContext(Dispatchers.IO) {
                            val file = File(path)
                            if (file.exists()) {
                                runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
                            } else null
                        }
                    }
                    bmp?.let { img ->
                        Image(
                            bitmap = img,
                            contentDescription = "Cloud verification screenshot",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    OutlinedButton(
                        onClick = { previewScreenshotPath = null },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Close Preview")
                    }
                }
            }
        }
    }

    if (showSummarySheet) {
        val timelineNodes = remember(task.steps, task.activity, task.reasoningSummary, task.phase, task.codespaceName) {
            val list = mutableListOf<TimelineStepNode>()
            val seen = HashSet<String>()
            fun push(label: String, style: TimelineNodeStyle = ReasoningStatusParser.classifyNodeStyle(label), active: Boolean = false) {
                val clean = label.trim()
                if (clean.isNotBlank() && seen.add(clean.lowercase())) {
                    list += TimelineStepNode(label = clean, style = style, isActive = active)
                }
            }
            if (task.codespaceName.isNotBlank()) {
                push("Codespace ${task.codespaceName} connected", TimelineNodeStyle.TOOL)
            }
            task.steps.forEach { step ->
                val isStepActive = step.status.equals("in_progress", ignoreCase = true)
                push(step.title, ReasoningStatusParser.classifyNodeStyle(step.title), active = isStepActive)
            }
            task.activity.forEach { item ->
                push(item.summary, ReasoningStatusParser.classifyNodeStyle(item.summary))
            }
            if (!task.phase.isTerminal) {
                push(task.phase.label, TimelineNodeStyle.DOT, active = true)
            }
            list.ifEmpty {
                listOf(TimelineStepNode(task.reasoningSummary.ifBlank { task.title }, TimelineNodeStyle.TOOL, isActive = !task.phase.isTerminal))
            }
        }
        val rawTrace = buildString {
            appendLine(task.reasoningSummary)
            if (task.activity.isNotEmpty()) {
                appendLine()
                task.activity.forEach { item ->
                    appendLine("[${item.kind.uppercase()}] ${item.summary}")
                }
            }
            if (task.verification.summary.isNotBlank()) {
                appendLine()
                appendLine("Verification: ${task.verification.summary}")
            }
        }.trim()
        SummaryTimelineSheet(
            nodes = timelineNodes,
            rawTrace = rawTrace,
            isActive = !task.phase.isTerminal,
            title = "Summary",
            onDismiss = { showSummarySheet = false }
        )
    }
}

@Composable
private fun VerificationStatusPill(
    label: String,
    ok: Boolean
) {
    val tint = if (ok) Color(0xFF34D399) else Color(0xFFFBBF24)
    Surface(
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.36f)),
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.5.sp,
            color = tint,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun OffloadScreenshotThumbnail(
    path: String,
    onClick: () -> Unit
) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.IO) {
            val file = File(path)
            if (file.exists()) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
            } else null
        }
    }
    val img = bmp
    Surface(
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .size(width = 112.dp, height = 74.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = "Playtest verification frame",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Text(
                    text = "FRAME",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
