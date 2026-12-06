package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.KnowledgeEdgeEntity
import com.example.data.local.KnowledgeNodeEntity
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.SegmentedPillRow
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeScreen(
    nodes: List<KnowledgeNodeEntity>,
    edges: List<KnowledgeEdgeEntity>,
    workspaceId: String,
    onAddNode: (kind: String, title: String, body: String, source: String, status: String, tags: String) -> Unit,
    onConnectNodes: (fromId: String, toId: String, relation: String) -> Unit,
    onDeleteNode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0: List, 1: Interactive Graph
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<String?>(null) }

    var showNewNodeDialog by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf("FACT") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("Direct Observation") }
    var verification by remember { mutableStateOf("OBSERVED") }
    var tags by remember { mutableStateOf("") }

    var showConnectDialog by remember { mutableStateOf(false) }
    var fromId by remember(nodes) { mutableStateOf(nodes.firstOrNull()?.id.orEmpty()) }
    var toId by remember(nodes) { mutableStateOf(nodes.getOrNull(1)?.id.orEmpty()) }
    var relationLabel by remember { mutableStateOf("supports") }

    val filteredNodes = remember(nodes, search, statusFilter) {
        nodes.filter { n ->
            (statusFilter == null || n.verificationStatus == statusFilter) &&
                (search.isBlank() || n.title.contains(search, true) || n.body.contains(search, true) || n.tagsCsv.contains(search, true))
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SegmentedPillRow(
            items = listOf(
                "list" to "Notes (${nodes.size})",
                "graph" to "Graph (${edges.size})"
            ),
            selectedIndex = activeTab,
            onSelect = { activeTab = it },
            testTagPrefix = "knowledge_tab"
        )

        if (activeTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    VibrantStudioHeroBanner(
                        title = "Saved Notes & Facts",
                        subtitle = "Verified claims, decisions, and visual links that stay grounded across chats.",
                        badge = "KNOWLEDGE VAULT",
                        studioIconKind = StudioIconKind.KNOWLEDGE,
                        style = StudioGradientStyle.AURORA
                    )
                }
                item {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search facts, claims, hypotheses, tags...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        singleLine = true,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("knowledge_search_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("OBSERVED", "VERIFIED", "PROPOSED", "REFUTED").forEach { st ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = if (statusFilter == st) null else st },
                                label = { Text(st, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showNewNodeDialog = true },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("knowledge_add_node_btn")
                        ) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Node")
                        }
                        if (nodes.size >= 2) {
                            OutlinedButton(
                                onClick = { showConnectDialog = true },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("knowledge_connect_btn")
                            ) {
                                Icon(Icons.Outlined.Link, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Link Nodes")
                            }
                        }
                    }
                }

                if (filteredNodes.isEmpty()) {
                    item {
                        EmptyStudioState(
                            icon = Icons.Outlined.Hub,
                            title = "No Knowledge Entries Found",
                            subtitle = "Add verified facts, research claims, decisions, or experiment outcomes."
                        )
                    }
                }

                items(filteredNodes, key = { it.id }) { node ->
                    StudioCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${node.kind} · ${node.verificationStatus}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                IconButton(
                                    onClick = { onDeleteNode(node.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.Delete, "Delete knowledge node", Modifier.size(18.dp))
                                }
                            }
                            Text(node.title, style = MaterialTheme.typography.titleSmall, fontFamily = SpaceGroteskFamily)
                            Text(node.body, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "Provenance: ${node.sourceOrigin}" + if (node.tagsCsv.isNotBlank()) " · #${node.tagsCsv}" else "",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            // Interactive Pan/Zoom Canvas Knowledge Graph
            var scale by remember { mutableFloatStateOf(1f) }
            var panOffset by remember { mutableStateOf(Offset.Zero) }
            val textMeasurer: TextMeasurer = rememberTextMeasurer()
            val labelStyle = MaterialTheme.typography.labelSmall
            val edgeColor = MaterialTheme.colorScheme.outline
            val primaryColor = MaterialTheme.colorScheme.primary
            val secondaryColor = MaterialTheme.colorScheme.secondary
            val tertiaryColor = MaterialTheme.colorScheme.tertiary
            val surfaceText = MaterialTheme.colorScheme.onSurface
            val highlightRim = LocalAioVisualTokens.current.highlightRim

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(0.6f, 2.5f)
                            panOffset += pan
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (nodes.isEmpty()) return@Canvas
                    val cx = size.width / 2f + panOffset.x
                    val cy = size.height / 2f + panOffset.y
                    val radius = (minOf(size.width, size.height) * 0.34f) * scale

                    val positions = nodes.mapIndexed { idx, node ->
                        val angle = (2.0 * PI * idx) / nodes.size.coerceAtLeast(1)
                        val pt = Offset(
                            cx + (radius * cos(angle)).toFloat(),
                            cy + (radius * sin(angle)).toFloat()
                        )
                        node.id to pt
                    }.toMap()

                    edges.forEach { edge ->
                        val p1 = positions[edge.fromNodeId]
                        val p2 = positions[edge.toNodeId]
                        if (p1 != null && p2 != null) {
                            drawLine(edgeColor, p1, p2, strokeWidth = 3f)
                        }
                    }

                    nodes.forEach { node ->
                        val pos = positions[node.id] ?: return@forEach
                        val nodeColor = when (node.kind) {
                            "FACT" -> highlightRim
                            "HYPOTHESIS", "EXPERIMENT" -> primaryColor.copy(alpha = 0.78f)
                            else -> primaryColor
                        }
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(nodeColor.copy(alpha = 0.42f), Color.Transparent),
                                center = pos,
                                radius = 56f * scale
                            ),
                            radius = 56f * scale,
                            center = pos
                        )
                        drawCircle(color = nodeColor, radius = 28f * scale, center = pos)
                        drawCircle(color = Color.White.copy(alpha = 0.25f), radius = 32f * scale, center = pos)
                        val measured = textMeasurer.measure(node.title.take(18), labelStyle)
                        drawText(
                            textLayoutResult = measured,
                            color = surfaceText,
                            topLeft = Offset(pos.x - measured.size.width / 2f, pos.y + 34f * scale)
                        )
                    }
                }

                val graphTokens = LocalAioVisualTokens.current
                Surface(
                    color = graphTokens.glassSurfaceElevated,
                    border = BorderStroke(1.dp, graphTokens.glassBorderTop),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Pinch to zoom · Drag to pan (${nodes.size} nodes, ${edges.size} edges)",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showNewNodeDialog) {
        AlertDialog(
            onDismissRequest = { showNewNodeDialog = false },
            title = { Text("Add Knowledge Node") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("FACT", "CLAIM", "HYPOTHESIS", "DECISION").forEach { k ->
                            FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Detail / Evidence") }, minLines = 2)
                    OutlinedTextField(value = source, onValueChange = { source = it }, label = { Text("Provenance Source") }, singleLine = true)
                    OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma-separated)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddNode(kind, title, body, source, verification, tags)
                    title = ""
                    body = ""
                    showNewNodeDialog = false
                }) { Text("Save Node") }
            },
            dismissButton = {
                TextButton(onClick = { showNewNodeDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showConnectDialog) {
        AlertDialog(
            onDismissRequest = { showConnectDialog = false },
            title = { Text("Link Knowledge Nodes") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("From Node:", style = MaterialTheme.typography.labelSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        nodes.take(6).forEach { n ->
                            FilterChip(selected = fromId == n.id, onClick = { fromId = n.id }, label = { Text(n.title.take(16)) })
                        }
                    }
                    Text("To Node:", style = MaterialTheme.typography.labelSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        nodes.take(6).forEach { n ->
                            FilterChip(selected = toId == n.id, onClick = { toId = n.id }, label = { Text(n.title.take(16)) })
                        }
                    }
                    OutlinedTextField(value = relationLabel, onValueChange = { relationLabel = it }, label = { Text("Relation") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onConnectNodes(fromId, toId, relationLabel)
                    showConnectDialog = false
                }) { Text("Link") }
            },
            dismissButton = {
                TextButton(onClick = { showConnectDialog = false }) { Text("Cancel") }
            }
        )
    }
}
