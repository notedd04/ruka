package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectStorageBackend
import com.example.engine.DuskFileEntry
import com.example.engine.DuskQuotaStatus
import com.example.engine.VfsManifest
import com.example.engine.WorkflowRunSummary
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.example.engine.DuskBackgroundBuildStatus
import com.example.engine.FindingSeverity
import com.example.engine.PlanPointStatus
import com.example.engine.PlanState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import com.example.viewmodel.DuskTerminalLine
import kotlinx.coroutines.launch

/**
 * Shared Dusk 4 GB Virtual OS Explorer, File Viewer/Editor, GitHub/Drive Sync,
 * GitHub Actions APK CI status, and interactive PowerShell/POSIX/Dusk terminal sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DuskWorkspaceSheet(
    quotaStatus: DuskQuotaStatus,
    projects: List<VfsManifest>,
    activeFiles: List<DuskFileEntry>,
    terminalHistory: List<DuskTerminalLine>,
    terminalCwd: String,
    workflowRuns: List<WorkflowRunSummary>,
    defaultStorageBackend: ProjectStorageBackend,
    initialProjectId: String? = null,
    initialFilePath: String? = null,
    initialTab: Int = 0, // 0 = Files, 1 = Terminal
    onSelectProject: (String) -> Unit,
    onReadFile: suspend (projectId: String, relativePath: String) -> String?,
    onSaveFile: (projectId: String, relativePath: String, content: String) -> Unit,
    onExecuteCommand: (command: String, projectId: String) -> Unit,
    onClearTerminal: () -> Unit,
    onSyncProject: (projectId: String, backend: ProjectStorageBackend) -> Unit,
    onBuildAndroidApk: (projectId: String) -> Unit,
    onRefreshWorkflowRuns: () -> Unit,
    onExportAiop: ((String) -> Unit)? = null,
    onExportZip: ((String) -> Unit)? = null,
    onRunProjectCheck: ((String) -> Unit)? = null,
    buildStatus: DuskBackgroundBuildStatus? = null,
    planState: PlanState? = null,
    boundProjectId: String? = null,
    onUseProjectInChat: ((projectId: String, title: String) -> Unit)? = null,
    onChangeProjectStorage: ((projectId: String, backend: ProjectStorageBackend) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedTab by remember(initialTab, initialFilePath) {
        mutableIntStateOf(if (!initialFilePath.isNullOrBlank()) 0 else initialTab.coerceIn(0, 1))
    }
    var selectedProjectId by remember(initialProjectId, projects) {
        mutableStateOf(
            initialProjectId?.takeIf { it.isNotBlank() }
                ?: projects.firstOrNull()?.projectId
                ?: "ws_aio_dev"
        )
    }
    var openedFilePath by remember(initialFilePath) {
        mutableStateOf(initialFilePath?.takeIf { it.isNotBlank() })
    }
    var fileText by remember { mutableStateOf("") }
    var editDraft by remember { mutableStateOf("") }
    var isEditingFile by remember { mutableStateOf(false) }
    var isLoadingFile by remember { mutableStateOf(false) }
    var commandInput by remember { mutableStateOf("") }
    var elevationWarning by remember { mutableStateOf<Pair<String, String>?>(null) }
    var lastAckElevationId by remember { mutableStateOf<String?>(null) }
    var showExportMenu by remember { mutableStateOf(false) }
    var planExpanded by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFilePathInput by remember { mutableStateOf("src/module.js") }

    val selectedManifest = remember(projects, selectedProjectId) {
        projects.firstOrNull { it.projectId == selectedProjectId }
            ?: projects.firstOrNull()
    }

    LaunchedEffect(terminalHistory.lastOrNull()?.id) {
        val last = terminalHistory.lastOrNull() ?: return@LaunchedEffect
        if (last.id != lastAckElevationId && last.output.contains("[ELEVATION_REQUIRED:")) {
            val match = Regex("""\[ELEVATION_REQUIRED:([^:]+):([^\]]+)]""").find(last.output)
            if (match != null) {
                lastAckElevationId = last.id
                elevationWarning = match.groupValues[1] to match.groupValues[2]
            }
        }
    }

    LaunchedEffect(selectedProjectId) {
        onSelectProject(selectedProjectId)
    }

    LaunchedEffect(selectedProjectId, openedFilePath) {
        val path = openedFilePath ?: return@LaunchedEffect
        isLoadingFile = true
        isEditingFile = false
        val loaded = onReadFile(selectedProjectId, path).orEmpty()
        fileText = loaded
        editDraft = loaded
        isLoadingFile = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("dusk_workspace_sheet")
    ) {
        SyncSheetSystemBars(isDark = MaterialTheme.colorScheme.surface.let { (it.red * 0.299f + it.green * 0.587f + it.blue * 0.114f) < 0.5f })
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Dusk Virtual OS",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            fontFamily = SpaceGroteskFamily
                        )
                        Text(
                            text = "${quotaStatus.formattedUsed()} / ${quotaStatus.formattedMax()} (${quotaStatus.projectCount} projects · ${quotaStatus.fileCount} files)",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("dusk_sheet_close_btn")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close Dusk Workspace")
                }
            }

            // 4 GB sparse container meter
            LinearProgressIndicator(
                progress = { (quotaStatus.usedPercent / 100f).coerceIn(0.01f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
            )

            // Project switcher chips
            if (projects.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(projects, key = { it.projectId }) { manifest ->
                        val isSelected = manifest.projectId == selectedProjectId
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedProjectId = manifest.projectId
                                openedFilePath = null
                            },
                            label = {
                                Text(
                                    text = manifest.title.take(24),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("dusk_project_chip_${manifest.projectId}")
                        )
                    }
                }
            }

            val targetBackend = remember(selectedManifest, defaultStorageBackend) {
                when (selectedManifest?.storageBackend?.lowercase()) {
                    "google_drive" -> ProjectStorageBackend.GOOGLE_DRIVE
                    "dusk_local" -> ProjectStorageBackend.DUSK_LOCAL
                    "github" -> ProjectStorageBackend.GITHUB
                    else -> defaultStorageBackend
                }
            }

            // Tab selector & Sync/CI actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        leadingIcon = { Icon(Icons.Outlined.FolderOpen, null, Modifier.size(16.dp)) },
                        label = { Text("Files (${activeFiles.size})", maxLines = 1, softWrap = false) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dusk_tab_files")
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        leadingIcon = { Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp)) },
                        label = { Text("Terminal", maxLines = 1, softWrap = false) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dusk_tab_terminal")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (onRunProjectCheck != null) {
                        IconButton(
                            onClick = { onRunProjectCheck(selectedProjectId) },
                            modifier = Modifier.size(48.dp).testTag("dusk_run_check_btn")
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = "Run Dusk project checks",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (onExportAiop != null || onExportZip != null) {
                        Box {
                            IconButton(
                                onClick = {
                                    if (onExportZip != null && onExportAiop != null) {
                                        showExportMenu = true
                                    } else {
                                        onExportZip?.invoke(selectedProjectId) ?: onExportAiop?.invoke(selectedProjectId)
                                    }
                                },
                                modifier = Modifier.size(48.dp).testTag("dusk_export_btn")
                            ) {
                                Icon(
                                    Icons.Outlined.Share,
                                    contentDescription = "Export project",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            DropdownMenu(
                                expanded = showExportMenu,
                                onDismissRequest = { showExportMenu = false }
                            ) {
                                if (onExportZip != null) {
                                    DropdownMenuItem(
                                        text = { Text("Export ZIP (.zip)") },
                                        onClick = {
                                            showExportMenu = false
                                            onExportZip(selectedProjectId)
                                        },
                                        modifier = Modifier.testTag("dusk_export_zip_item")
                                    )
                                }
                                if (onExportAiop != null) {
                                    DropdownMenuItem(
                                        text = { Text("Export AIO Package (.aiop)") },
                                        onClick = {
                                            showExportMenu = false
                                            onExportAiop(selectedProjectId)
                                        },
                                        modifier = Modifier.testTag("dusk_export_aiop_item")
                                    )
                                }
                            }
                        }
                    }
                    IconButton(
                        onClick = { onSyncProject(selectedProjectId, targetBackend) },
                        modifier = Modifier.size(48.dp).testTag("dusk_sync_cloud_btn")
                    ) {
                        Icon(
                            Icons.Outlined.CloudSync,
                            contentDescription = "Sync project to ${targetBackend.label}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { onBuildAndroidApk(selectedProjectId) },
                        modifier = Modifier.size(48.dp).testTag("dusk_build_apk_btn")
                    ) {
                        Icon(
                            Icons.Outlined.Build,
                            contentDescription = "Build Android APK in GitHub Actions",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Storage & GitHub Actions workflow strip
            if (selectedManifest != null || workflowRuns.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (selectedManifest != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.Outlined.Storage,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "${selectedManifest.storageBackend.uppercase()} · /projects/${selectedManifest.slug} · r${selectedManifest.currentRevision}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (onUseProjectInChat != null) {
                                    val isBoundToChat = boundProjectId == selectedProjectId
                                    FilterChip(
                                        selected = isBoundToChat,
                                        onClick = {
                                            if (!isBoundToChat) {
                                                onUseProjectInChat(selectedProjectId, selectedManifest.title)
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = if (isBoundToChat) "Linked to Chat" else "Use in Chat",
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("dusk_use_in_chat_btn")
                                    )
                                }
                                if (workflowRuns.isNotEmpty()) {
                                    IconButton(
                                        onClick = onRefreshWorkflowRuns,
                                        modifier = Modifier.size(48.dp).testTag("dusk_refresh_ci_btn")
                                    ) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh CI runs", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            if (onChangeProjectStorage != null) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    ProjectStorageBackend.entries.forEach { option ->
                                        val isCurrent = targetBackend == option
                                        FilterChip(
                                            selected = isCurrent,
                                            onClick = { onChangeProjectStorage(selectedProjectId, option) },
                                            label = {
                                                Text(
                                                    text = option.shortLabel,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("dusk_storage_chip_${option.id}")
                                        )
                                    }
                                }
                            }
                        }
                        if (workflowRuns.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                workflowRuns.take(3).forEach { run ->
                                    val badge = run.conclusion.ifBlank { run.status }.ifBlank { "queued" }
                                    Surface(
                                        onClick = {
                                            if (run.htmlUrl.startsWith("http")) {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(run.htmlUrl)))
                                                }
                                            }
                                        },
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "CI: $badge",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Icon(
                                                Icons.AutoMirrored.Outlined.OpenInNew,
                                                contentDescription = "Open CI run",
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live background build/check status & clickable findings
            val projectBuildStatus = buildStatus?.takeIf { it.projectId == selectedProjectId }
            if (projectBuildStatus != null) {
                val report = projectBuildStatus.lastReport
                val hasErrors = report != null && !report.passed
                Surface(
                    color = if (hasErrors) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    border = BorderStroke(
                        1.dp,
                        if (hasErrors) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("dusk_build_status_strip")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (hasErrors) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = if (hasErrors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = projectBuildStatus.stepLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${projectBuildStatus.progressPercent}%",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (projectBuildStatus.isRunning) {
                            LinearProgressIndicator(
                                progress = { (projectBuildStatus.progressPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        val actionable = report?.findings
                            ?.filter { it.severity == FindingSeverity.ERROR || it.severity == FindingSeverity.WARNING }
                            ?.take(4)
                            .orEmpty()
                        if (actionable.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                actionable.forEach { finding ->
                                    val canOpen = finding.file != "project" && activeFiles.any {
                                        it.relativePath.equals(finding.file, ignoreCase = true)
                                    }
                                    Surface(
                                        onClick = {
                                            if (canOpen) {
                                                selectedTab = 0
                                                openedFilePath = finding.file
                                            }
                                        },
                                        enabled = canOpen,
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (finding.severity == FindingSeverity.ERROR)
                                                MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                                            else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Text(
                                            text = "${finding.file.substringAfterLast('/')}:${finding.line} · ${finding.message.take(42)}",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = if (finding.severity == FindingSeverity.ERROR)
                                                MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Expandable active plan/roadmap summary card
            val activePlan = planState?.takeIf { it.projectId == selectedProjectId && it.points.isNotEmpty() }
            if (activePlan != null) {
                val doneCount = activePlan.points.count {
                    it.status == PlanPointStatus.DONE || it.status == PlanPointStatus.SKIPPED
                }
                val blockedPt = activePlan.blockedPoint
                val activePt = activePlan.activePoint
                Surface(
                    color = if (blockedPt != null) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("dusk_plan_summary_strip")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { planExpanded = !planExpanded }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Plan: ${activePlan.phase.label} · $doneCount/${activePlan.points.size} done",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val detail = when {
                                    blockedPt != null -> "Blocked ${blockedPt.id}: ${blockedPt.reason}"
                                    activePt != null -> "Active ${activePt.id}: ${activePt.title}"
                                    else -> activePlan.planTitle
                                }
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (blockedPt != null) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (activeFiles.any { it.relativePath.equals("docs/ROADMAP.md", true) }) {
                                    TextButton(
                                        onClick = {
                                            selectedTab = 0
                                            openedFilePath = "docs/ROADMAP.md"
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Roadmap", maxLines = 1)
                                    }
                                }
                                IconButton(
                                    onClick = { planExpanded = !planExpanded },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (planExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = if (planExpanded) "Collapse plan milestones" else "Expand plan milestones",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        if (planExpanded) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            activePlan.points.forEach { pt ->
                                val statusColor = when (pt.status) {
                                    PlanPointStatus.DONE -> MaterialTheme.colorScheme.primary
                                    PlanPointStatus.BLOCKED -> MaterialTheme.colorScheme.error
                                    PlanPointStatus.IN_PROGRESS, PlanPointStatus.VERIFYING -> MaterialTheme.colorScheme.tertiary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = pt.id,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = statusColor
                                    )
                                    Text(
                                        text = pt.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = pt.status.label,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = statusColor
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (selectedTab == 0) {
                val activeOpenPath = openedFilePath
                if (activeOpenPath != null) {
                    // File Viewer / Editor view
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            TextButton(
                                onClick = {
                                    openedFilePath = null
                                    isEditingFile = false
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("← Files")
                            }
                            Text(
                                text = activeOpenPath,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(if (isEditingFile) editDraft else fileText))
                                    Toast.makeText(context, "Copied $activeOpenPath", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy file content", modifier = Modifier.size(18.dp))
                            }
                            if (isEditingFile) {
                                IconButton(
                                    onClick = {
                                        onSaveFile(selectedProjectId, activeOpenPath, editDraft)
                                        fileText = editDraft
                                        isEditingFile = false
                                        Toast.makeText(context, "Saved $activeOpenPath", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(48.dp).testTag("dusk_save_file_btn")
                                ) {
                                    Icon(Icons.Outlined.Save, contentDescription = "Save file", tint = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        editDraft = fileText
                                        isEditingFile = true
                                    },
                                    modifier = Modifier.size(48.dp).testTag("dusk_edit_file_btn")
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit file")
                                }
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        if (isLoadingFile) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                                Text("Loading $activeOpenPath…", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp)
                            }
                        } else if (isEditingFile) {
                            OutlinedTextField(
                                value = editDraft,
                                onValueChange = { editDraft = it },
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .padding(8.dp)
                                    .testTag("dusk_file_editor_input")
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = fileText.ifBlank { "// Empty file" },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.5.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                } else {
                    // File Explorer Header (+ New File) & Tree
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${activeFiles.size} file${if (activeFiles.size == 1) "" else "s"} in workspace",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { showNewFileDialog = true },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("dusk_new_file_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.NoteAdd, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New File")
                        }
                    }
                    if (activeFiles.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "No files in this Dusk project yet",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Ask AIO to scaffold an Android app, game engine, or alarm system, tap New File, or run `dusk init android_app` in Terminal.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { showNewFileDialog = true },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.NoteAdd, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("New File")
                                    }
                                    OutlinedButton(
                                        onClick = { selectedTab = 1 },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Terminal")
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            items(activeFiles, key = { it.relativePath }) { entry ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { openedFilePath = entry.relativePath }
                                        .testTag("dusk_file_row_${entry.relativePath}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (entry.language in setOf("markdown", "text")) {
                                                Icons.Outlined.Description
                                            } else {
                                                Icons.Outlined.Code
                                            },
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.relativePath,
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${entry.lineCount} lines · ${DuskQuotaStatus.formatBytes(entry.sizeBytes)} · ${entry.language}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (showNewFileDialog) {
                        AlertDialog(
                            onDismissRequest = { showNewFileDialog = false },
                            title = { Text("New Dusk File", fontFamily = SpaceGroteskFamily) },
                            text = {
                                OutlinedTextField(
                                    value = newFilePathInput,
                                    onValueChange = { newFilePathInput = it },
                                    label = { Text("Relative path (e.g. src/app.js)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("dusk_new_file_path_input")
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        val cleanPath = newFilePathInput.trim().trimStart('/').replace("\\", "/")
                                        if (cleanPath.isNotBlank()) {
                                            onSaveFile(selectedProjectId, cleanPath, "// $cleanPath\n")
                                            showNewFileDialog = false
                                            openedFilePath = cleanPath
                                            editDraft = "// $cleanPath\n"
                                            fileText = editDraft
                                            isEditingFile = true
                                        }
                                    },
                                    modifier = Modifier.testTag("dusk_create_file_confirm_btn")
                                ) {
                                    Text("Create")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
                            }
                        )
                    }
                }
            } else {
                // Interactive Dusk Terminal (PowerShell + POSIX + Dusk OS)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = terminalCwd,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onClearTerminal,
                        modifier = Modifier.size(48.dp).testTag("dusk_clear_terminal_btn")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear terminal")
                    }
                }

                // Quick command suggestions
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val quickCmds = listOf("dusk doctor", "aio project info", "aio check", "aio plan show", "aio env", "ls", "tree", "df -h")
                    items(quickCmds) { cmd ->
                        Surface(
                            onClick = { onExecuteCommand(cmd, selectedProjectId) },
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = cmd,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (terminalHistory.isEmpty()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Dusk Virtual OS Shell (POSIX + PowerShell)",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Try: `dusk status`, `gci`, `ls -la`, `Set-Location src`, `df -h`, `cat README.md`",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(terminalHistory, key = { it.id }) { line ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${line.cwd}> ${line.command}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = line.output,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        color = if (line.exitCode == 0) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Command input bar
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "PS>",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        BasicTextField(
                            value = commandInput,
                            onValueChange = { commandInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    val cmd = commandInput.trim()
                                    if (cmd.isNotBlank()) {
                                        onExecuteCommand(cmd, selectedProjectId)
                                        commandInput = ""
                                    }
                                }
                            ),
                            decorationBox = { inner ->
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                                    if (commandInput.isEmpty()) {
                                        Text(
                                            text = "Run dusk, PowerShell, or bash command…",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dusk_terminal_input")
                        )
                        IconButton(
                            onClick = {
                                val cmd = commandInput.trim()
                                if (cmd.isNotBlank()) {
                                    onExecuteCommand(cmd, selectedProjectId)
                                    commandInput = ""
                                }
                            },
                            modifier = Modifier.size(48.dp).testTag("dusk_terminal_run_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "Execute Dusk command",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    elevationWarning?.let { (vPath, reason) ->
        AlertDialog(
            onDismissRequest = { elevationWarning = null },
            title = { Text("System Write Blocked") },
            text = {
                Text("Protected Dusk OS path `$vPath` cannot be modified without explicit confirmation.\n\n$reason\n\nSwitch into `/projects/<slug>/` or `/tmp/` for normal project edits.")
            },
            confirmButton = {
                TextButton(onClick = { elevationWarning = null }) {
                    Text("Understood")
                }
            }
        )
    }
}
