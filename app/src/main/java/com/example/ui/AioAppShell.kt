package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Biotech
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.ModelTraining
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.ProviderId
import com.example.core.security.authStateFlow
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.FloatingStudiosSheet
import com.example.ui.components.KineticIntroOverlay
import com.example.ui.components.LocalExtendedVisuals
import com.example.ui.components.ProviderSetupSheet
import com.example.ui.components.StudioIconKind
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CreativeStudioScreen
import com.example.ui.screens.DevToolkitScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.KnowledgeScreen
import com.example.ui.screens.LanguageStudioScreen
import com.example.ui.screens.ModelLibraryScreen
import com.example.ui.screens.ResearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UniversalVoiceCallOverlay
import com.example.ui.screens.WorkflowScreen
import com.example.ui.screens.WorkspacesScreen
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.aioGlow
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.CreativeViewModel
import com.example.viewmodel.MainWorkspaceViewModel
import com.example.viewmodel.StudiosViewModel
import com.example.viewmodel.SyncStatusUi
import com.example.voice.VoiceCallPhase
import com.example.voice.VoiceCallSessionCoordinator
import com.example.voice.VoiceCallUiState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class StudioNavDestination(
    val route: String,
    val label: String,
    val shortLabel: String,
    val icon: ImageVector,
    val inWideRail: Boolean = false
)

