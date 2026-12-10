package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.CatalogModel
import com.example.ai.ProviderId
import com.example.data.local.WorkflowEntity
import com.example.engine.WorkflowCodec
import com.example.engine.WorkflowNode
import com.example.engine.WorkflowNodeType
import com.example.engine.WorkflowStepResult
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioBannerHeader
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.viewmodel.WorkflowApprovalPrompt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkflowScreen(
    workflows: List<WorkflowEntity>,
    catalog: List<CatalogModel>,
    selectedModelId: String = "gemini-3.8-flash",
    selectedProviderId: ProviderId = ProviderId.GEMINI,
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI),
    steps: List<WorkflowStepResult>,
    isRunning: Boolean,
    pendingApproval: WorkflowApprovalPrompt?,
    onSelectModel: (CatalogModel) -> Unit = {},
    onCreateWorkflow: (name: String, desc: String) -> Unit,
    onCreateFromTemplate: (templateId: String) -> Unit = {},
    onAddNode: (WorkflowEntity, WorkflowNodeType, title: String, config: String) -> Unit,
    onMoveNode: (WorkflowEntity, index: Int, delta: Int) -> Unit = { _, _, _ -> },
    onUpdateNode: (WorkflowEntity, WorkflowNode) -> Unit = { _, _ -> },
    onDeleteNode: (WorkflowEntity, nodeId: String) -> Unit = { _, _ -> },
    onSaveWorkflow: (WorkflowEntity) -> Unit,
    onRunWorkflow: (WorkflowEntity, input: String) -> Unit,
    onStopWorkflow: () -> Unit = {},
    onResolveApproval: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val tokens = LocalAioVisualTokens.current

    val eligibleModels = remember(catalog, connectedProviderIds, selectedModelId, selectedProviderId) {
        catalog
            .sortedWith(
                compareByDescending<CatalogModel> { it.id == selectedModelId && it.providerId == selectedProviderId }
                    .thenByDescending { it.providerId == ProviderId.GEMINI }
                    .thenByDescending { it.providerId == ProviderId.POLLINATIONS }
                    .thenByDescending { it.providerId in connectedProviderIds }
                    .thenByDescending { it.isFree }
            )
    }

    var selectedWfId by remember(workflows) { mutableStateOf(workflows.firstOrNull()?.id) }
    val activeWf = remember(workflows, selectedWfId) {
        workflows.firstOrNull { it.id == selectedWfId } ?: workflows.firstOrNull()
    }
    var runInput by remember { mutableStateOf("Evaluate current workspace architecture and propose next verified milestone.") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newWfName by remember { mutableStateOf("") }
    var newWfDesc by remember { mutableStateOf("") }

    var showAddNodeDialog by remember { mutableStateOf(false) }
    var editingNode by remember { mutableStateOf<WorkflowNode?>(null) }
    var nodeType by remember { mutableStateOf(WorkflowNodeType.MODEL_CALL) }
    var nodeTitle by remember { mutableStateOf("") }
    var nodeConfig by remember(selectedModelId) { mutableStateOf(selectedModelId.ifBlank { "gemini-3.8-flash" }) }

    val nodes = remember(activeWf?.nodesJson) {
        activeWf?.let { WorkflowCodec.decodeNodes(it.nodesJson) }.orEmpty()
    }
    val stepByNodeId = remember(steps) { steps.associateBy { it.nodeId } }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        val builderColumn: @Composable (Modifier) -> Unit = { colMod ->
            LazyColumn(
                modifier = colMod,
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    StudioBannerHeader(
                        title = "Automations & Pipelines",
                        subtitle = "Run multi-step guided tasks with explicit approval gates and saved results.",
                        badge = "STEP-INSPECTABLE FLOWS",
                        studioIconKind = StudioIconKind.WORKFLOW,
                        style = StudioGradientStyle.AURORA
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        workflows.forEach { wf ->
                            FilterChip(
                                selected = wf.id == activeWf?.id,
                                onClick = { selectedWfId = wf.id },
                                label = { Text(wf.name) }
                            )
                        }
                        OutlinedButton(
                            onClick = { showCreateDialog = true },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("workflow_create_btn")
                        ) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Pipeline")
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Templates:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        listOf(
                            "research_verify" to "Research & Verify",
                            "dual_critique" to "Dual Critique",
                            "code_review_gate" to "Code Review Gate"
                        ).forEach { (tid, label) ->
                            FilterChip(
                                selected = false,
                                onClick = { onCreateFromTemplate(tid) },
                                label = { Text("+ $label", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("workflow_tpl_$tid")
                            )
                        }
                    }
                }

                if (activeWf == null) {
                    item {
                        EmptyStudioState(
                            icon = Icons.Outlined.AccountTree,
                            title = "No Workflows Configured",
                            subtitle = "Create a pipeline combining search research, reasoning models, and approval gates.",
                            actionLabel = "Create Pipeline",
                            onAction = { showCreateDialog = true }
                        )
                    }
                } else {
                    item {
                        StudioCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(activeWf.name, style = MaterialTheme.typography.titleMedium, fontFamily = SpaceGroteskFamily)
                                        if (activeWf.description.isNotBlank()) {
                                            Text(
                                                text = activeWf.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = if (isRunning) "RUNNING" else activeWf.lastRunStatus,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                // Ref-4 Vertical Timeline Rail + Dot Nodes
                                Column {
                                    nodes.forEachIndexed { idx, node ->
                                        val stepResult = stepByNodeId[node.id]
                                        val stepStatus = when {
                                            stepResult != null -> stepResult.status
                                            isRunning && idx == steps.size -> "ACTIVE"
                                            else -> null
                                        }
                                        val railNodeColor = when (stepStatus) {
                                            "ACTIVE" -> tokens.highlightRim
                                            "COMPLETED", "APPROVED", "SAVED" -> MaterialTheme.colorScheme.primary
                                            "CANCELLED", "ERROR" -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.outline
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier.padding(top = 14.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(railNodeColor)
                                                )
                                                if (idx < nodes.lastIndex) {
                                                    Box(
                                                        modifier = Modifier
                                                            .padding(top = 4.dp)
                                                            .width(1.5.dp)
                                                            .height(48.dp)
                                                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                                                    )
                                                }
                                            }

                                            Surface(
                                                color = tokens.glassSurfaceElevated,
                                                border = BorderStroke(
                                                    1.dp,
                                                    when (stepStatus) {
                                                        "ACTIVE" -> tokens.glowPrimary
                                                        "COMPLETED", "APPROVED", "SAVED" -> tokens.glowPrimary.copy(alpha = 0.45f)
                                                        "CANCELLED", "ERROR" -> MaterialTheme.colorScheme.error
                                                        else -> tokens.glassBorderTop
                                                    }
                                                ),
                                                shape = RoundedCornerShape(18.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(bottom = if (idx < nodes.lastIndex) 10.dp else 0.dp)
                                                    .testTag("workflow_node_card_${node.id}")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Surface(
                                                        color = if (stepStatus == "ACTIVE") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                                                        shape = CircleShape,
                                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Text(
                                                                text = "${idx + 1}",
                                                                fontFamily = JetBrainsMonoFamily,
                                                                fontSize = 11.sp,
                                                                color = if (stepStatus == "ACTIVE") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                            )
                                                        }
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                text = node.title,
                                                                style = MaterialTheme.typography.titleSmall,
                                                                fontFamily = SpaceGroteskFamily,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            if (stepStatus != null) {
                                                                Text(
                                                                    text = "· $stepStatus",
                                                                    fontFamily = JetBrainsMonoFamily,
                                                                    fontSize = 10.sp,
                                                                    color = if (stepStatus in listOf("CANCELLED", "ERROR")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                                                )
                                                            }
                                                        }
                                                        Text(
                                                            text = "${node.type.label}${if (node.config.isNotBlank()) " · ${node.config}" else ""}",
                                                            fontFamily = JetBrainsMonoFamily,
                                                            fontSize = 10.5.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        if (idx > 0) {
                                                            IconButton(
                                                                onClick = { onMoveNode(activeWf, idx, -1) },
                                                                modifier = Modifier.size(48.dp)
                                                            ) {
                                                                Icon(Icons.Outlined.ArrowUpward, "Move step up", Modifier.size(16.dp))
                                                            }
                                                        }
                                                        if (idx < nodes.lastIndex) {
                                                            IconButton(
                                                                onClick = { onMoveNode(activeWf, idx, 1) },
                                                                modifier = Modifier.size(48.dp)
                                                            ) {
                                                                Icon(Icons.Outlined.ArrowDownward, "Move step down", Modifier.size(16.dp))
                                                            }
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                editingNode = node
                                                                nodeType = node.type
                                                                nodeTitle = node.title
                                                                nodeConfig = node.config
                                                            },
                                                            modifier = Modifier
                                                                .size(48.dp)
                                                                .testTag("workflow_edit_node_${node.id}")
                                                        ) {
                                                            Icon(Icons.Outlined.Edit, "Edit step", Modifier.size(16.dp))
                                                        }
                                                        if (nodes.size > 1) {
                                                            IconButton(
                                                                onClick = { onDeleteNode(activeWf, node.id) },
                                                                modifier = Modifier.size(48.dp)
                                                            ) {
                                                                Icon(Icons.Outlined.Delete, "Remove step", Modifier.size(16.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            editingNode = null
                                            nodeType = WorkflowNodeType.MODEL_CALL
                                            nodeTitle = ""
                                            nodeConfig = selectedModelId.ifBlank {
                                                eligibleModels.firstOrNull()?.id ?: "gemini-3.8-flash"
                                            }
                                            showAddNodeDialog = true
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.testTag("workflow_add_node_btn")
                                    ) {
                                        Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Add Node")
                                    }
                                }

                                OutlinedTextField(
                                    value = runInput,
                                    onValueChange = { runInput = it },
                                    label = { Text("Pipeline Initial Input") },
                                    minLines = 2,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("workflow_run_input")
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = { onRunWorkflow(activeWf, runInput) },
                                        enabled = !isRunning,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.testTag("workflow_run_btn")
                                    ) {
                                        if (isRunning) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        else Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isRunning) "Executing..." else "Execute Pipeline")
                                    }

                                    if (isRunning) {
                                        OutlinedButton(
                                            onClick = onStopWorkflow,
                                            shape = RoundedCornerShape(999.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier.testTag("workflow_stop_btn")
                                        ) {
                                            Icon(Icons.Outlined.Stop, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Stop")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isWide && steps.isNotEmpty()) {
                        item {
                            ExecutionTraceHeader(
                                steps = steps,
                                onCopyFinal = { clipboard.setText(AnnotatedString(steps.lastOrNull()?.output.orEmpty())) }
                            )
                        }
                        items(steps) { st ->
                            ExecutionTraceCard(st)
                        }
                    }
                }
            }
        }

        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                builderColumn(Modifier.weight(1.05f).fillMaxHeight())
                LazyColumn(
                    modifier = Modifier.weight(0.95f).fillMaxHeight(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        ExecutionTraceHeader(
                            steps = steps,
                            onCopyFinal = { clipboard.setText(AnnotatedString(steps.lastOrNull()?.output.orEmpty())) }
                        )
                    }
                    if (steps.isEmpty()) {
                        item {
                            StudioCard {
                                Text(
                                    text = "Step outputs, search synthesis, and approval decisions appear live here while running.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(steps) { st ->
                            ExecutionTraceCard(st)
                        }
                    }
                }
            }
        } else {
            builderColumn(Modifier.fillMaxSize())
        }
    }

    pendingApproval?.let { prompt ->
        AlertDialog(
            onDismissRequest = { onResolveApproval(false) },
            title = { Text("Workflow Approval Gate: ${prompt.node.title}") },
            text = { Text(prompt.detail, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(
                    onClick = { onResolveApproval(true) },
                    modifier = Modifier.testTag("workflow_approve_gate_btn")
                ) { Text("Approve & Continue") }
            },
            dismissButton = {
                TextButton(
                    onClick = { onResolveApproval(false) },
                    modifier = Modifier.testTag("workflow_reject_gate_btn")
                ) { Text("Stop Pipeline") }
            }
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Workflow Pipeline") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newWfName, onValueChange = { newWfName = it }, label = { Text("Pipeline Name") }, singleLine = true)
                    OutlinedTextField(value = newWfDesc, onValueChange = { newWfDesc = it }, label = { Text("Description") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateWorkflow(newWfName, newWfDesc)
                    newWfName = ""
                    newWfDesc = ""
                    showCreateDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    if ((showAddNodeDialog || editingNode != null) && activeWf != null) {
        val isEdit = editingNode != null
        AlertDialog(
            onDismissRequest = {
                showAddNodeDialog = false
                editingNode = null
            },
            title = { Text(if (isEdit) "Edit Pipeline Node" else "Add Pipeline Node") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        WorkflowNodeType.entries.forEach { t ->
                            FilterChip(
                                selected = nodeType == t,
                                onClick = { nodeType = t },
                                label = { Text(t.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(value = nodeTitle, onValueChange = { nodeTitle = it }, label = { Text("Step Title") }, singleLine = true)
                    if (nodeType == WorkflowNodeType.MODEL_CALL && eligibleModels.isNotEmpty()) {
                        Text("Quick Select Model", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            eligibleModels.take(6).forEach { m ->
                                FilterChip(
                                    selected = nodeConfig.trim() == m.id,
                                    onClick = {
                                        nodeConfig = m.id
                                        onSelectModel(m)
                                    },
                                    label = { Text(m.displayName, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = nodeConfig,
                        onValueChange = { nodeConfig = it },
                        label = {
                            Text(
                                when (nodeType) {
                                    WorkflowNodeType.CONDITIONAL -> "Condition Keyword (!negate, term1,term2)"
                                    WorkflowNodeType.MODEL_CALL -> "Model ID"
                                    WorkflowNodeType.SEARCH_RESEARCH -> "Search Query Override (optional)"
                                    WorkflowNodeType.APPROVAL_GATE -> "Approval Prompt"
                                    WorkflowNodeType.KNOWLEDGE_SAVE -> "Node Kind (FACT / CLAIM / DECISION / DOCUMENT)"
                                    else -> "Step Config"
                                }
                            )
                        },
                        supportingText = if (nodeType == WorkflowNodeType.CONDITIONAL) {
                            { Text("Linear flows skip downstream approval gates when unmatched; multi-edge graphs take 1st edge on match and 2nd on mismatch.") }
                        } else null
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val target = editingNode
                    if (target != null) {
                        onUpdateNode(
                            activeWf,
                            target.copy(
                                type = nodeType,
                                title = nodeTitle.ifBlank { nodeType.label },
                                config = nodeConfig
                            )
                        )
                        editingNode = null
                    } else {
                        onAddNode(activeWf, nodeType, nodeTitle, nodeConfig)
                        showAddNodeDialog = false
                    }
                    nodeTitle = ""
                }) { Text(if (isEdit) "Save Step" else "Add Step") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddNodeDialog = false
                    editingNode = null
                }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ExecutionTraceHeader(
    steps: List<WorkflowStepResult>,
    onCopyFinal: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Execution Trace", style = MaterialTheme.typography.titleSmall)
        if (steps.isNotEmpty()) {
            TextButton(
                onClick = onCopyFinal,
                modifier = Modifier.testTag("workflow_copy_output_btn")
            ) {
                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Copy Output")
            }
        }
    }
}

@Composable
private fun ExecutionTraceCard(st: WorkflowStepResult) {
    StudioCard {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        if (st.status in listOf("CANCELLED", "ERROR")) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary
                    )
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${st.title} · ${st.status}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(st.output, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
