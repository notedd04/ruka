package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.engine.ArkFlagshipTemplates
import com.example.engine.ArkProject
import com.example.engine.ArkProjectBundler
import com.example.engine.ArkSdkCatalog
import com.example.engine.BundledFileSpec
import com.example.engine.GameShowcasePreset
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

private val FENCED_CODE_REGEX = Regex(
    "```(?:aio-ark|aio(?![-\\w])|typescript|ts|html|kotlin|js|javascript|python)?\\s*([\\s\\S]*?)```",
    RegexOption.IGNORE_CASE
)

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
    devReasoning: String = "",
    devStageSummary: String? = null,
    devAuditReport: ArkAuditReport? = null,
    devHealAttempt: Int = 0,
    isDevBusy: Boolean,
    remoteStatus: String,
    remoteDefaultUrl: String,
    onSelectModel: (CatalogModel) -> Unit = {},
    onSaveFile: (DevFileEntity) -> Unit,
    onCreateFile: (workspaceId: String, path: String, language: String, content: String) -> Unit,
    onUpsertFiles: (workspaceId: String, specs: List<BundledFileSpec>) -> Unit = { ws, specs ->
        specs.forEach { onCreateFile(ws, it.path, it.language, it.content) }
    },
    onDeleteFile: (id: String) -> Unit = {},
    onRunCodeAssist: (prompt: String, activeFile: DevFileEntity?, model: CatalogModel) -> Unit,
    onStopCodeAssist: () -> Unit = {},
    onPingRemote: (String) -> Unit,
    requestedFileId: String? = null,
    onConsumeRequestedFileId: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0: Play Stage, 1: Code Editor, 2: AI Builder, 3: Companion
    // Preserve selected file across saves/Room list updates instead of snapping back to first()
    var selectedFileId by rememberSaveable { mutableStateOf<String?>(null) }
    val activeFile = remember(files, selectedFileId) {
        files.firstOrNull { it.id == selectedFileId } ?: files.firstOrNull()
    }
    var editorContent by remember(activeFile?.id) { mutableStateOf(activeFile?.content.orEmpty()) }
    val isDirty = activeFile != null && editorContent != activeFile.content

    var activePresetKey by remember { mutableStateOf("grand_metro") }
    var arkProject by remember {
        mutableStateOf(ArkFlagshipTemplates.buildGrandMetroProject())
    }
    var stageReloadNonce by remember { mutableIntStateOf(0) }
    var liveFps by remember { mutableIntStateOf(0) }
    var tallViewport by remember { mutableStateOf(false) }
    var showFullscreenStage by remember { mutableStateOf(false) }
    var showConsoleDrawer by remember { mutableStateOf(false) }
    var showAuditDrawer by remember { mutableStateOf(false) }
    var exportNotice by remember { mutableStateOf<String?>(null) }
    val consoleLogs = remember { mutableStateListOf<StageConsoleEntry>() }

    LaunchedEffect(requestedFileId, files) {
        val targetId = requestedFileId ?: return@LaunchedEffect
        val targetFile = files.firstOrNull { it.id == targetId } ?: return@LaunchedEffect
        selectedFileId = targetFile.id
        editorContent = targetFile.content
        val ext = targetFile.path.substringAfterLast('.', "").lowercase()
        val lang = targetFile.language.lowercase()
        val runnable = ext in setOf("aio", "html", "htm", "svg") ||
            lang in setOf("aio", "aio-ark", "html", "htm", "svg") ||
            targetFile.content.contains("<!doctype html", ignoreCase = true) ||
            targetFile.content.contains("<html", ignoreCase = true)
        if (runnable) {
            val cleanTitle = targetFile.path.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').ifBlank { "Creation" }
            arkProject = ArkEngineBuilder.buildHtmlBundle(
                kindRaw = "auto",
                title = cleanTitle,
                subtitle = "",
                rawCode = targetFile.content,
                langHint = targetFile.language.ifBlank { ext }
            )
            activePresetKey = "workspace"
            consoleLogs.clear()
            liveFps = 0
            stageReloadNonce++
        }
        activeTab = 1
        onConsumeRequestedFileId()
    }

    val workspacePaths = remember(files) { files.map { it.path }.toSet() }
    val isTsFile = remember(activeFile?.id, activeFile?.language, editorContent) {
        activeFile != null && (
            activeFile.path.endsWith(".ts", true) ||
                activeFile.language.equals("ts", true) ||
                activeFile.language.equals("typescript", true) ||
                ArkAuditEngine.looksLikeTypeScriptOrSdk(editorContent)
            )
    }
    val liveEditorAudit = remember(editorContent, isTsFile, workspacePaths) {
        if (isTsFile && editorContent.isNotBlank()) {
            ArkAuditEngine.auditTypeScript(editorContent, workspacePaths)
        } else null
    }

    fun launchWorkspaceBundle(preferredEntry: String? = null, openStageTab: Boolean = true) {
        val effectiveFiles = files.map { f ->
            if (f.id == activeFile?.id && isDirty) f.copy(content = editorContent) else f
        }
        if (activeFile != null && isDirty) {
            onSaveFile(activeFile.copy(content = editorContent))
        }
        val bundled = ArkProjectBundler.bundleWorkspace(
            files = effectiveFiles,
            projectTitle = "Workspace Build",
            preferredEntryPath = preferredEntry
        )
        activePresetKey = "workspace"
        arkProject = bundled.project
        consoleLogs.clear()
        liveFps = 0
        stageReloadNonce++
        exportNotice = "${bundled.auditReport.summary} · entry: ${bundled.entryPath}"
        if (openStageTab) activeTab = 0
    }

    var showNewFileDialog by remember { mutableStateOf(false) }
    var confirmDeleteFile by remember { mutableStateOf<DevFileEntity?>(null) }
    var newPath by remember { mutableStateOf("") }
    var newLang by remember { mutableStateOf("ts") }
    var assistPrompt by remember {
        mutableStateOf("Expand Grand Metro with a new heist mission, drift bonus cash multiplier, and garage repair bay using modular ```file:src/... blocks.")
    }
    var remoteUrl by remember(remoteDefaultUrl) { mutableStateOf(remoteDefaultUrl) }

    fun routeRuntimeErrorsToBuilder(errorText: String) {
        assistPrompt = buildString {
            append("Fix these runtime errors from the live preview while preserving all game features:\n\n")
            append(errorText)
            if (activeFile != null) {
                append("\n\nCheck ${activeFile.path} and output clean updated ```file:... or ```ts code.")
            }
        }
        activeTab = 2
    }

    val codingModels = remember(catalog, connectedProviderIds) {
        catalog.filter { ModelCapability.CODING in it.capabilities || it.isFree }
            .ifEmpty { catalog }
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

    val multiFileBlocks = remember(devAiResponse) {
        ArkProjectBundler.extractMultiFileBlocks(devAiResponse)
    }
    val extractedCodeBlock = remember(devAiResponse, multiFileBlocks) {
        if (multiFileBlocks.isNotEmpty()) ""
        else FENCED_CODE_REGEX.find(devAiResponse)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        Column(modifier = Modifier.fillMaxSize()) {
            SegmentedPillRow(
                items = listOf(
                    "stage" to "Stage",
                    "code" to "Code",
                    "builder" to "Builder",
                    "remote" to "Link"
                ),
                selectedIndex = activeTab,
                onSelect = { activeTab = it },
                testTagPrefix = "dev_tab"
            )

            val playStagePanel: @Composable (Modifier) -> Unit = { panelMod ->
                LazyColumn(
                    modifier = panelMod,
                    contentPadding = PaddingValues(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        StudioBannerHeader(
                            title = "Create Studio",
                            subtitle = "Multi-file TypeScript & HTML5/WebGL engine with 2.5D city worlds, vehicle physics, procedural SFX, analog controls, and publishable ZIP/PWA exports.",
                            badge = "ARK 2.0",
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
                                selected = activePresetKey == "grand_metro",
                                onClick = {
                                    activePresetKey = "grand_metro"
                                    arkProject = ArkFlagshipTemplates.buildGrandMetroProject()
                                    consoleLogs.clear()
                                    liveFps = 0
                                    exportNotice = null
                                    stageReloadNonce++
                                },
                                label = { Text("Grand Metro (GTA)") },
                                modifier = Modifier.testTag("ark_preset_grand_metro")
                            )
                            if (files.isNotEmpty()) {
                                FilterChip(
                                    selected = activePresetKey == "workspace",
                                    onClick = { launchWorkspaceBundle(openStageTab = false) },
                                    leadingIcon = { Icon(Icons.Outlined.Layers, null, Modifier.size(15.dp)) },
                                    label = { Text("Bundle Workspace (${files.size})") },
                                    modifier = Modifier.testTag("ark_bundle_workspace_chip")
                                )
                            }
                            FilterChip(
                                selected = activePresetKey == "pointscape",
                                onClick = {
                                    activePresetKey = "pointscape"
                                    arkProject = ArkEngineBuilder.buildHtmlBundle(
                                        kindRaw = "open_world",
                                        title = GameShowcasePreset.POINTSCAPE_ROOM.title,
                                        subtitle = "PointFlow 2D→3D Surface Field",
                                        rawCode = GameShowcasePreset.POINTSCAPE_ROOM.htmlContent,
                                        langHint = "html"
                                    )
                                    consoleLogs.clear()
                                    liveFps = 0
                                    exportNotice = null
                                    stageReloadNonce++
                                },
                                label = { Text("PointFlow Room 3D") },
                                modifier = Modifier.testTag("ark_preset_pointscape")
                            )
                            FilterChip(
                                selected = activePresetKey == "pointscape_pt",
                                onClick = {
                                    activePresetKey = "pointscape_pt"
                                    arkProject = ArkEngineBuilder.buildHtmlBundle(
                                        kindRaw = "open_world",
                                        title = GameShowcasePreset.POINTSCAPE_PT_HORROR.title,
                                        subtitle = "PointFlow 2D→3D Looping Corridor",
                                        rawCode = GameShowcasePreset.POINTSCAPE_PT_HORROR.htmlContent,
                                        langHint = "html"
                                    )
                                    consoleLogs.clear()
                                    liveFps = 0
                                    exportNotice = null
                                    stageReloadNonce++
                                },
                                label = { Text("Corridor P.T. (3D)") },
                                modifier = Modifier.testTag("ark_preset_pointscape_pt")
                            )
                            FilterChip(
                                selected = activePresetKey == "ts_orbital",
                                onClick = {
                                    activePresetKey = "ts_orbital"
                                    arkProject = ArkEngineBuilder.buildTypeScriptBundle(
                                        kindRaw = "game",
                                        title = "Neon Orbital Pulse (TS)",
                                        subtitle = "Bundled @aio/game + @aio/physics + @aio/motion",
                                        tsCode = ArkSdkCatalog.DEFAULT_TS_ARCADE_SOURCE
                                    )
                                    consoleLogs.clear()
                                    liveFps = 0
                                    exportNotice = null
                                    stageReloadNonce++
                                },
                                label = { Text("Neon Orbital (TS)") },
                                modifier = Modifier.testTag("ark_preset_ts_game")
                            )
                            com.example.engine.AioCreationCatalog.kinds
                                .filter { it.category != ArkCategory.OPEN_WORLD }
                                .map { it.category to it.sampleTitle }
                                .forEach { (cat, defaultTitle) ->
                                val key = cat.name.lowercase()
                                FilterChip(
                                    selected = activePresetKey == key,
                                    onClick = {
                                        activePresetKey = key
                                        arkProject = ArkEngineBuilder.generateDefaultProject(cat, defaultTitle)
                                        consoleLogs.clear()
                                        liveFps = 0
                                        exportNotice = null
                                        stageReloadNonce++
                                    },
                                    label = { Text(cat.label) },
                                    modifier = Modifier.testTag("ark_preset_$key")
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
                                            text = buildString {
                                                append(arkProject.description)
                                                if (liveFps > 0) append(" · $liveFps FPS")
                                            },
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val errCount = consoleLogs.count { it.level == "ERROR" }
                                        FilterChip(
                                            selected = showConsoleDrawer,
                                            onClick = { showConsoleDrawer = !showConsoleDrawer },
                                            leadingIcon = { Icon(Icons.Outlined.Terminal, null, Modifier.size(15.dp)) },
                                            label = {
                                                Text(
                                                    if (errCount > 0) "$errCount err" else "${consoleLogs.size}",
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            },
                                            modifier = Modifier.testTag("ark_console_toggle_btn")
                                        )
                                        IconButton(
                                            onClick = { showFullscreenStage = true },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("ark_fullscreen_btn")
                                        ) {
                                            Icon(Icons.Outlined.Fullscreen, contentDescription = "Fullscreen preview")
                                        }
                                        IconButton(
                                            onClick = {
                                                consoleLogs.clear()
                                                liveFps = 0
                                                stageReloadNonce++
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = "Reset preview")
                                        }
                                    }
                                }

                                androidx.compose.foundation.layout.BoxWithConstraints(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val adaptiveHeight = when {
                                        maxWidth < 340.dp -> if (tallViewport) 420.dp else 290.dp
                                        maxWidth < 460.dp -> if (tallViewport) 500.dp else 360.dp
                                        else -> if (tallViewport) 580.dp else 440.dp
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(adaptiveHeight),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        if (showFullscreenStage) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Running in fullscreen stage",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        } else {
                                            ArkWebStageView(
                                                project = arkProject,
                                                reloadNonce = stageReloadNonce,
                                                onConsoleLog = { entry ->
                                                    if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                                                    consoleLogs.add(entry)
                                                },
                                                onFpsUpdate = { liveFps = it },
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }

                                if (exportNotice != null) {
                                    Text(
                                        text = exportNotice.orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                AnimatedVisibility(visible = showConsoleDrawer) {
                                    val errors = consoleLogs.filter { it.level == "ERROR" }
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(
                                            1.dp,
                                            if (errors.isNotEmpty()) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                            else MaterialTheme.colorScheme.outlineVariant
                                        ),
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
                                                Text(
                                                    text = if (errors.isNotEmpty()) "Runtime Errors (${errors.size})" else "WebView Console",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (errors.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                                )
                                                Row {
                                                    if (errors.isNotEmpty()) {
                                                        TextButton(
                                                            onClick = {
                                                                val summary = errors.takeLast(6).joinToString("\n") {
                                                                    "[L${it.line}] ${it.message}"
                                                                }
                                                                routeRuntimeErrorsToBuilder(summary)
                                                            }
                                                        ) {
                                                            Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(14.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text("Fix with AI")
                                                        }
                                                    }
                                                    TextButton(onClick = { consoleLogs.clear() }) { Text("Clear") }
                                                }
                                            }
                                            if (consoleLogs.isEmpty()) {
                                                Text(
                                                    text = "No console output yet. Tap Fullscreen for analog stick & sandbox controls.",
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

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { showFullscreenStage = true },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Play Fullscreen")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (activePresetKey == "grand_metro") {
                                                onUpsertFiles(workspaceId, ArkFlagshipTemplates.grandMetroFiles())
                                                exportNotice = "Scaffolded 4 modular TS files (config, entities, hud, main) in workspace."
                                                if (!isWide) activeTab = 1
                                            } else {
                                                val safeName = ArkProjectBundler.slugify(arkProject.title)
                                                onCreateFile(workspaceId, "$safeName.html", "html", arkProject.htmlContent)
                                                if (!isWide) activeTab = 1
                                            }
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("ark_save_to_files_btn")
                                    ) {
                                        Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(if (activePresetKey == "grand_metro") "Scaffold 4-File Source" else "Edit in Code")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val sourceFiles = if (activePresetKey == "grand_metro" && files.none { it.path.endsWith("entities.ts") }) {
                                                ArkFlagshipTemplates.grandMetroFiles().map { spec ->
                                                    DevFileEntity(
                                                        id = spec.path,
                                                        workspaceId = workspaceId,
                                                        path = spec.path,
                                                        language = spec.language,
                                                        content = spec.content
                                                    )
                                                }
                                            } else files
                                            ArkProjectBundler.exportPublishableZip(
                                                context = context,
                                                title = arkProject.title,
                                                files = sourceFiles,
                                                bundledHtml = arkProject.htmlContent
                                            ).fold(
                                                onSuccess = { uri ->
                                                    exportNotice = "Exported publishable Web/PWA ZIP bundle."
                                                    runCatching {
                                                        ArkProjectBundler.shareExportedUri(
                                                            context = context,
                                                            uri = uri,
                                                            mimeType = "application/zip",
                                                            chooserTitle = "Export Publishable Web Game ZIP",
                                                            subject = "${arkProject.title} (Web/PWA Release)"
                                                        )
                                                    }
                                                },
                                                onFailure = { err ->
                                                    exportNotice = "ZIP export failed: ${err.localizedMessage}"
                                                }
                                            )
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("ark_export_zip_btn")
                                    ) {
                                        Icon(Icons.Outlined.Archive, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Publish ZIP")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            ArkProjectBundler.exportStandaloneHtml(
                                                context = context,
                                                title = arkProject.title,
                                                htmlContent = arkProject.htmlContent
                                            ).fold(
                                                onSuccess = { uri ->
                                                    exportNotice = "Exported standalone offline HTML file."
                                                    runCatching {
                                                        ArkProjectBundler.shareExportedUri(
                                                            context = context,
                                                            uri = uri,
                                                            mimeType = "text/html",
                                                            chooserTitle = "Share Standalone HTML Game",
                                                            subject = "${arkProject.title}.html"
                                                        )
                                                    }
                                                },
                                                onFailure = { err ->
                                                    exportNotice = "HTML export failed: ${err.localizedMessage}"
                                                }
                                            )
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("ark_export_html_btn")
                                    ) {
                                        Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Export HTML")
                                    }
                                    TextButton(
                                        onClick = { tallViewport = !tallViewport },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text(if (tallViewport) "Compact" else "Taller")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val codeEditorPanel: @Composable (Modifier) -> Unit = { panelMod ->
                Column(
                    modifier = panelMod.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                    if (activeFile != null && isDirty) {
                                        onSaveFile(activeFile.copy(content = editorContent))
                                    }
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
                        OutlinedButton(
                            onClick = {
                                onUpsertFiles(workspaceId, ArkFlagshipTemplates.grandMetroFiles())
                                exportNotice = "Added Grand Metro 4-file TypeScript project."
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("dev_scaffold_gta_btn")
                        ) {
                            Icon(Icons.Outlined.Layers, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+ GTA Starter")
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
                                        text = "${activeFile.path} · ${editorContent.lines().size} lines",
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
                                    activeFile.path.endsWith(".js", true) ||
                                    isTsFile
                                if (canRunInStage) {
                                    OutlinedButton(
                                        onClick = {
                                            val hasMultiModules = files.count {
                                                it.path.endsWith(".ts", true) || it.path.endsWith(".js", true)
                                            } > 1
                                            if (hasMultiModules && (isTsFile || activeFile.path.endsWith(".js", true))) {
                                                launchWorkspaceBundle(
                                                    preferredEntry = if (editorContent.contains("createStage(") || editorContent.contains("loop(")) activeFile.path else null,
                                                    openStageTab = !isWide
                                                )
                                            } else {
                                                val updated = activeFile.copy(content = editorContent)
                                                onSaveFile(updated)
                                                activePresetKey = "workspace"
                                                arkProject = if (isTsFile) {
                                                    ArkEngineBuilder.buildTypeScriptBundle(
                                                        kindRaw = "game",
                                                        title = activeFile.path,
                                                        subtitle = "In-App TypeScript @aio/* Bundle",
                                                        tsCode = editorContent
                                                    )
                                                } else {
                                                    ArkEngineBuilder.buildHtmlBundle(
                                                        kindRaw = "game",
                                                        title = activeFile.path,
                                                        subtitle = "Workspace HTML5 Game",
                                                        rawCode = editorContent
                                                    )
                                                }
                                                consoleLogs.clear()
                                                liveFps = 0
                                                stageReloadNonce++
                                                if (!isWide) activeTab = 0
                                            }
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.testTag("dev_run_in_stage_btn")
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (files.size > 1 && isTsFile) "Play All" else if (isTsFile) "Run TS" else "Run")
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
                                color = auditTint.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, auditTint.copy(alpha = 0.35f)),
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
                                    "@aio/game" to "\nimport { createStage, createInput, createCamera, loop, drawMinimap, saveSlot, loadSlot } from '@aio/game';\n",
                                    "@aio/world" to "\nimport { createCityMap, drawCity25D, getRoadWaypoint } from '@aio/world';\n",
                                    "@aio/physics" to "\nimport { createVehicle, stepVehicle, resolveCircleRect, createSpatialGrid } from '@aio/physics';\n",
                                    "@aio/audio" to "\nimport { createAudio, playSfx, setEngineRpm } from '@aio/audio';\n",
                                    "@aio/fx" to "\nimport { createParticles, emitBurst, stepParticles, drawParticles, drawDayNightOverlay } from '@aio/fx';\n",
                                    "@aio/motion" to "\nimport { spring, stepSpring, clamp, lerp } from '@aio/motion';\n"
                                )
                            } else {
                                listOf(
                                    "<canvas>" to "\n<canvas id=\"gameCanvas\"></canvas>\n",
                                    "RAF Loop" to "\n<script>\nfunction loop(t) {\n  requestAnimationFrame(loop);\n}\nrequestAnimationFrame(loop);\n</script>\n",
                                    "Console Log" to "\nconsole.log('Check:', Date.now());\n"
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
                    } else {
                        StudioCard {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("No source files yet", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Scaffold the 4-file Grand Metro GTA sandbox or create a blank TypeScript/HTML5 module.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { onUpsertFiles(workspaceId, ArkFlagshipTemplates.grandMetroFiles()) },
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text("Scaffold Grand Metro (4 TS files)")
                                }
                            }
                        }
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
                    val applyMultiFiles: (List<BundledFileSpec>, Boolean) -> Unit = { specs, runNow ->
                        onUpsertFiles(workspaceId, specs)
                        if (runNow) {
                            val merged = buildMap<String, BundledFileSpec> {
                                files.forEach { put(ArkProjectBundler.sanitizeRelativePath(it.path), BundledFileSpec(it.path, it.language, it.content)) }
                                specs.forEach { put(ArkProjectBundler.sanitizeRelativePath(it.path), it) }
                            }.values.toList()
                            val bundled = ArkProjectBundler.bundleSpecs(merged, "AI Game Build")
                            activePresetKey = "workspace"
                            arkProject = bundled.project
                            consoleLogs.clear()
                            liveFps = 0
                            stageReloadNonce++
                            exportNotice = "Applied ${specs.size} file(s) · ${bundled.auditReport.summary}"
                            activeTab = 0
                        } else {
                            exportNotice = "Saved ${specs.size} file(s) to workspace."
                            activeTab = 1
                        }
                    }

                    val builderControls: @Composable (Modifier) -> Unit = { colMod ->
                        LazyColumn(
                            modifier = colMod,
                            contentPadding = PaddingValues(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                VibrantStudioHeroBanner(
                                    title = "AI Creation Builder",
                                    subtitle = "Workspace: ${files.size} file(s) · Active: ${activeFile?.path ?: "None"} · ${selectedModel?.displayName ?: "Unavailable"}",
                                    badge = "MULTI-FILE ARCHITECT",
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
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        "GTA City Sandbox" to "Create a complete multi-file GTA-style open-world 2.5D city game (src/config.ts, src/world.ts, src/vehicles.ts, src/main.ts) using @aio/world, @aio/physics, @aio/audio, @aio/fx, and @aio/game with drivable cars, wanted stars, minimap, missions, and save slots.",
                                        "Add Weapons & Heist" to "Expand the active open-world project with a multi-stage bank heist mission, loot bag payout, garage repair shops, and weapon projectile system using ```file:src/... blocks.",
                                        "Street Drift Racer" to "Build a publishable neon midnight street racing game with 3 tracks, AI rivals, lap timer, nitro drift sparks, procedural engine audio, and persistent best times using @aio/* SDKs.",
                                        "3D First-Person Arena" to "Create a smooth 60 FPS single-file HTML5/WebGL raycasted 3D sci-fi arena shooter with minimap, touch dual-stick controls, enemies, and procedural Web Audio SFX."
                                    ).forEach { (chipLabel, templatePrompt) ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { assistPrompt = templatePrompt },
                                            label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                            item {
                                OutlinedTextField(
                                    value = assistPrompt,
                                    onValueChange = { assistPrompt = it },
                                    label = { Text("Build, Expand, or Debug Directive") },
                                    minLines = 3,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dev_assist_prompt_input")
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            selectedModel?.let { m ->
                                                onRunCodeAssist(assistPrompt, activeFile?.copy(content = editorContent), m)
                                            }
                                        },
                                        enabled = !isDevBusy && selectedModel != null && assistPrompt.isNotBlank(),
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.testTag("dev_run_assist_btn")
                                    ) {
                                        if (isDevBusy) {
                                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(
                                            when {
                                                isDevBusy && devHealAttempt > 0 -> "Auto-Repair ($devHealAttempt/2)..."
                                                isDevBusy -> "Building + Auditing..."
                                                else -> "Run AI Builder"
                                            }
                                        )
                                    }
                                    if (isDevBusy) {
                                        OutlinedButton(
                                            onClick = onStopCodeAssist,
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.testTag("dev_stop_assist_btn")
                                        ) {
                                            Icon(Icons.Outlined.Stop, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Stop")
                                        }
                                    }
                                }
                                if (devReasoning.isNotBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    com.example.ui.components.ReasoningStatusHeader(
                                        reasoningTrace = devReasoning,
                                        streamingContent = devAiResponse,
                                        isStreaming = isDevBusy,
                                        messageKey = "dev_ai_builder"
                                    )
                                }
                                if (!devStageSummary.isNullOrBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    val tokens = LocalAioVisualTokens.current
                                    Surface(
                                        color = tokens.freeBadge.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, tokens.freeBadge.copy(alpha = 0.36f)),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = devStageSummary,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = tokens.freeBadge,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                if (devAuditReport != null) {
                                    Spacer(Modifier.height(10.dp))
                                    val tokens = LocalAioVisualTokens.current
                                    val badgeColor = if (devAuditReport.passed) tokens.freeBadge else MaterialTheme.colorScheme.error
                                    Surface(
                                        color = badgeColor.copy(alpha = 0.10f),
                                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.36f)),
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
                                        multiFileBlocks = multiFileBlocks,
                                        extractedCode = extractedCodeBlock,
                                        activeFile = activeFile,
                                        onApplyMultiFiles = applyMultiFiles,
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
                                            activePresetKey = "workspace"
                                            arkProject = proj
                                            consoleLogs.clear()
                                            liveFps = 0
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
                                            multiFileBlocks = multiFileBlocks,
                                            extractedCode = extractedCodeBlock,
                                            activeFile = activeFile,
                                            onApplyMultiFiles = applyMultiFiles,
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
                                                activePresetKey = "workspace"
                                                arkProject = proj
                                                consoleLogs.clear()
                                                liveFps = 0
                                                stageReloadNonce++
                                                activeTab = 0
                                            }
                                        )
                                    }
                                } else {
                                    item {
                                        StudioCard {
                                            Text(
                                                text = "Generated multi-file game architectures, debugging fixes, and finished creations appear here side by side.",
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
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                liveFps = 0
                stageReloadNonce++
            },
            onFixErrorsWithAi = { errSummary ->
                routeRuntimeErrorsToBuilder(errSummary)
            },
            onDismiss = { showFullscreenStage = false }
        )
    }

    confirmDeleteFile?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteFile = null },
            title = { Text("Delete ${target.path}?") },
            text = { Text("This removes the file from your local workspace.", style = MaterialTheme.typography.bodySmall) },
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
                        label = { Text("File Path (e.g. src/missions.ts or index.html)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newLang,
                        onValueChange = { newLang = it },
                        label = { Text("Language (ts, js, html, css, json)") },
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
                            ArkEngineBuilder.generateDefaultProject(ArkCategory.GAME, newPath.ifBlank { "Ark Bundle" }).htmlContent
                        cleanLang.equals("json", true) -> "{\n  \"version\": 1\n}\n"
                        else -> "// Created in AIO Create\n"
                    }
                    val defaultExt = when (cleanLang.lowercase()) {
                        "ts", "typescript" -> "ts"
                        "js", "javascript" -> "js"
                        "html", "htm" -> "html"
                        "css" -> "css"
                        "json" -> "json"
                        else -> "txt"
                    }
                    onCreateFile(workspaceId, newPath.ifBlank { "src/module.$defaultExt" }, cleanLang, starter)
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
    multiFileBlocks: List<BundledFileSpec>,
    extractedCode: String,
    activeFile: DevFileEntity?,
    onApplyMultiFiles: (List<BundledFileSpec>, runNow: Boolean) -> Unit,
    onApplyToActive: (String) -> Unit,
    onSaveAsNewFile: (String) -> Unit,
    onOpenArkInStudio: (ArkProject) -> Unit
) {
    StudioCard {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (multiFileBlocks.isNotEmpty()) {
                Text(
                    text = "Multi-file package ready (${multiFileBlocks.size} files: ${multiFileBlocks.joinToString { it.path }})",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = { onApplyMultiFiles(multiFileBlocks, true) },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dev_apply_multifile_play_btn")
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Apply All & Play (${multiFileBlocks.size})")
                    }
                    OutlinedButton(
                        onClick = { onApplyMultiFiles(multiFileBlocks, false) },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Save Files to Editor")
                    }
                }
            } else if (extractedCode.isNotBlank()) {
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