@Composable
fun AioAppShell(
    mainViewModel: MainWorkspaceViewModel,
    chatViewModel: ChatViewModel,
    creativeViewModel: CreativeViewModel,
    studiosViewModel: StudiosViewModel,
    voiceCoordinator: VoiceCallSessionCoordinator
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    var showIntro by rememberSaveable { mutableStateOf(true) }
    var showStudiosSheet by remember { mutableStateOf(false) }
    var setupProviderTarget by remember { mutableStateOf<ProviderId?>(null) }
    var canDrawOverlay by remember { mutableStateOf(voiceCoordinator.canDrawSystemOverlay()) }
    var showOverlayPromptDialog by remember { mutableStateOf(false) }
    var dismissedOverlayPrompt by rememberSaveable { mutableStateOf(false) }

    val preferences by mainViewModel.preferences.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner, preferences.systemOverlayEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDrawOverlay = voiceCoordinator.canDrawSystemOverlay()
                voiceCoordinator.syncOverlayService(preferences.systemOverlayEnabled)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val destinations = remember {
        listOf(
            StudioNavDestination("chat", "Chat", "Chat", Icons.AutoMirrored.Outlined.Chat, true),
            StudioNavDestination("creative", "Creative Studio", "Create", Icons.Outlined.Palette, true),
            StudioNavDestination("models", "AI Models", "Models", Icons.Outlined.ModelTraining, true),
            StudioNavDestination("research", "Web Research", "Research", Icons.Outlined.Biotech, true),
            StudioNavDestination("dev", "Ark Studio", "Ark", Icons.Outlined.Code, true),
            StudioNavDestination("workspaces", "Projects", "Projects", Icons.Outlined.FolderCopy),
            StudioNavDestination("language", "Language", "Lang", Icons.Outlined.Code, true),
            StudioNavDestination("knowledge", "Knowledge Graph", "Graph", Icons.Outlined.Hub),
            StudioNavDestination("workflows", "Workflows", "Flows", Icons.Outlined.AccountTree, true),
            StudioNavDestination("extensions", "Extensions", "Add-ons", Icons.Outlined.Extension),
            StudioNavDestination("settings", "Settings", "Settings", Icons.Outlined.Settings),
            StudioNavDestination("home", "Hub", "Hub", Icons.Outlined.Home)
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "chat"

    fun navigateTo(route: String) {
        if (route == currentRoute) return
        if (route == "chat") {
            val popped = navController.popBackStack("chat", inclusive = false)
            if (!popped) {
                navController.navigate("chat") {
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(route) {
                popUpTo("chat") {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val workspaces by mainViewModel.workspaces.collectAsStateWithLifecycle()
    val collections by mainViewModel.collections.collectAsStateWithLifecycle()
    val extensions by mainViewModel.extensions.collectAsStateWithLifecycle()
    val proactiveJobs by mainViewModel.proactiveJobs.collectAsStateWithLifecycle()
    val keyStatuses by mainViewModel.keyStatuses.collectAsStateWithLifecycle()
    val catalog by mainViewModel.catalog.collectAsStateWithLifecycle()
    val providerHealth by mainViewModel.providerHealth.collectAsStateWithLifecycle()
    val connectedProviderIds by mainViewModel.connectedProviderIds.collectAsStateWithLifecycle()
    val isRefreshingCatalog by mainViewModel.isRefreshingCatalog.collectAsStateWithLifecycle()
    val catalogError by mainViewModel.catalogError.collectAsStateWithLifecycle()
    val syncStatus by mainViewModel.syncStatus.collectAsStateWithLifecycle()
    val availableDeviceVoices by mainViewModel.availableDeviceVoices.collectAsStateWithLifecycle()
    val activeVoiceLabel by mainViewModel.activeVoiceLabel.collectAsStateWithLifecycle()
    val puterDiagnostics by mainViewModel.puterDiagnostics.collectAsStateWithLifecycle()
    val isProbingPuter by mainViewModel.isProbingPuter.collectAsStateWithLifecycle()

    val currentUser by remember { com.example.core.security.safeFirebaseUserFlow(context) }.collectAsStateWithLifecycle(com.example.core.security.safeCurrentFirebaseUser(context))
    var lastAutoSyncedUid by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(currentUser?.uid) {
        val uid = currentUser?.uid
        if (!uid.isNullOrBlank() && uid != lastAutoSyncedUid) {
            lastAutoSyncedUid = uid
            mainViewModel.triggerCloudSync()
        } else if (uid == null) {
            lastAutoSyncedUid = null
        }
    }

    val conversations by chatViewModel.conversations.collectAsStateWithLifecycle()
    val activeConvId by chatViewModel.activeConversationId.collectAsStateWithLifecycle()
    val activeMessages by chatViewModel.activeMessages.collectAsStateWithLifecycle()
    val selectedModelId by chatViewModel.selectedModelId.collectAsStateWithLifecycle()
    val selectedProviderId by chatViewModel.selectedProviderId.collectAsStateWithLifecycle()
    val searchGrounding by chatViewModel.searchGroundingEnabled.collectAsStateWithLifecycle()
    val highThinking by chatViewModel.highThinkingEnabled.collectAsStateWithLifecycle()
    val streamingContent by chatViewModel.streamingContent.collectAsStateWithLifecycle()
    val streamingReasoning by chatViewModel.streamingReasoning.collectAsStateWithLifecycle()
    val isGenerating by chatViewModel.isGenerating.collectAsStateWithLifecycle()
    val chatError by chatViewModel.chatError.collectAsStateWithLifecycle()
    val compactionNotice by chatViewModel.compactionNotice.collectAsStateWithLifecycle()
    val pendingAttachments by chatViewModel.pendingAttachments.collectAsStateWithLifecycle()
    val customInstructions by chatViewModel.customInstructions.collectAsStateWithLifecycle()
    val includeKnowledge by chatViewModel.includeWorkspaceKnowledge.collectAsStateWithLifecycle()
    val isRecordingChatAudio by chatViewModel.isRecordingAudio.collectAsStateWithLifecycle()
    val transcribedDraft by chatViewModel.transcribedDraft.collectAsStateWithLifecycle()
    val voiceCallState by chatViewModel.voiceCallState.collectAsStateWithLifecycle()
    val compareResults by chatViewModel.compareResults.collectAsStateWithLifecycle()

    val creativeOpState by creativeViewModel.opState.collectAsStateWithLifecycle()
    val creativeAssets by creativeViewModel.assets.collectAsStateWithLifecycle()
    val isRecordingCreativeMic by creativeViewModel.isRecordingMic.collectAsStateWithLifecycle()
    val creativePlayingPath by creativeViewModel.playingFilePath.collectAsStateWithLifecycle()

    val devFiles by studiosViewModel.devFiles.collectAsStateWithLifecycle()
    val devAiResponse by studiosViewModel.devAiResponse.collectAsStateWithLifecycle()
    val devAuditReport by studiosViewModel.devAuditReport.collectAsStateWithLifecycle()
    val devHealAttempt by studiosViewModel.devHealAttempt.collectAsStateWithLifecycle()
    val isDevBusy by studiosViewModel.isDevBusy.collectAsStateWithLifecycle()
    val remoteStatus by studiosViewModel.remoteStatus.collectAsStateWithLifecycle()
    val researchReport by studiosViewModel.researchReport.collectAsStateWithLifecycle()
    val researchCitations by studiosViewModel.researchCitations.collectAsStateWithLifecycle()
    val isResearching by studiosViewModel.isResearching.collectAsStateWithLifecycle()
    val languageSource by studiosViewModel.languageSource.collectAsStateWithLifecycle()
    val languageInput by studiosViewModel.languageInput.collectAsStateWithLifecycle()
    val languageExecution by studiosViewModel.languageExecution.collectAsStateWithLifecycle()
    val isLanguageRunning by studiosViewModel.isLanguageRunning.collectAsStateWithLifecycle()
    val isLanguageSynthesizing by studiosViewModel.isLanguageSynthesizing.collectAsStateWithLifecycle()
    val knowledgeNodes by studiosViewModel.knowledgeNodes.collectAsStateWithLifecycle()
    val knowledgeEdges by studiosViewModel.knowledgeEdges.collectAsStateWithLifecycle()
    val workflows by studiosViewModel.workflows.collectAsStateWithLifecycle()
    val workflowSteps by studiosViewModel.workflowSteps.collectAsStateWithLifecycle()
    val isWorkflowRunning by studiosViewModel.isWorkflowRunning.collectAsStateWithLifecycle()
    val pendingApproval by studiosViewModel.pendingApproval.collectAsStateWithLifecycle()

    LaunchedEffect(voiceCallState.isOpen) {
        if (voiceCallState.isOpen) {
            chatViewModel.loadDeviceVoices()
        }
    }

    val activeWorkspace = remember(workspaces, preferences.activeWorkspaceId) {
        workspaces.firstOrNull { it.id == preferences.activeWorkspaceId } ?: workspaces.firstOrNull()
    }
    val workspaceKnowledgeSummary = remember(knowledgeNodes, preferences.activeWorkspaceId) {
        knowledgeNodes.filter { it.workspaceId == preferences.activeWorkspaceId }
            .take(5)
            .joinToString("\n") { "[${it.kind}/${it.verificationStatus}] ${it.title}: ${it.body.take(160)}" }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        chatViewModel.startVoiceCall(
            workspaceId = preferences.activeWorkspaceId,
            workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
            knowledgeContextSummary = workspaceKnowledgeSummary,
            catalog = catalog
        )
    }

    fun startVoiceCallWithNotificationCheck() {
        val needsNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsNotif) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            chatViewModel.startVoiceCall(
                workspaceId = preferences.activeWorkspaceId,
                workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                knowledgeContextSummary = workspaceKnowledgeSummary,
                catalog = catalog
            )
        }
    }

    fun handleMinimizeVoiceCall() {
        val allowed = voiceCoordinator.canDrawSystemOverlay()
        canDrawOverlay = allowed
        if (preferences.systemOverlayEnabled && !allowed && !dismissedOverlayPrompt) {
            showOverlayPromptDialog = true
        } else {
            chatViewModel.setVoiceCallMinimized(true)
        }
    }

    BackHandler(enabled = currentRoute != "chat") {
        navigateTo("chat")
    }

    val tokens = LocalAioVisualTokens.current

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = if (preferences.extendedVisuals) tokens.glassSurface.copy(alpha = 0.88f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        Spacer(Modifier.size(8.dp))
                        destinations.filter { it.inWideRail }.forEach { dest ->
                            NavigationRailItem(
                                selected = currentRoute == dest.route,
                                onClick = { navigateTo(dest.route) },
                                icon = { Icon(dest.icon, dest.shortLabel) },
                                label = { Text(dest.shortLabel) }
                            )
                        }
                        NavigationRailItem(
                            selected = showStudiosSheet,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            },
                            icon = { Icon(Icons.Outlined.Apps, "All Tools") },
                            label = { Text("Tools") }
                        )
                        Spacer(Modifier.weight(1f))
                        NavigationRailItem(
                            selected = currentRoute == "settings",
                            onClick = { navigateTo("settings") },
                            icon = { Icon(Icons.Outlined.Settings, "Settings") },
                            label = { Text("Settings") }
                        )
                    }
                }

                // Stable container bounds: studio top bars & nav padding live inside each destination so transitions never jump
                NavHost(
                    navController = navController,
                    startDestination = "chat",
                    enterTransition = {
                        fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 28 }
                    },
                    exitTransition = { fadeOut(tween(150, easing = FastOutSlowInEasing)) },
                    popEnterTransition = {
                        fadeIn(tween(200, easing = FastOutSlowInEasing))
                    },
                    popExitTransition = {
                        fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 28 }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    composable("chat") {
                        ChatScreen(
                            conversations = conversations,
                            activeConversationId = activeConvId,
                            messages = activeMessages,
                            catalog = catalog,
                            selectedModelId = selectedModelId,
                            selectedProviderId = selectedProviderId,
                            connectedProviderIds = connectedProviderIds,
                            searchGroundingEnabled = searchGrounding,
                            highThinkingEnabled = highThinking,
                            streamingContent = streamingContent,
                            streamingReasoning = streamingReasoning,
                            isGenerating = isGenerating,
                            chatError = chatError,
                            compactionNotice = compactionNotice,
                            pendingAttachments = pendingAttachments,
                            customInstructions = customInstructions,
                            includeWorkspaceKnowledge = includeKnowledge,
                            workspaceName = activeWorkspace?.name ?: "Default",
                            workspacePrompt = activeWorkspace?.systemInstructions.orEmpty(),
                            knowledgeContextSummary = workspaceKnowledgeSummary,
                            knowledgeCount = knowledgeNodes.size,
                            workspaceId = preferences.activeWorkspaceId,
                            requirePaidApproval = preferences.requirePaidApproval,
                            isRecordingAudio = isRecordingChatAudio,
                            transcribedDraft = transcribedDraft,
                            voiceCallState = voiceCallState,
                            compareResults = compareResults,
                            showStudiosTrigger = !isWideScreen,
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            },
                            onSelectConversation = { chatViewModel.selectConversation(it) },
                            onNewConversation = { chatViewModel.startNewConversation(preferences.activeWorkspaceId) },
                            onPinConversation = { chatViewModel.pinConversation(it) },
                            onRenameConversation = { c, title -> chatViewModel.renameConversation(c, title) },
                            onDeleteConversation = { chatViewModel.deleteConversation(it) },
                            onSelectModel = { model ->
                                chatViewModel.selectModel(model)
                                mainViewModel.recordRecentModel(model)
                            },
                            onToggleSearchGrounding = { chatViewModel.toggleSearchGrounding() },
                            onToggleHighThinking = { chatViewModel.toggleHighThinking() },
                            onSetCustomInstructions = { chatViewModel.setCustomInstructions(it) },
                            onSetIncludeKnowledge = { chatViewModel.setIncludeWorkspaceKnowledge(it) },
                            onAddAttachment = { chatViewModel.addAttachment(it) },
                            onRemoveAttachment = { chatViewModel.removeAttachment(it) },
                            onSendMessage = { text ->
                                chatViewModel.sendMessage(
                                    userText = text,
                                    workspaceId = preferences.activeWorkspaceId,
                                    workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                    knowledgeContextSummary = workspaceKnowledgeSummary,
                                    catalog = catalog
                                )
                            },
                            onRegenerate = {
                                chatViewModel.regenerateLastResponse(
                                    workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                    knowledgeContextSummary = workspaceKnowledgeSummary,
                                    catalog = catalog
                                )
                            },
                            onEditAndResend = { msg, txt ->
                                chatViewModel.editAndResend(
                                    message = msg,
                                    newContent = txt,
                                    workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                    knowledgeContextSummary = workspaceKnowledgeSummary,
                                    catalog = catalog
                                )
                            },
                            onStopGeneration = { chatViewModel.stopGeneration() },
                            onSpeakTts = { chatViewModel.speakMessageTts(it) },
                            onStartMic = { chatViewModel.startMicRecording() },
                            onStopMicAndTranscribe = { chatViewModel.stopMicAndTranscribe() },
                            onConsumeTranscribedDraft = { chatViewModel.consumeTranscribedDraft() },
                            onStartVoiceCall = { startVoiceCallWithNotificationCheck() },
                            onExpandVoiceCall = { chatViewModel.setVoiceCallMinimized(false) },
                            onRunCompare = { prompt, models ->
                                chatViewModel.runMultiModelComparison(
                                    prompt = prompt,
                                    models = models,
                                    systemPrompt = activeWorkspace?.systemInstructions.orEmpty()
                                )
                            },
                            onExportMarkdown = { c, msgs -> chatViewModel.exportConversationMarkdown(c, msgs) },
                            onDismissError = { chatViewModel.clearError() },
                            onOpenArkInStudio = { proj ->
                                val slug = proj.title.lowercase()
                                    .replace(Regex("[^a-z0-9]+"), "_")
                                    .trim('_')
                                    .ifBlank { "ark_scene" }
                                studiosViewModel.createDevFile(
                                    workspaceId = preferences.activeWorkspaceId,
                                    path = "${slug}.html",
                                    language = "html",
                                    content = proj.htmlContent
                                )
                                navigateTo("dev")
                            },
                            onRunLanguageCode = { code ->
                                studiosViewModel.openScriptInLanguage(code)
                                navigateTo("language")
                            }
                        )
                    }

                    composable("home") {
                        StudioScreenFrame(
                            title = "Overview",
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            HomeScreen(
                                workspaces = workspaces,
                                activeWorkspaceId = preferences.activeWorkspaceId,
                                conversations = conversations,
                                catalog = catalog,
                                providerHealth = providerHealth,
                                proactiveJobs = proactiveJobs,
                                signedInEmail = currentUser?.email ?: currentUser?.uid,
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                connectedProviderIds = connectedProviderIds,
                                onSelectModel = { model ->
                                    chatViewModel.selectModel(model)
                                    mainViewModel.recordRecentModel(model)
                                },
                                onSelectWorkspace = { mainViewModel.setActiveWorkspace(it) },
                                onQuickLaunchPrompt = { prompt, model ->
                                    if (model != null) {
                                        chatViewModel.selectModel(model)
                                        mainViewModel.recordRecentModel(model)
                                    }
                                    chatViewModel.startNewConversation(preferences.activeWorkspaceId)
                                    chatViewModel.sendMessage(
                                        userText = prompt,
                                        workspaceId = preferences.activeWorkspaceId,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                    navigateTo("chat")
                                },
                                onOpenConversation = { conv ->
                                    chatViewModel.selectConversation(conv)
                                    navigateTo("chat")
                                },
                                onNavigate = { route -> navigateTo(route) }
                            )
                        }
                    }

                    composable("models") {
                        StudioScreenFrame(
                            title = "AI Models",
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            ModelLibraryScreen(
                                catalog = catalog,
                                providerHealth = providerHealth,
                                collections = collections,
                                isRefreshing = isRefreshingCatalog,
                                catalogError = catalogError,
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                onRefreshCatalog = { mainViewModel.refreshCatalog(true) },
                                onUseModelInChat = { model ->
                                    chatViewModel.selectModel(model)
                                    mainViewModel.recordRecentModel(model)
                                    navigateTo("chat")
                                },
                                onToggleFavorite = { mainViewModel.toggleFavoriteModel(it) },
                                onCreateCollection = { name, desc ->
                                    mainViewModel.createModelCollection(name, desc, emptyList())
                                },
                                onAddModelToCollection = { col, mid ->
                                    mainViewModel.addModelToCollection(col, mid)
                                },
                                onOpenProviderSetup = { pid -> setupProviderTarget = pid }
                            )
                        }
                    }

                    composable("dev") {
                        StudioScreenFrame(
                            title = "Ark Studio & Code",
                            isVoiceCallMinimized = voiceCallState.isOpen && voiceCallState.isMinimized,
                            isVoiceMuted = voiceCallState.isMuted,
                            onExpandVoiceCall = { chatViewModel.setVoiceCallMinimized(false) },
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            DevToolkitScreen(
                                files = devFiles,
                                workspaceId = preferences.activeWorkspaceId,
                                catalog = catalog,
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                connectedProviderIds = connectedProviderIds,
                                devAiResponse = devAiResponse,
                                devAuditReport = devAuditReport,
                                devHealAttempt = devHealAttempt,
                                isDevBusy = isDevBusy,
                                remoteStatus = remoteStatus,
                                remoteDefaultUrl = activeWorkspace?.remoteEndpoint.orEmpty().ifBlank { preferences.remoteCompanionUrl },
                                onSelectModel = { model ->
                                    chatViewModel.selectModel(model)
                                    mainViewModel.recordRecentModel(model)
                                },
                                onSaveFile = { studiosViewModel.saveDevFile(it) },
                                onCreateFile = { ws, path, lang, content ->
                                    studiosViewModel.createDevFile(ws, path, lang, content)
                                },
                                onDeleteFile = { studiosViewModel.deleteDevFile(it) },
                                onRunCodeAssist = { prompt, file, model ->
                                    studiosViewModel.runCodeAssist(prompt, file, model)
                                },
                                onPingRemote = { studiosViewModel.pingRemoteCompanion(it) }
                            )
                        }
                    }

                    composable("creative") {
                        StudioScreenFrame(
                            title = "Creative Studio",
                            isVoiceCallMinimized = voiceCallState.isOpen && voiceCallState.isMinimized,
                            isVoiceMuted = voiceCallState.isMuted,
                            onExpandVoiceCall = { chatViewModel.setVoiceCallMinimized(false) },
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            CreativeStudioScreen(
                                opState = creativeOpState,
                                assets = creativeAssets,
                                isRecordingMic = isRecordingCreativeMic,
                                playingFilePath = creativePlayingPath,
                                onGenerateOrEditImage = { prompt, engine, puterModel, res, ar, src ->
                                    creativeViewModel.generateOrEditImage(
                                        workspaceId = preferences.activeWorkspaceId,
                                        prompt = prompt,
                                        engine = engine,
                                        puterModelId = puterModel,
                                        resolution = res,
                                        aspectRatio = ar,
                                        sourceBitmap = src
                                    )
                                },
                                onSynthesizeTts = { text, style, voiceEngine, puterPreset ->
                                    creativeViewModel.synthesizeTts(
                                        workspaceId = preferences.activeWorkspaceId,
                                        text = text,
                                        styleLabel = style,
                                        voiceEngine = voiceEngine,
                                        puterPreset = puterPreset
                                    )
                                },
                                onStartMic = { creativeViewModel.startMicTranscription() },
                                onStopAndTranscribeMic = { creativeViewModel.stopAndTranscribeMic() },
                                onTogglePlayAudio = { creativeViewModel.togglePlayAudioPath(it) },
                                onSaveTranscript = { creativeViewModel.saveTranscriptToVault(preferences.activeWorkspaceId, it) },
                                onSavePuterToken = { token ->
                                    mainViewModel.saveApiKey(com.example.core.security.SecretProviderKey.PUTER_TOKEN, token)
                                },
                                onDeleteAsset = { creativeViewModel.deleteAsset(it) }
                            )
                        }
                    }

                    composable("workspaces") {
                        StudioScreenFrame(
                            title = "Projects",
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            WorkspacesScreen(
                                workspaces = workspaces,
                                activeWorkspaceId = preferences.activeWorkspaceId,
                                onSelectWorkspace = { mainViewModel.setActiveWorkspace(it) },
                                onSaveWorkspace = { id, name, desc, inst, projectTarget, remote ->
                                    mainViewModel.createOrUpdateWorkspace(id, name, desc, inst, projectTarget, remote)
                                },
                                onDeleteWorkspace = { mainViewModel.deleteWorkspace(it) },
                                onExportBundle = { mainViewModel.exportAllWorkspacesJson() },
                                onImportBundle = { mainViewModel.importWorkspaceFromJson(it) }
                            )
                        }
                    }

                    composable("research") {
                        StudioScreenFrame(
                            title = "Web Research",
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            ResearchScreen(
                                catalog = catalog,
                                workspaceId = preferences.activeWorkspaceId,
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                connectedProviderIds = connectedProviderIds,
                                researchReport = researchReport,
                                citations = researchCitations,
                                isResearching = isResearching,
                                onSelectModel = { model ->
                                    chatViewModel.selectModel(model)
                                    mainViewModel.recordRecentModel(model)
                                },
                                onRunResearch = { q, model ->
                                    studiosViewModel.runGroundedResearch(q, preferences.activeWorkspaceId, model)
                                },
                                onSaveFindingToKnowledge = { title, body, cites ->
                                    val src = cites.firstOrNull()?.url ?: "Search-Grounded Research"
                                    studiosViewModel.addKnowledgeNode(
                                        workspaceId = preferences.activeWorkspaceId,
                                        kind = "CLAIM",
                                        title = title,
                                        body = body,
                                        sourceOrigin = src,
                                        verificationStatus = "PROPOSED",
                                        tagsCsv = "research,grounded"
                                    )
                                }
                            )
                        }
                    }

                    composable("language") {
                        StudioScreenFrame(
                            title = "Language",
                            isVoiceCallMinimized = voiceCallState.isOpen && voiceCallState.isMinimized,
                            isVoiceMuted = voiceCallState.isMuted,
                            onExpandVoiceCall = { chatViewModel.setVoiceCallMinimized(false) },
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            LanguageStudioScreen(
                                source = languageSource,
                                initialInput = languageInput,
                                executionState = languageExecution,
                                isRunning = isLanguageRunning,
                                isSynthesizing = isLanguageSynthesizing,
                                catalog = catalog,
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                connectedProviderIds = connectedProviderIds,
                                onSelectModel = { model ->
                                    chatViewModel.selectModel(model)
                                    mainViewModel.recordRecentModel(model)
                                },
                                onSourceChange = { studiosViewModel.setLanguageSource(it) },
                                onInputChange = { studiosViewModel.setLanguageInput(it) },
                                onLoadTemplate = { studiosViewModel.loadLanguageTemplate(it) },
                                onRunScript = {
                                    studiosViewModel.runLanguageScript(preferences.activeWorkspaceId, catalog)
                                },
                                onStopScript = { studiosViewModel.stopLanguageScript() },
                                onSynthesizeScript = { goal, model ->
                                    studiosViewModel.synthesizeLanguageScript(goal, model)
                                },
                                onSaveScriptToFiles = { name, code ->
                                    studiosViewModel.createDevFile(
                                        workspaceId = preferences.activeWorkspaceId,
                                        path = name,
                                        language = "aio",
                                        content = code
                                    )
                                    navigateTo("dev")
                                }
                            )
                        }
                    }

                    composable("knowledge") {
                        StudioScreenFrame(
                            title = "Saved Notes",
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            KnowledgeScreen(
                                nodes = knowledgeNodes,
                                edges = knowledgeEdges,
                                workspaceId = preferences.activeWorkspaceId,
                                onAddNode = { kind, title, body, src, status, tags ->
                                    studiosViewModel.addKnowledgeNode(preferences.activeWorkspaceId, kind, title, body, src, status, tags)
                                },
                                onConnectNodes = { from, to, rel ->
                                    studiosViewModel.connectKnowledgeNodes(preferences.activeWorkspaceId, from, to, rel)
                                },
                                onDeleteNode = { studiosViewModel.deleteKnowledgeNode(it) }
                            )
                        }
                    }

                    composable("workflows") {
                        StudioScreenFrame(
                            title = "Automations",
                            isVoiceCallMinimized = voiceCallState.isOpen && voiceCallState.isMinimized,
                            isVoiceMuted = voiceCallState.isMuted,
                            onExpandVoiceCall = { chatViewModel.setVoiceCallMinimized(false) },
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            WorkflowScreen(
                                workflows = workflows,
                                catalog = catalog,
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                connectedProviderIds = connectedProviderIds,
                                steps = workflowSteps,
                                isRunning = isWorkflowRunning,
                                pendingApproval = pendingApproval,
                                onSelectModel = { model ->
                                    chatViewModel.selectModel(model)
                                    mainViewModel.recordRecentModel(model)
                                },
                                onCreateWorkflow = { name, desc ->
                                    studiosViewModel.createWorkflow(preferences.activeWorkspaceId, name, desc)
                                },
                                onCreateFromTemplate = { tpl ->
                                    studiosViewModel.createWorkflowFromTemplate(preferences.activeWorkspaceId, tpl)
                                },
                                onAddNode = { wf, type, title, cfg ->
                                    studiosViewModel.addNodeToWorkflow(wf, type, title, cfg)
                                },
                                onMoveNode = { wf, idx, delta ->
                                    studiosViewModel.moveWorkflowNode(wf, idx, delta)
                                },
                                onUpdateNode = { wf, node ->
                                    studiosViewModel.updateWorkflowNode(wf, node)
                                },
                                onDeleteNode = { wf, nid ->
                                    studiosViewModel.deleteWorkflowNode(wf, nid)
                                },
                                onSaveWorkflow = { studiosViewModel.saveWorkflow(it) },
                                onRunWorkflow = { wf, input ->
                                    studiosViewModel.runWorkflow(wf, input, catalog)
                                },
                                onStopWorkflow = { studiosViewModel.stopWorkflowRun() },
                                onResolveApproval = { studiosViewModel.resolveApproval(it) }
                            )
                        }
                    }

                    composable("extensions") {
                        StudioScreenFrame(
                            title = "Add-ons",
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            ExtensionsScreen(
                                extensions = extensions,
                                proactiveJobs = proactiveJobs,
                                onToggleExtension = { mainViewModel.toggleExtension(it) },
                                onRegisterCustomProvider = { name, url, modelId, key ->
                                    mainViewModel.registerCustomProviderExtension(name, url, modelId, key)
                                },
                                onToggleJob = { mainViewModel.toggleProactiveJob(it) },
                                onRunJobNow = { mainViewModel.runProactiveJobNow(it) },
                                onCreateJob = { name, type, target, interval ->
                                    mainViewModel.createProactiveJob(name, type, target, interval)
                                }
                            )
                        }
                    }

                    composable("settings") {
                        StudioScreenFrame(
                            title = "Settings",
                            onBackToChat = { navigateTo("chat") },
                            onOpenStudios = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
                            }
                        ) {
                            SettingsScreen(
                                preferences = preferences,
                                keyStatuses = keyStatuses,
                                currentUser = currentUser,
                                syncStatus = syncStatus,
                                voiceLabel = activeVoiceLabel,
                                availableVoices = availableDeviceVoices,
                                canDrawSystemOverlay = canDrawOverlay,
                                onSetTheme = { mainViewModel.setTheme(it) },
                                onSetThemeProfile = { mainViewModel.setThemeProfile(it) },
                                onSetIconCostume = { mainViewModel.setIconCostume(it) },
                                onSetLauncherIconCostume = { mainViewModel.setLauncherIconCostume(context, it) },
                                onSetDynamicColor = { mainViewModel.setDynamicColor(it) },
                                onSetExtendedVisuals = { mainViewModel.setExtendedVisuals(it) },
                                onOpenProviderSetup = { pid -> setupProviderTarget = pid },
                                onSetPaidApproval = { mainViewModel.setRequirePaidApproval(it) },
                                onSetRemoteUrl = { mainViewModel.setRemoteCompanionUrl(it) },
                                onSaveApiKey = { k, v -> mainViewModel.saveApiKey(k, v) },
                                onClearApiKey = { k -> mainViewModel.clearApiKey(k) },
                                onTriggerCloudSync = { mainViewModel.triggerCloudSync() },
                                onSetVoiceMode = { mainViewModel.setVoiceNaturalnessMode(it) },
                                onSelectDeviceVoice = { mainViewModel.selectDeviceVoice(it) },
                                onSetVoiceTuning = { r, p -> mainViewModel.setVoiceTuning(r, p) },
                                onSetPuterVoicePreset = { mainViewModel.setPuterVoicePreset(it) },
                                onSetSystemOverlayEnabled = { mainViewModel.setSystemOverlayEnabled(it) },
                                onOpenOverlayPermission = {
                                    context.startActivity(voiceCoordinator.buildOverlayPermissionIntent())
                                },
                                onLoadDeviceVoices = { mainViewModel.loadAvailableDeviceVoices() },
                                onReplayIntro = { showIntro = true },
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                onOpenModelLibrary = { navigateTo("models") }
                            )
                        }
                    }
                }
            }
        }

        // Minimized Draggable Floating Voice Call Bubble (in-app across screens)
        if (voiceCallState.isOpen && voiceCallState.isMinimized) {
            FloatingVoiceCallOrb(
                state = voiceCallState,
                onExpand = { chatViewModel.setVoiceCallMinimized(false) },
                onToggleMute = { chatViewModel.toggleMuteVoice() },
                onEndCall = { chatViewModel.stopVoiceCall() }
            )
        }

        // Full-Screen Voice Call + Live Transcript Drawer
        if (voiceCallState.isOpen && !voiceCallState.isMinimized) {
            UniversalVoiceCallOverlay(
                state = voiceCallState,
                availableDeviceVoices = availableDeviceVoices,
                canDrawSystemOverlay = canDrawOverlay,
                onStartOrRetry = { startVoiceCallWithNotificationCheck() },
                onSwitchToUniversal = {
                    chatViewModel.selectVoicePipeline(com.example.voice.VoicePipelineMode.CONTINUOUS_VAD)
                },
                onMinimize = { handleMinimizeVoiceCall() },
                onInterruptOrSpeakTap = { chatViewModel.interruptVoiceAndListen() },
                onToggleMute = { chatViewModel.toggleMuteVoice() },
                onSelectPipeline = { chatViewModel.selectVoicePipeline(it) },
                onToggleFallbackRecording = { finish -> chatViewModel.triggerFallbackVoiceRecording(finish) },
                onToggleNaturalVoice = { chatViewModel.toggleVoiceNaturalnessMode() },
                onSelectVoiceMode = { chatViewModel.setVoiceNaturalnessMode(it) },
                onSelectPuterVoice = { chatViewModel.setPuterVoicePreset(it) },
                onSelectDeviceVoice = { chatViewModel.selectDeviceVoice(it) },
                onSetVoiceTuning = { rate, pitch -> chatViewModel.setVoiceTuning(rate, pitch) },
                onAuditionVoice = { chatViewModel.auditionActiveVoice() },
                onInstallSystemVoices = {
                    runCatching { context.startActivity(chatViewModel.installSystemVoicesIntent()) }
                },
                onRequestSystemOverlay = {
                    context.startActivity(voiceCoordinator.buildOverlayPermissionIntent())
                },
                onEndCall = { chatViewModel.stopVoiceCall() }
            )
        }

        if (showOverlayPromptDialog) {
            AlertDialog(
                onDismissRequest = {
                    showOverlayPromptDialog = false
                    dismissedOverlayPrompt = true
                    chatViewModel.setVoiceCallMinimized(true)
                },
                title = { Text("Keep Orb Visible Outside AIO?") },
                text = {
                    Text(
                        "Allow 'Display over other apps' so the floating voice orb stays interactive on your phone's home screen and over other apps while you talk."
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        showOverlayPromptDialog = false
                        chatViewModel.setVoiceCallMinimized(true)
                        context.startActivity(voiceCoordinator.buildOverlayPermissionIntent())
                    }) {
                        Text("Allow Draw Over Apps")
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showOverlayPromptDialog = false
                        dismissedOverlayPrompt = true
                        chatViewModel.setVoiceCallMinimized(true)
                    }) {
                        Text("In-App Only")
                    }
                }
            )
        }

        // Floating Studios Launcher Sheet
        if (showStudiosSheet) {
            val syncLabel = when (val st = syncStatus) {
                is SyncStatusUi.Syncing -> "Syncing..."
                is SyncStatusUi.Success -> "Synced (${st.report.uploadedCount}↑/${st.report.downloadedCount}↓)"
                is SyncStatusUi.Error -> "Sync Needs Attention"
                else -> null
            }
            FloatingStudiosSheet(
                currentRoute = currentRoute,
                workspaces = workspaces,
                activeWorkspaceId = preferences.activeWorkspaceId,
                signedInEmail = currentUser?.email ?: currentUser?.uid,
                isVoiceCallActive = voiceCallState.isOpen,
                syncStatusLabel = syncLabel,
                onSelectWorkspace = { mainViewModel.setActiveWorkspace(it) },
                onNavigate = { route -> navigateTo(route) },
                onReturnToVoiceCall = { chatViewModel.setVoiceCallMinimized(false) },
                onDismiss = { showStudiosSheet = false }
            )
        }

        // Unified OpenRouter-style Provider Setup Sheet (Gemini, Puter, OpenRouter, etc.)
        setupProviderTarget?.let { targetProvider ->
            ProviderSetupSheet(
                providerId = targetProvider,
                health = providerHealth.firstOrNull { it.providerId == targetProvider },
                keyStatuses = keyStatuses,
                puterDiagnostics = puterDiagnostics,
                isProbingPuter = isProbingPuter,
                onProbePuter = { force -> mainViewModel.probePuterBridge(force) },
                onSaveApiKey = { key, raw -> mainViewModel.saveApiKey(key, raw) },
                onClearApiKey = { key -> mainViewModel.clearApiKey(key) },
                onRefreshCatalog = { mainViewModel.refreshCatalog(true) },
                onDismiss = { setupProviderTarget = null }
            )
        }

        // Bouncy Kinetic Typography Launch Intro
        KineticIntroOverlay(
            visible = showIntro,
            onDismiss = { showIntro = false }
        )
    }
}

