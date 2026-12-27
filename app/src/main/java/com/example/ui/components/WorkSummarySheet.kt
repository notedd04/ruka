package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.AgentEvent
import com.example.engine.CheckpointVerifyStatus
import com.example.engine.TurnCheckpointSummary

/**
 * 4-tab Work Summary bottom sheet: Steps | Files | Checks | Thinking,
 * plus active Turn Checkpoint actions (Undo Turn / Polish / Rebuild Clean).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkSummarySheet(
    events: List<AgentEvent>,
    thinkingTrace: String,
    onDismiss: () -> Unit,
    planPoints: List<com.example.engine.PlanPoint> = emptyList(),
    turnCheckpoint: TurnCheckpointSummary? = null,
    onRollbackTurn: (() -> Unit)? = null,
    onSwitchToPolish: (() -> Unit)? = null,
    onRebuildClean: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Steps", "Files", "Checks", "Thinking")

    val steps = remember(events) { events.filterIsInstance<AgentEvent.StepProgress>() }
    val files = remember(events) { events.filterIsInstance<AgentEvent.FileChanged>() }
    val checks = remember(events) { events.filterIsInstance<AgentEvent.CheckResult>() }
    val tools = remember(events) { events.filterIsInstance<AgentEvent.ToolResult>() }
    val thinkingDeltas = remember(events) { events.filterIsInstance<AgentEvent.ThinkingDelta>() }
    val effectiveThinking = remember(thinkingTrace, thinkingDeltas) {
        thinkingTrace.ifBlank {
            thinkingDeltas.joinToString("\n\n") { it.delta.trim() }.trim()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("work_summary_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Work Summary",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (turnCheckpoint != null) {
                Spacer(Modifier.height(10.dp))
                TurnCheckpointActionBar(
                    checkpoint = turnCheckpoint,
                    onRollbackTurn = {
                        onDismiss()
                        onRollbackTurn?.invoke()
                    },
                    onPolish = {
                        onDismiss()
                        onSwitchToPolish?.invoke()
                    },
                    onRebuildClean = {
                        onDismiss()
                        onRebuildClean?.invoke()
                    },
                    showRebuild = onRebuildClean != null,
                    showPolish = onSwitchToPolish != null,
                    canUndo = onRollbackTurn != null && turnCheckpoint.canRollback
                )
            }
            Spacer(Modifier.height(10.dp))
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("work_summary_tab_${label.lowercase()}")
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        if (steps.isEmpty() && tools.isEmpty() && planPoints.isEmpty()) {
                            item { EmptySummaryHint("No steps recorded yet.") }
                        } else {
                            items(planPoints) { pt ->
                                SummaryRowCard(
                                    title = "${pt.id} · ${pt.title}",
                                    subtitle = pt.evidence.ifBlank { pt.deliverable.ifBlank { pt.checkHint } },
                                    status = when (pt.status) {
                                        com.example.engine.PlanPointStatus.DONE -> "COMPLETED"
                                        com.example.engine.PlanPointStatus.BLOCKED -> "FAILED"
                                        com.example.engine.PlanPointStatus.SKIPPED -> "OK"
                                        else -> pt.status.name
                                    }
                                )
                            }
                            items(steps) { step ->
                                SummaryRowCard(
                                    title = "${step.stepId} · ${step.title}",
                                    subtitle = step.detail.ifBlank { step.status },
                                    status = step.status
                                )
                            }
                            items(tools) { tool ->
                                SummaryRowCard(
                                    title = tool.toolName,
                                    subtitle = tool.outputSummary.ifBlank { "exit=${tool.exitCode}" },
                                    status = if (tool.exitCode == 0 && tool.status == "OK") "COMPLETED" else "FAILED"
                                )
                            }
                        }
                    }
                    1 -> {
                        if (files.isEmpty()) {
                            item { EmptySummaryHint("No files modified yet.") }
                        } else {
                            items(files) { file ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Description,
                                            contentDescription = "Changed file",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = file.relativePath,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${file.action} · ${file.byteSize} bytes",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        if (checks.isEmpty()) {
                            item { EmptySummaryHint("No checks executed yet.") }
                        } else {
                            items(checks) { check ->
                                SummaryRowCard(
                                    title = check.checkName,
                                    subtitle = check.detail.ifBlank { "exit=${check.exitCode}" },
                                    status = if (check.passed && check.exitCode == 0) "COMPLETED" else "FAILED"
                                )
                            }
                        }
                    }
                    3 -> {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Psychology,
                                        contentDescription = "Reasoning trace",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = effectiveThinking.ifBlank { "No reasoning trace captured for this turn." },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryRowCard(
    title: String,
    subtitle: String,
    status: String
) {
    val isFailed = status.equals("FAILED", true) || status.equals("NOT_FOUND", true)
    val isDone = status.equals("COMPLETED", true) || status.equals("OK", true)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (isFailed) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = when {
                    isFailed -> Icons.Outlined.ErrorOutline
                    isDone -> Icons.Outlined.CheckCircle
                    else -> Icons.Outlined.Schedule
                },
                contentDescription = status,
                tint = when {
                    isFailed -> MaterialTheme.colorScheme.error
                    isDone -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptySummaryHint(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp)
    )
}
