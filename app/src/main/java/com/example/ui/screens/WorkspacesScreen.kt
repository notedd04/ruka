package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.WorkspaceEntity
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily

@Composable
fun WorkspacesScreen(
    workspaces: List<WorkspaceEntity>,
    activeWorkspaceId: String,
    onSelectWorkspace: (String) -> Unit,
    onSaveWorkspace: (id: String?, name: String, desc: String, instructions: String, projectTarget: String, remote: String) -> Unit,
    onDeleteWorkspace: (String) -> Unit,
    onExportBundle: () -> String,
    onImportBundle: (String) -> Result<String>,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var editingTarget by remember { mutableStateOf<WorkspaceEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var projectTarget by remember { mutableStateOf("") }
    var remoteUrl by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }
    var importJson by remember { mutableStateOf("") }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }

    fun openEditor(ws: WorkspaceEntity?) {
        editingTarget = ws
        name = ws?.name.orEmpty()
        desc = ws?.description.orEmpty()
        instructions = ws?.systemInstructions.orEmpty()
        projectTarget = ws?.projectTarget.orEmpty()
        remoteUrl = ws?.remoteEndpoint.orEmpty()
        showForm = true
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            VibrantStudioHeroBanner(
                title = "Project Workspaces",
                subtitle = "Keep separate instructions, notes, and threads for each topic.",
                badge = "ORGANIZED THREADS",
                studioIconKind = StudioIconKind.WORKSPACES,
                style = StudioGradientStyle.AURORA
            )
            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { openEditor(null) },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("workspace_create_btn")
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Workspace")
                }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(onExportBundle()))
                        feedbackBanner = "Copied workspace bundle JSON to clipboard."
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("workspace_export_btn")
                ) {
                    Icon(Icons.Outlined.Upload, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export")
                }
                OutlinedButton(
                    onClick = { showImportDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("workspace_import_btn")
                ) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Import")
                }
            }
            feedbackBanner?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }

        items(workspaces, key = { it.id }) { ws ->
            val isActive = ws.id == activeWorkspaceId
            StudioCard(highlighted = isActive) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ws.name, style = MaterialTheme.typography.titleMedium, fontFamily = SpaceGroteskFamily)
                            Text(ws.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isActive) {
                            Icon(Icons.Outlined.CheckCircle, "Active workspace", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (ws.systemInstructions.isNotBlank()) {
                        Text(
                            text = "Instructions: ${ws.systemInstructions}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (ws.projectTarget.isNotBlank()) {
                        Text(
                            text = "Target: ${ws.projectTarget}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!isActive) {
                            Button(
                                onClick = { onSelectWorkspace(ws.id) },
                                shape = RoundedCornerShape(999.dp)
                            ) { Text("Activate") }
                        }
                        OutlinedButton(
                            onClick = { openEditor(ws) },
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit")
                        }
                        if (workspaces.size > 1) {
                            IconButton(
                                onClick = { onDeleteWorkspace(ws.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.Delete, "Delete workspace")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (editingTarget == null) "New Workspace" else "Edit Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Workspace Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                    OutlinedTextField(value = instructions, onValueChange = { instructions = it }, label = { Text("System Instructions") }, minLines = 2)
                    OutlinedTextField(value = projectTarget, onValueChange = { projectTarget = it }, label = { Text("Project Target (Optional)") }, singleLine = true)
                    OutlinedTextField(value = remoteUrl, onValueChange = { remoteUrl = it }, label = { Text("Remote Companion URL (Optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveWorkspace(editingTarget?.id, name, desc, instructions, projectTarget, remoteUrl)
                    showForm = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showForm = false }) { Text("Cancel") }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Workspace JSON Bundle") },
            text = {
                OutlinedTextField(
                    value = importJson,
                    onValueChange = { importJson = it },
                    label = { Text("Paste Bundle JSON") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val res = onImportBundle(importJson)
                    feedbackBanner = res.fold(onSuccess = { it }, onFailure = { "Import failed: ${it.localizedMessage}" })
                    showImportDialog = false
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }
}