@Composable
private fun StudioScreenFrame(
    title: String,
    isVoiceCallMinimized: Boolean = false,
    isVoiceMuted: Boolean = false,
    onExpandVoiceCall: () -> Unit = {},
    onBackToChat: () -> Unit,
    onOpenStudios: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        StudioSubScreenTopBar(
            title = title,
            isVoiceCallMinimized = isVoiceCallMinimized,
            isVoiceMuted = isVoiceMuted,
            onExpandVoiceCall = onExpandVoiceCall,
            onBackToChat = onBackToChat,
            onOpenStudios = onOpenStudios
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingVoiceCallOrb(
    state: VoiceCallUiState,
    onExpand: () -> Unit,
    onToggleMute: () -> Unit = {},
    onEndCall: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val extendedVisuals = LocalExtendedVisuals.current || state.extendedVisuals
    val tokens = LocalAioVisualTokens.current
    val infinite = rememberInfiniteTransition(label = "floating_orb_pulse")

    var showQuickMenu by rememberSaveable { mutableStateOf(false) }
    var showTranscriptPeek by rememberSaveable { mutableStateOf(false) }

    val contourPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state.phase == VoiceCallPhase.SPEAKING) 1900 else 3200,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "floating_contour_phase"
    )
    val ripple by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "floating_ripple"
    )
    val breath by infinite.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (state.phase == VoiceCallPhase.SPEAKING) 580 else 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floating_breath"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val orbSizePx = with(density) { 68.dp.toPx() }
        val edgePadPx = with(density) { 16.dp.toPx() }
        val menuReservePx = with(density) { 216.dp.toPx() }
        val controlsReservePx = with(density) { 132.dp.toPx() }
        val maxX = (constraints.maxWidth.toFloat() - orbSizePx - edgePadPx).coerceAtLeast(edgePadPx)
        val maxY = (constraints.maxHeight.toFloat() - orbSizePx - controlsReservePx - edgePadPx).coerceAtLeast(edgePadPx)

        val offsetAnim = remember {
            Animatable(
                initialValue = Offset(maxX, (maxY * 0.28f).coerceIn(edgePadPx, maxY)),
                typeConverter = Offset.VectorConverter
            )
        }

        LaunchedEffect(maxX, maxY) {
            val clampedX = if (offsetAnim.value.x > maxX / 2f) maxX else edgePadPx
            val clampedY = offsetAnim.value.y.coerceIn(edgePadPx, maxY)
            offsetAnim.snapTo(Offset(clampedX, clampedY))
        }

        val isOnRightEdge = offsetAnim.value.x > maxX / 2f
        val ringColor = when {
            state.phase == VoiceCallPhase.ERROR -> Color(0xFFEF4444)
            state.isMuted -> Color(0xFF64748B)
            state.phase == VoiceCallPhase.SPEAKING -> tokens.highlightRim
            state.phase == VoiceCallPhase.LISTENING -> tokens.glowPrimary
            else -> tokens.glowSecondary
        }
        val darkGlassPill = Color(0xFF0E131D).copy(alpha = 0.94f)
        val darkGlassBorder = tokens.glowPrimary.copy(alpha = 0.36f)

        val statusLabel = when {
            state.isMuted -> "MUTED"
            state.phase == VoiceCallPhase.SPEAKING -> "SPEAK"
            state.phase == VoiceCallPhase.LISTENING -> "LIVE"
            state.phase == VoiceCallPhase.THINKING -> "THINK"
            state.phase == VoiceCallPhase.ERROR -> "ERR"
            else -> "VOICE"
        }

        // Expandable Inward Quick Menu Pill (Mute · Transcript Peek · Expand · End)
        val menuX = if (isOnRightEdge) {
            (offsetAnim.value.x - menuReservePx - with(density) { 8.dp.toPx() }).coerceAtLeast(edgePadPx)
        } else {
            (offsetAnim.value.x + orbSizePx + with(density) { 8.dp.toPx() }).coerceAtMost(
                (constraints.maxWidth.toFloat() - menuReservePx - edgePadPx).coerceAtLeast(edgePadPx)
            )
        }
        val menuY = (offsetAnim.value.y + with(density) { 8.dp.toPx() }).coerceIn(edgePadPx, maxY)

        AnimatedVisibility(
            visible = showQuickMenu,
            enter = fadeIn() + expandHorizontally(expandFrom = if (isOnRightEdge) Alignment.End else Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = if (isOnRightEdge) Alignment.End else Alignment.Start),
            modifier = Modifier
                .offset { IntOffset(menuX.roundToInt(), menuY.roundToInt()) }
        ) {
            Surface(
                color = darkGlassPill,
                border = BorderStroke(1.dp, darkGlassBorder),
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .testTag("floating_voice_orb_quick_menu")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    // 1. Mute / Unmute (48dp touch target)
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleMute()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("floating_voice_orb_mute_btn")
                    ) {
                        Icon(
                            imageVector = if (state.isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                            contentDescription = if (state.isMuted) "Unmute Floating Call" else "Mute Floating Call",
                            tint = if (state.isMuted) Color(0xFFFCA5A5) else Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // 2. Transcript Peek Toggle (48dp touch target)
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showTranscriptPeek = !showTranscriptPeek
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("floating_voice_orb_transcript_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Toggle Transcript Peek",
                            tint = if (showTranscriptPeek) tokens.highlightRim else Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // 3. Expand Fullscreen Call (48dp touch target)
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showQuickMenu = false
                            showTranscriptPeek = false
                            onExpand()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("floating_voice_orb_expand")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInFull,
                            contentDescription = "Expand Voice Call",
                            tint = tokens.highlightRim,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // 4. End Call (48dp touch target)
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showQuickMenu = false
                            showTranscriptPeek = false
                            onEndCall()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("floating_voice_orb_end_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CallEnd,
                            contentDescription = "End Floating Voice Call",
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        // Edge-aware Live Transcript Peek Card beneath the orb
        val peekText = when {
            state.liveUserPartial.isNotBlank() -> "You: ${state.liveUserPartial}"
            state.currentReplyPartial.isNotBlank() -> state.currentReplyPartial
            state.transcriptTurns.isNotEmpty() -> {
                val last = state.transcriptTurns.last()
                "${if (last.isUser) "You" else state.modelName}: ${last.text}"
            }
            else -> "Listening live — speak anytime."
        }
        AnimatedVisibility(
            visible = showQuickMenu && showTranscriptPeek,
            enter = fadeIn() + slideInVertically { -it / 4 },
            exit = fadeOut() + slideOutVertically { -it / 4 },
            modifier = Modifier
                .fillMaxWidth()
                .offset {
                    IntOffset(
                        0,
                        (offsetAnim.value.y + orbSizePx + with(density) { 28.dp.toPx() })
                            .coerceAtMost(maxY + with(density) { 40.dp.toPx() })
                            .roundToInt()
                    )
                }
                .padding(horizontal = 16.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = if (isOnRightEdge) Alignment.TopEnd else Alignment.TopStart
            ) {
                Surface(
                    color = darkGlassPill,
                    border = BorderStroke(1.dp, darkGlassBorder),
                    shape = RoundedCornerShape(18.dp),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .widthIn(min = 200.dp, max = 280.dp)
                        .clickable {
                            showQuickMenu = false
                            showTranscriptPeek = false
                            onExpand()
                        }
                        .testTag("floating_voice_orb_transcript_peek")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LIVE CAPTION",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                color = tokens.highlightRim
                            )
                            Text(
                                text = "Tap to expand",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                color = Color.White.copy(alpha = 0.56f)
                            )
                        }
                        Text(
                            text = peekText,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Draggable Miniature 3D Contour Wave Orb + Micro Status Pill
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .offset {
                    IntOffset(offsetAnim.value.x.roundToInt(), offsetAnim.value.y.roundToInt())
                }
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            showQuickMenu = false
                            showTranscriptPeek = false
                            val nextX = (offsetAnim.value.x + dragAmount.x).coerceIn(edgePadPx, maxX)
                            val nextY = (offsetAnim.value.y + dragAmount.y).coerceIn(edgePadPx, maxY)
                            scope.launch {
                                offsetAnim.snapTo(Offset(nextX, nextY))
                            }
                        },
                        onDragEnd = {
                            val snapX = if (offsetAnim.value.x > maxX / 2f) maxX else edgePadPx
                            val snapY = offsetAnim.value.y.coerceIn(edgePadPx, maxY)
                            scope.launch {
                                offsetAnim.animateTo(
                                    targetValue = Offset(snapX, snapY),
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        }
                    )
                }
                .testTag("floating_voice_orb_container")
        ) {
            Surface(
                color = darkGlassPill,
                shape = CircleShape,
                border = BorderStroke(1.3.dp, if (showQuickMenu) tokens.highlightRim else ringColor.copy(alpha = 0.85f)),
                modifier = Modifier
                    .size(68.dp)
                    .aioGlow(
                        enabled = extendedVisuals && !state.isMuted,
                        cornerRadius = 34.dp,
                        glowSpread = 12.dp,
                        intensity = 0.34f
                    )
                    .shadow(if (extendedVisuals) 12.dp else 4.dp, CircleShape)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showQuickMenu = !showQuickMenu
                            if (!showQuickMenu) showTranscriptPeek = false
                        },
                        onDoubleClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showQuickMenu = false
                            showTranscriptPeek = false
                            onExpand()
                        }
                    )
                    .testTag("floating_voice_orb_toggle")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val ampBoost = if (state.isMuted) 0f else state.amplitude.coerceIn(0f, 1f) * 0.08f
                        val maxR = size.minDimension * (0.39f * (if (state.isMuted) 0.95f else breath) + ampBoost)

                        if (extendedVisuals && !state.isMuted) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(ringColor.copy(alpha = 0.30f), Color.Transparent),
                                    center = c,
                                    radius = size.minDimension * 0.49f
                                ),
                                radius = size.minDimension * 0.49f,
                                center = c
                            )
                        }

                        if (!state.isMuted) {
                            drawCircle(
                                color = ringColor.copy(alpha = (1f - ripple) * 0.45f),
                                radius = size.minDimension * (0.36f + ripple * 0.12f),
                                center = c,
                                style = Stroke(width = 1.4.dp.toPx())
                            )
                        }

                        // Dark sculpted core
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFF1D2634), Color(0xFF0A0D14)),
                                center = Offset(c.x - maxR * 0.2f, c.y - maxR * 0.2f),
                                radius = maxR * 1.15f
                            ),
                            radius = maxR * 0.92f,
                            center = c
                        )

                        // 8 miniature Ref-2 contour loops
                        val layers = 8
                        val verts = 40
                        val energy = when {
                            state.isMuted -> 0.03f
                            state.phase == VoiceCallPhase.SPEAKING -> 0.14f + ampBoost * 1.1f
                            else -> 0.08f + ampBoost * 0.9f
                        }
                        for (layer in 0 until layers) {
                            val t = layer.toFloat() / (layers - 1).toFloat()
                            val rBase = maxR * (0.34f + t * 0.62f)
                            val twist = contourPhase * (if (layer % 2 == 0) 1f else -0.8f) + t * 2.4f
                            val path = Path()
                            for (v in 0 until verts) {
                                val theta = (2.0 * PI * v / verts).toFloat()
                                val mod = 1f + energy * (0.5f + t * 0.5f) *
                                    (sin(theta * 3f + twist) + 0.5f * cos(theta * 4f - twist))
                                val r = rBase * mod
                                val px = c.x + cos(theta) * r
                                val py = c.y + sin(theta) * r
                                if (v == 0) path.moveTo(px, py) else path.lineTo(px, py)
                            }
                            path.close()
                            val col = when {
                                state.phase == VoiceCallPhase.ERROR -> Color(0xFFF87171)
                                state.isMuted -> Color(0xFF64748B)
                                layer % 2 == 0 -> Color(0xFFDDE7EE)
                                else -> ringColor
                            }
                            drawPath(
                                path = path,
                                color = col.copy(alpha = 0.26f + t * 0.56f),
                                style = Stroke(width = 1.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }

                    if (state.isMuted) {
                        Icon(
                            imageVector = Icons.Outlined.MicOff,
                            contentDescription = "Microphone Muted — Tap for Quick Menu",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Status Micro-Pill
            Surface(
                color = darkGlassPill,
                border = BorderStroke(1.dp, ringColor.copy(alpha = 0.65f)),
                shape = CircleShape
            ) {
                Text(
                    text = statusLabel,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state.isMuted) Color(0xFFFCA5A5) else Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun StudioSubScreenTopBar(
    title: String,
    isVoiceCallMinimized: Boolean = false,
    isVoiceMuted: Boolean = false,
    onExpandVoiceCall: () -> Unit = {},
    onBackToChat: () -> Unit,
    onOpenStudios: () -> Unit
) {
    val extended = LocalExtendedVisuals.current
    val tokens = LocalAioVisualTokens.current
    val pillColor = if (extended) tokens.glassSurface else MaterialTheme.colorScheme.surfaceContainerLow
    val pillBorder = if (extended) tokens.glassBorderTop else MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            color = pillColor,
            border = BorderStroke(1.dp, pillBorder),
            shape = CircleShape
        ) {
            IconButton(
                onClick = onBackToChat,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("studio_back_to_chat_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to Chat"
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontFamily = SpaceGroteskFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isVoiceCallMinimized) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                shape = CircleShape,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onExpandVoiceCall)
                    .testTag("studio_topbar_live_voice_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isVoiceMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                        contentDescription = "Return to Voice Call",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isVoiceMuted) "Muted" else "Live",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
        Surface(
            color = pillColor,
            border = BorderStroke(1.dp, pillBorder),
            shape = CircleShape
        ) {
            IconButton(
                onClick = onOpenStudios,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("studio_topbar_open_sheet_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Apps,
                    contentDescription = "Switch tool",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
