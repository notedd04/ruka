package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.ProviderId
import com.example.data.local.DevFileEntity
import com.example.engine.ArkAuditEngine
import com.example.engine.ArkAuditReport
import com.example.engine.ArkCategory
import com.example.engine.ArkEngineBuilder
import com.example.engine.ArkProject
import com.example.engine.ArkSdkCatalog
import com.example.ui.components.ArkWebStageView
import com.example.ui.components.FullscreenArcadeDialog
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.SegmentedPillRow
import com.example.ui.components.StageConsoleEntry
import com.example.ui.components.StudioBannerHeader
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily

private val FENCED_CODE_REGEX = Regex("```(?:aio-ark|aio|typescript|ts|html|kotlin|js|javascript|python)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DevToolkitScreen(
    files: List<DevFileEntity>,
    workspaceId: String,
    catalog: List<CatalogModel>,
    selectedModelId: String = "gemini-3.8-flash",
    selectedProviderId: ProviderId = ProviderId.GEMINI,
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI),
    devAiResponse: String,
    devAuditReport: ArkAuditReport? = null,
    devHealAttempt: Int = 0,
    isDevBusy: Boolean,
    remoteStatus: String,
    remoteDefaultUrl: String,
    onSelectModel: (CatalogModel) -> Unit = {},
    onSaveFile: (DevFileEntity) -> Unit,
    onCreateFile: (workspaceId: String, path: String, language: String, content: String) -> Unit,
    onDeleteFile: (id: String) -> Unit = {},
    onRunCodeAssist: (prompt: String, activeFile: DevFileEntity?, model: CatalogModel) -> Unit,
    onPingRemote: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var activeTab by remember { mutableIntStateOf(0) } // 0: Play Stage, 1: Code Editor, 2: AI Builder, 3: Companion
    var selectedFileId by remember(files) { mutableStateOf(files.firstOrNull()?.id) }
    val activeFile = remember(files, selectedFileId) {
        files.firstOrNull { it.id == selectedFileId } ?: files.firstOrNull()
    }
    var editorContent by remember(activeFile?.id) { mutableStateOf(activeFile?.content.orEmpty()) }
    LaunchedEffect(activeFile?.content) {
        if (activeFile != null && editorContent.isEmpty()) editorContent = activeFile.content
    }
    val isDirty = activeFile != null && editorContent != activeFile.content

    var arkCategory by remember { mutableStateOf(ArkCategory.GAME) }
    var isTsPresetActive by remember { mutableStateOf(false) }
    var arkProject by remember { mutableStateOf(ArkEngineBuilder.generateDefaultProject(ArkCategory.GAME, "Cobalt Deflector")) }
    var stageReloadNonce by remember { mutableIntStateOf(0) }
    var tallViewport by remember { mutableStateOf(false) }
    var showFullscreenStage by remember { mutableStateOf(false) }
    var showConsoleDrawer by remember { mutableStateOf(false) }
    var showAuditDrawer by remember { mutableStateOf(false) }
    val consoleLogs = remember { mutableStateListOf<StageConsoleEntry>() }

    val isTsFile = remember(activeFile?.id, activeFile?.language, editorContent) {
        activeFile != null && (
            activeFile.path.endsWith(".ts", true) ||
                activeFile.language.equals("ts", true) ||
                activeFile.language.equals("typescript", true) ||
                ArkAuditEngine.looksLikeTypeScriptOrSdk(editorContent)
            )
    }
    val liveEditorAudit = remember(editorContent, isTsFile) {
        if (isTsFile && editorContent.isNotBlank()) ArkAuditEngine.auditTypeScript(editorContent) else null
    }

    // If the active workspace file is HTML or TypeScript Ark, compile it for live Ark stage preview
    LaunchedEffect(activeFile?.id, activeFile?.content) {
        if (activeFile != null) {
            val isHtml = activeFile.path.endsWith(".html", true) || activeFile.language.equals("html", true)
            val isTs = activeFile.path.endsWith(".ts", true) || activeFile.language.equals("ts", true)
            if (isTs) {
                isTsPresetActive = true
                arkProject = ArkEngineBuilder.buildTypeScriptBundle(
                    kindRaw = "game",
                    title = activeFile.path,
                    subtitle = "In-App TypeScript @aio/* Bundle",
                    tsCode = activeFile.content
                )
                consoleLogs.clear()
                stageReloadNonce++
            } else if (isHtml) {
                isTsPresetActive = false
                arkProject = ArkEngineBuilder.buildHtmlBundle(
                    kindRaw = "app",
                    title = activeFile.path,
                    subtitle = "Workspace Live Bundle",
                    rawCode = activeFile.content
                )
                consoleLogs.clear()
                stageReloadNonce++
            }
        }
    }

    var showNewFileDialog by remember { mutableStateOf(false) }
    var confirmDeleteFile by remember { mutableStateOf<DevFileEntity?>(null) }
    var newPath by remember { mutableStateOf("") }
    var newLang by remember { mutableStateOf("ts") }
    var assistPrompt by remember {
        mutableStateOf("Build a smooth TypeScript Ark mini-game using @aio/game, @aio/motion, and @aio/physics with touch & D-Pad controls.")
    }
    var remoteUrl by remember(remoteDefaultUrl) { mutableStateOf(remoteDefaultUrl) }

    val codingModels = remember(catalog, connectedProviderIds) {
        val eligible = catalog.filter {
            it.providerId != ProviderId.PUTER || ProviderId.PUTER in connectedProviderIds
        }.ifEmpty { catalog }
        eligible.filter { ModelCapability.CODING in it.capabilities || it.isFree }
            .ifEmpty { eligible }
            .sortedWith(
                compareByDescending<CatalogModel> { it.id == selectedModelId && it.providerId == selectedProviderId }
                    .thenByDescending { it.providerId == ProviderId.GEMINI }
                    .thenByDescending { it.providerId == ProviderId.POLLINATIONS }
                    .thenByDescending { it.providerId in connectedProviderIds }
                    .thenByDescending { it.isFree }
            )
    }
    var selectedModel by remember(selectedModelId, selectedProviderId, codingModels) {
        mutableStateOf(
            codingModels.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
                ?: catalog.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
                ?: codingModels.firstOrNull { it.id == "gemini-4-argon" }
                ?: codingModels.firstOrNull { it.id == "gemini-3.8-flash" }
                ?: codingModels.firstOrNull()
        )
    }

    val extractedCodeBlock = remember(devAiResponse) {
        FENCED_CODE_REGEX.find(devAiResponse)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        Column(modifier = Modifier.fillMaxSize()) {
            SegmentedPillRow(
                items = listOf(
                    "stage" to "Play Stage",
                    "code" to "Code Editor",
                    "builder" to "AI Builder",
                    "remote" to "Companion"
                ),
                selectedIndex = activeTab,
                onSelect = { activeTab = it },
                testTagPrefix = "dev_tab"
            )

            val playStagePanel: @Composable (Modifier) -> Unit = { panelMod ->
                LazyColumn(
                    modifier = panelMod,
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        StudioBannerHeader(
                            title = "Ark Creation Stage",
                            subtitle = "Generate and play interactive HTML5 arcade games, branching stories, micro-apps, and motion art directly in AIO.",
                            badge = "ARK ENGINE",
                            icon = Icons.Outlined.Code,
                            studioIconKind = StudioIconKind.ARK,
                            style = StudioGradientStyle.INDIGO
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = isTsPresetActive,
                                onClick = {
                                    isTsPresetActive = true
                                    arkCategory = ArkCategory.GAME
                                    arkProject = ArkEngineBuilder.buildTypeScriptBundle(
                                        kindRaw = "game",
                                        title = "Neon Orbital Pulse (TS)",
                                        subtitle = "Bundled @aio/game + @aio/physics + @aio/motion",
                                        tsCode = ArkSdkCatalog.DEFAULT_TS_ARCADE_SOURCE
                                    )
                                    consoleLogs.clear()
                                    stageReloadNonce++
                                },
                                label = { Text("Neon Orbital (TS)") },
                                modifier = Modifier.testTag("ark_preset_ts_game")
                            )
                            listOf(
                                ArkCategory.GAME to "Cobalt Deflector",
                                ArkCategory.VISUAL_NOVEL to "Orbital Relay",
                                ArkCategory.MINI_APP to "Focus Chronometer",
                                ArkCategory.MOTION_GRAPHIC to "Harmonic Wave"
                            ).forEach { (cat, defaultTitle) ->
                                FilterChip(
                                    selected = !isTsPresetActive && arkCategory == cat,
                                    onClick = {
                                        isTsPresetActive = false
                                        arkCategory = cat
                                        arkProject = ArkEngineBuilder.generateDefaultProject(cat, defaultTitle)
                                        consoleLogs.clear()
                                        stageReloadNonce++
                                    },
                                    label = { Text(cat.label) },
                                    modifier = Modifier.testTag("ark_preset_${cat.name.lowercase()}")
                                )
                            }
                        }
                    }

                    item {
                        StudioCard(highlighted = true) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = arkProject.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontFamily = SpaceGroteskFamily,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = arkProject.description,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val errCount = consoleLogs.count { it.level == "ERROR" }
                                        FilterChip(
                                            selected = showConsoleDrawer,
                                            onClick = { showConsoleDrawer = !showConsoleDrawer },
                                            leadingIcon = { Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp)) },
                                            label = {
                                                Text(
                                                    if (errCount > 0) "Logs (${consoleLogs.size} · $errCount err)"
                                                    else "Logs (${consoleLogs.size})",
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            },
                                            modifier = Modifier.testTag("ark_console_toggle_btn")
                                        )
                                        IconButton(
                                            onClick = { tallViewport = !tallViewport },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.Code, contentDescription = "Toggle Stage Height")
                                        }
                                        IconButton(
                                            onClick = { showFullscreenStage = true },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("ark_fullscreen_btn")
                                        ) {
                                            Icon(Icons.Outlined.Fullscreen, contentDescription = "Fullscreen Ark Stage")
                                        }
                                        IconButton(
                                            onClick = {
                                                consoleLogs.clear()
                                                stageReloadNonce++
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = "Reset Ark Stage")
                                        }
                                        IconButton(
                                            onClick = {
                                                val send = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/html"
                                                    putExtra(Intent.EXTRA_SUBJECT, "${arkProject.title}.html")
                                                    putExtra(Intent.EXTRA_TEXT, arkProject.htmlContent)
                                                }
                                                runCatching {
                                                    context.startActivity(Intent.createChooser(send, "Share Ark HTML"))
                                                }
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.Share, contentDescription = "Export Ark HTML")
                                        }
                                    }
                                }

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (tallViewport) 520.dp else 380.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    ArkWebStageView(
                                        project = arkProject,
                                        reloadNonce = stageReloadNonce,
                                        onConsoleLog = { entry ->
                                            if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                                            consoleLogs.add(entry)
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                AnimatedVisibility(visible = showConsoleDrawer) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ark_console_drawer")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("WebView Console", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                                TextButton(onClick = { consoleLogs.clear() }) { Text("Clear") }
                                            }
                                            if (consoleLogs.isEmpty()) {
                                                Text(
                                                    text = "No console output yet.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                consoleLogs.takeLast(12).forEach { entry ->
                                                    Text(
                                                        text = "[${entry.level} L${entry.line}] ${entry.message}",
                                                        fontFamily = JetBrainsMonoFamily,
                                                        fontSize = 11.sp,
                                                        color = if (entry.level == "ERROR") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val safeName = arkProject.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "ark_stage" }
                                            onCreateFile(workspaceId, "$safeName.html", "html", arkProject.htmlContent)
                                            if (!isWide) activeTab = 1
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.testTag("ark_save_to_files_btn")
                                    ) {
                                        Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Edit Source in Code Tab")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val codeEditorPanel: @Composable (Modifier) -> Unit = { panelMod ->
                Column(
                    modifier = panelMod.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        files.forEach { file ->
                            FilterChip(
                                selected = file.id == activeFile?.id,
                                onClick = {
                                    selectedFileId = file.id
                                    editorContent = file.content
                                },
                                label = { Text(file.path) },
                                modifier = Modifier.testTag("dev_file_chip_${file.path.replace('.', '_')}")
                            )
                        }
                        OutlinedButton(
                            onClick = { showNewFileDialog = true },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("dev_new_file_btn")
                        ) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New File")
                        }
                    }

                    if (activeFile != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${activeFile.path} · ${activeFile.language.uppercase()} · ${editorContent.lines().size} lines",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isDirty) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.testTag("dev_dirty_badge")
                                        ) {
                                            Text(
                                                text = "UNSAVED",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val canRunInStage = activeFile.path.endsWith(".html", true) ||
                                    activeFile.language.equals("html", true) ||
                                    isTsFile
                                if (canRunInStage) {
                                    OutlinedButton(
                                        onClick = {
                                            val updated = activeFile.copy(content = editorContent)
                                            onSaveFile(updated)
                                            arkProject = if (isTsFile) {
                                                ArkEngineBuilder.buildTypeScriptBundle(
                                                    kindRaw = "game",
                                                    title = activeFile.path,
                                                    subtitle = "In-App TypeScript @aio/* Bundle",
                                                    tsCode = editorContent
                                                )
                                            } else {
                                                ArkEngineBuilder.buildHtmlBundle(
                                                    kindRaw = "app",
                                                    title = activeFile.path,
                                                    subtitle = "Workspace Live Bundle",
                                                    rawCode = editorContent
                                                )
                                            }
                                            consoleLogs.clear()
                                            stageReloadNonce++
                                            if (!isWide) activeTab = 0
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.testTag("dev_run_in_stage_btn")
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isTsFile) "Run TS" else "Run")
                                    }
                                }
                                IconButton(
                                    onClick = { clipboard.setText(AnnotatedString(editorContent)) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, "Copy code", Modifier.size(18.dp))
                                }
                                if (files.size > 1) {
                                    IconButton(
                                        onClick = { confirmDeleteFile = activeFile },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("dev_delete_file_btn")
                                    ) {
                                        Icon(Icons.Outlined.Delete, "Delete file", Modifier.size(18.dp))
                                    }
                                }
                                Button(
                                    onClick = { onSaveFile(activeFile.copy(content = editorContent)) },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("dev_save_file_btn")
                                ) {
                                    Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save")
                                }
                            }
                        }

                        if (liveEditorAudit != null) {
                            val tokens = LocalAioVisualTokens.current
                            val auditTint = if (liveEditorAudit.passed) tokens.freeBadge else MaterialTheme.colorScheme.error
                            Surface(
                                color = auditTint.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, auditTint.copy(alpha = 0.42f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dev_ts_audit_banner")
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = liveEditorAudit.summary,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = auditTint,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (liveEditorAudit.issues.isNotEmpty()) {
                                            TextButton(onClick = { showAuditDrawer = !showAuditDrawer }) {
                                                Text(if (showAuditDrawer) "Hide" else "Details")
                                            }
                                        }
                                    }
                                    AnimatedVisibility(visible = showAuditDrawer && liveEditorAudit.issues.isNotEmpty()) {
                                        Text(
                                            text = liveEditorAudit.formatDiagnostics(),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        // Quick TS @aio/* or HTML snippet chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val snippets = if (isTsFile) {
                                listOf(
                                    "@aio/game" to "\nimport { createStage, createInput, loop, drawHud } from '@aio/game';\n",
                                    "@aio/motion" to "\nimport { spring, stepSpring, clamp } from '@aio/motion';\n",
                                    "@aio/physics" to "\nimport { createWorld, addBody, stepWorld } from '@aio/physics';\n",
                                    "@aio/svg" to "\nimport { svgEl, pathBuilder, glowFilter } from '@aio/svg';\n"
                                )
                            } else {
                                listOf(
                                    "<canvas>" to "\n<canvas id=\"stage\" width=\"360\" height=\"280\"></canvas>\n",
                                    "RAF Loop" to "\n<script>\nfunction loop(t) {\n  requestAnimationFrame(loop);\n}\nrequestAnimationFrame(loop);\n</script>\n",
                                    "Console Log" to "\nconsole.log('Ark check:', Date.now());\n"
                                )
                            }
                            snippets.forEach { (label, snippet) ->
                                FilterChip(
                                    selected = false,
                                    onClick = { editorContent += snippet },
                                    label = { Text("+ $label", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = editorContent,
                            onValueChange = { editorContent = it },
                            textStyle = TextStyle(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("dev_code_editor_input")
                        )
                    }
                }
            }

            when (activeTab) {
                0 -> {
                    if (isWide) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            playStagePanel(Modifier.weight(1.1f).fillMaxHeight())
                            codeEditorPanel(Modifier.weight(0.95f).fillMaxHeight())
                        }
                    } else {
                        playStagePanel(Modifier.fillMaxSize())
                    }
                }

                1 -> {
                    if (isWide) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            codeEditorPanel(Modifier.weight(1.05f).fillMaxHeight())
                            playStagePanel(Modifier.weight(0.95f).fillMaxHeight())
                        }
                    } else {
                        codeEditorPanel(Modifier.fillMaxSize())
                    }
                }

                2 -> {
                    val builderControls: @Composable (Modifier) -> Unit = { colMod ->
                        LazyColumn(
                            modifier = colMod,
                            contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            item {
                                VibrantStudioHeroBanner(
                                    title = "AI Code & Ark Builder",
                                    subtitle = "Active File: ${activeFile?.path ?: "None"} · ${selectedModel?.displayName ?: "Unavailable"}",
                                    badge = "ARK BUILDER",
                                    icon = Icons.Outlined.BugReport,
                                    studioIconKind = StudioIconKind.ARK,
                                    style = StudioGradientStyle.AURORA
                                )
                            }
                            item {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    codingModels.take(6).forEach { m ->
                                        FilterChip(
                                            selected = selectedModel?.id == m.id && selectedModel?.providerId == m.providerId,
                                            onClick = {
                                                selectedModel = m
                                                onSelectModel(m)
                                            },
                                            label = { Text(m.displayName) }
                                        )
                                    }
                                }
                            }
                            item {
                                OutlinedTextField(
                                    value = assistPrompt,
                                    onValueChange = { assistPrompt = it },
                                    label = { Text("Build or Review Directive") },
                                    minLines = 3,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dev_assist_prompt_input")
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        selectedModel?.let { m ->
                                            onRunCodeAssist(assistPrompt, activeFile?.copy(content = editorContent), m)
                                        }
                                    },
                                    enabled = !isDevBusy && selectedModel != null,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("dev_run_assist_btn")
                                ) {
                                    if (isDevBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        when {
                                            isDevBusy && devHealAttempt > 0 -> "Auto-Repair ($devHealAttempt/2)..."
                                            isDevBusy -> "Building + Auditing..."
                                            else -> "Run AI Builder"
                                        }
                                    )
                                }
                                if (devAuditReport != null) {
                                    Spacer(Modifier.height(10.dp))
                                    val tokens = LocalAioVisualTokens.current
                                    val badgeColor = if (devAuditReport.passed) tokens.freeBadge else MaterialTheme.colorScheme.error
                                    Surface(
                                        color = badgeColor.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.42f)),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = buildString {
                                                    append(devAuditReport.summary)
                                                    if (devAuditReport.repairAttemptsUsed > 0) {
                                                        append(" · Self-heal passes: ${devAuditReport.repairAttemptsUsed}/2")
                                                    }
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = badgeColor
                                            )
                                            if (devAuditReport.issues.isNotEmpty()) {
                                                Text(
                                                    text = devAuditReport.formatDiagnostics(),
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (!isWide && devAiResponse.isNotBlank()) {
                                item {
                                    BuilderOutputCard(
                                        devAiResponse = devAiResponse,
                                        extractedCode = extractedCodeBlock,
                                        activeFile = activeFile,
                                        onApplyToActive = { code ->
                                            editorContent = code
                                            activeFile?.let { onSaveFile(it.copy(content = code)) }
                                            activeTab = 1
                                        },
                                        onSaveAsNewFile = { code ->
                                            val isTs = ArkAuditEngine.looksLikeTypeScriptOrSdk(code)
                                            val isHtml = code.contains("<html", ignoreCase = true) || code.contains("<canvas", ignoreCase = true)
                                            val ext = when {
                                                isTs -> "ts"
                                                isHtml -> "html"
                                                else -> "txt"
                                            }
                                            onCreateFile(
                                                workspaceId,
                                                "ark_build_${System.currentTimeMillis() % 10000}.$ext",
                                                ext,
                                                code
                                            )
                                            activeTab = 1
                                        },
                                        onOpenArkInStudio = { proj ->
                                            arkProject = proj
                                            consoleLogs.clear()
                                            stageReloadNonce++
                                            activeTab = 0
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (isWide) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            builderControls(Modifier.weight(0.95f).fillMaxHeight())
                            LazyColumn(
                                modifier = Modifier.weight(1.05f).fillMaxHeight(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (devAiResponse.isNotBlank()) {
                                    item {
                                        BuilderOutputCard(
                                            devAiResponse = devAiResponse,
                                            extractedCode = extractedCodeBlock,
                                            activeFile = activeFile,
                                            onApplyToActive = { code ->
                                                editorContent = code
                                                activeFile?.let { onSaveFile(it.copy(content = code)) }
                                                activeTab = 1
                                            },
                                            onSaveAsNewFile = { code ->
                                                val isTs = ArkAuditEngine.looksLikeTypeScriptOrSdk(code)
                                                val isHtml = code.contains("<html", ignoreCase = true) || code.contains("<canvas", ignoreCase = true)
                                                val ext = when {
                                                    isTs -> "ts"
                                                    isHtml -> "html"
                                                    else -> "txt"
                                                }
                                                onCreateFile(
                                                    workspaceId,
                                                    "ark_build_${System.currentTimeMillis() % 10000}.$ext",
                                                    ext,
                                                    code
                                                )
                                                activeTab = 1
                                            },
                                            onOpenArkInStudio = { proj ->
                                                arkProject = proj
                                                consoleLogs.clear()
                                                stageReloadNonce++
                                                activeTab = 0
                                            }
                                        )
                                    }
                                } else {
                                    item {
                                        StudioCard {
                                            Text(
                                                text = "Generated code, debugging output, and interactive Ark bundles appear here side by side.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        builderControls(Modifier.fillMaxSize())
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        VibrantStudioHeroBanner(
                            title = "Remote Companion",
                            subtitle = "Verify HTTPS health between AIO Mobile and a local build or compute workstation.",
                            badge = "WORKSTATION LINK",
                            icon = Icons.Outlined.Dns,
                            studioIconKind = StudioIconKind.EXTENSIONS,
                            style = StudioGradientStyle.INDIGO
                        )
                        OutlinedTextField(
                            value = remoteUrl,
                            onValueChange = { remoteUrl = it },
                            label = { Text("Companion Health Endpoint URL") },
                            placeholder = { Text("https://workstation.local:8443/health") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_remote_url_input")
                        )
                        Button(
                            onClick = { onPingRemote(remoteUrl) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("dev_ping_remote_btn")
                        ) {
                            Text("Check Endpoint Connectivity")
                        }
                        StudioCard {
                            Text(
                                text = remoteStatus,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFamily,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFullscreenStage) {
        FullscreenArcadeDialog(
            project = arkProject,
            reloadNonce = stageReloadNonce,
            onReload = {
                consoleLogs.clear()
                stageReloadNonce++
            },
            onDismiss = { showFullscreenStage = false }
        )
    }

    confirmDeleteFile?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteFile = null },
            title = { Text("Delete ${target.path}?") },
            text = { Text("This removes the file from your local Ark workspace.", style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(onClick = {
                    onDeleteFile(target.id)
                    confirmDeleteFile = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteFile = null }) { Text("Cancel") }
            }
        )
    }

    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("Create Workspace Source File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPath,
                        onValueChange = { newPath = it },
                        label = { Text("File Path (e.g. orbit_game.ts or stage.html)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newLang,
                        onValueChange = { newLang = it },
                        label = { Text("Language (ts, html, kotlin, python, js)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cleanLang = newLang.ifBlank { "ts" }
                    val starter = when {
                        cleanLang.equals("ts", true) || cleanLang.equals("typescript", true) ->
                            ArkSdkCatalog.DEFAULT_TS_ARCADE_SOURCE
                        cleanLang.equals("html", true) ->
                            ArkEngineBuilder.generateDefaultProject(ArkCategory.MINI_APP, newPath.ifBlank { "Ark Bundle" }).htmlContent
                        else -> "// Created in AIO Ark Studio\n"
                    }
                    val defaultExt = if (cleanLang.equals("ts", true)) "ts" else if (cleanLang.equals("html", true)) "html" else "txt"
                    onCreateFile(workspaceId, newPath.ifBlank { "sketch.$defaultExt" }, cleanLang, starter)
                    newPath = ""
                    showNewFileDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
            }
        )
    }
}



@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuilderOutputCard(
    devAiResponse: String,
    extractedCode: String,
    activeFile: DevFileEntity?,
    onApplyToActive: (String) -> Unit,
    onSaveAsNewFile: (String) -> Unit,
    onOpenArkInStudio: (ArkProject) -> Unit
) {
    StudioCard {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (extractedCode.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activeFile != null) {
                        Button(
                            onClick = { onApplyToActive(extractedCode) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dev_apply_extracted_btn")
                        ) {
                            Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Apply to ${activeFile.path}")
                        }
                    }
                    OutlinedButton(
                        onClick = { onSaveAsNewFile(extractedCode) },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dev_save_extracted_new_btn")
                    ) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save as New File")
                    }
                }
            }
            MarkdownMessageContent(
                markdown = devAiResponse,
                onOpenArkInStudio = onOpenArkInStudio
            )
        }
    }
}
