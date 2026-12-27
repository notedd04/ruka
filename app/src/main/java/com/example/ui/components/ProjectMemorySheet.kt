package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.FileCacheEntity
import com.example.data.local.PatchRecordEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectMemorySheet(
    workspaceId: String,
    constitutionText: String,
    memories: List<ProjectMemoryEntity>,
    cachedFiles: List<FileCacheEntity>,
    patches: List<PatchRecordEntity>,
    isDark: Boolean,
    onSaveConstitution: (String) -> Unit,
    onResetConstitution: () -> Unit,
    onDeleteMemory: (ProjectMemoryEntity) -> Unit,
    onConsolidateNow: () -> Unit,
    onClearAllMemory: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0: Memories, 1: Files, 2: Patch Log
    var isEditingConstitution by remember { mutableStateOf(false) }
    var constitutionDraft by remember(constitutionText) { mutableStateOf(constitutionText) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var expandedPatchIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val tokens = LocalAioVisualTokens.current
    val dateFmt = remember { SimpleDateFormat("MMM d HH:mm", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.testTag("project_memory_sheet")
    ) {
        SyncSheetSystemBars(isDark = isDark)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Project Memory & Patch Log",
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = SpaceGroteskFamily
                    )
                    Text(
                        text = "Workspace: $workspaceId · ${memories.size} notes · ${cachedFiles.size} cached · ${patches.size} diffs",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onConsolidateNow,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("memory_consolidate_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = "Consolidate project memory",
                            tint = tokens.highlightRim
                        )
                    }
                    IconButton(
                        onClick = { confirmClearAll = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("memory_clear_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Clear workspace memory and cache",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            SegmentedPillRow(
                items = listOf(
                    "memories" to "Memories (${memories.size})",
                    "files" to "Files (${cachedFiles.size})",
                    "patches" to "Patches (${patches.size})"
                ),
                selectedIndex = activeTab,
                onSelect = { activeTab = it },
                testTagPrefix = "memory_tab"
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 480.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (activeTab == 0) {
                    item {
                        StudioCard(highlighted = isEditingConstitution) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Description,
                                            contentDescription = null,
                                            tint = tokens.highlightRim,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "AIO.md Constitution",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontFamily = SpaceGroteskFamily
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        IconButton(
                                            onClick = {
                                                isEditingConstitution = !isEditingConstitution
                                                constitutionDraft = constitutionText
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("memory_edit_constitution_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = "Edit AIO.md constitution"
                                            )
                                        }
                                        IconButton(
                                            onClick = onResetConstitution,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("memory_reset_constitution_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.RestartAlt,
                                                contentDescription = "Reset AIO.md constitution to default"
                                            )
                                        }
                                    }
                                }

                                if (isEditingConstitution) {
                                    OutlinedTextField(
                                        value = constitutionDraft,
                                        onValueChange = { constitutionDraft = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 120.dp),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                        label = { Text("AIO.md rules") }
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(onClick = { isEditingConstitution = false }) {
                                            Text("Cancel")
                                        }
                                        Spacer(Modifier.size(8.dp))
                                        Button(
                                            onClick = {
                                                onSaveConstitution(constitutionDraft)
                                                isEditingConstitution = false
                                            },
                                            modifier = Modifier.testTag("memory_save_constitution_btn")
                                        ) {
                                            Text("Save")
                                        }
                                    }
                                } else {
                                    Text(
                                        text = constitutionText.ifBlank { "(Default rules active)" },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (memories.isEmpty()) {
                        item {
                            EmptyMemoryStateCard(
                                icon = Icons.Outlined.Memory,
                                title = "No project memories saved yet",
                                subtitle = "AIO records architectural decisions, patch facts, and constraints automatically after builds or when save_memory is called."
                            )
                        }
                    } else {
                        items(memories, key = { it.id }) { entry ->
                            StudioCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                shape = RoundedCornerShape(2.dp)
                                            ) {
                                                Text(
                                                    text = entry.type.uppercase(),
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontFamily = SpaceGroteskFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = entry.content,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(dateFmt.format(Date(entry.updatedAt)))
                                                if (entry.tags.isNotBlank()) append(" · ").append(entry.tags)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteMemory(entry) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete memory ${entry.title}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (activeTab == 1) {
                    if (cachedFiles.isEmpty()) {
                        item {
                            EmptyMemoryStateCard(
                                icon = Icons.Outlined.Code,
                                title = "No cached project files",
                                subtitle = "Projects and pasted source files appear here with SHA-256 hashes once opened or edited in chat."
                            )
                        }
                    } else {
                        items(cachedFiles, key = { it.path }) { file ->
                            StudioCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = file.path,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${file.lineCount} lines · hash=${file.contentHash.take(12)} · modified ${dateFmt.format(Date(file.lastModifiedAt))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (patches.isEmpty()) {
                        item {
                            EmptyMemoryStateCard(
                                icon = Icons.Outlined.History,
                                title = "No incremental patches recorded",
                                subtitle = "Edits made with apply_patch or apply_patch_hunks record hash transitions and unified diffs here."
                            )
                        }
                    } else {
                        items(patches, key = { it.id }) { patch ->
                            val isExpanded = patch.id in expandedPatchIds
                            StudioCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            expandedPatchIds = if (isExpanded) expandedPatchIds - patch.id else expandedPatchIds + patch.id
                                        }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (patch.syntaxOk) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                                contentDescription = if (patch.syntaxOk) "Syntax verified" else "Syntax error",
                                                tint = if (patch.syntaxOk) tokens.highlightRim else MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = patch.filePath.substringAfterLast('/'),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontFamily = JetBrainsMonoFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                            contentDescription = if (isExpanded) "Collapse diff" else "Expand diff"
                                        )
                                    }
                                    Text(
                                        text = "${patch.oldHash.take(8)} -> ${patch.newHash.take(8)} · ${dateFmt.format(Date(patch.createdAt))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (!patch.reason.isNullOrBlank()) {
                                        Text(
                                            text = patch.reason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    AnimatedVisibility(visible = isExpanded && patch.unifiedDiff.isNotBlank()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                                    .horizontalScroll(rememberScrollState())
                                                    .padding(10.dp)
                                            ) {
                                                Text(
                                                    text = patch.unifiedDiff.take(2_500),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = JetBrainsMonoFamily,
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
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("Reset Workspace Memory?") },
            text = {
                Text("This clears saved memory entries, cached file hashes, and the patch diff journal for workspace \"$workspaceId\". Your Projects and chat messages remain untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearAll = false
                        onClearAllMemory()
                    }
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmClearAll = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun EmptyMemoryStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    StudioCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = SpaceGroteskFamily
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
