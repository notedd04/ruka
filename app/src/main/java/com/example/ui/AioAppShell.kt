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
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Biotech
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.ModelTraining
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.compose.ui.graphics.drawscope.withTransform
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
import com.example.engine.DeviceActionHelper
import com.example.engine.PendingCreationFixBus
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.FloatingStudiosSheet
import com.example.ui.components.KineticIntroOverlay
import com.example.ui.components.LocalExtendedVisuals
import com.example.ui.components.ProviderSetupSheet
import com.example.ui.components.StudioIconKind
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CreationsScreen
import com.example.ui.screens.CreativeStudioScreen
import com.example.ui.screens.DevToolkitScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.KnowledgeScreen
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
            StudioNavDestination("chat", "Chat", "Chat", Icons.Outlined.ChatBubbleOutline, true),
            StudioNavDestination("creations", "Creations", "Creations", Icons.Outlined.GridView, true),
            StudioNavDestination("creative", "Image & Voice", "Media", Icons.Outlined.Palette),
            StudioNavDestination("models", "AI Models", "Models", Icons.Outlined.ModelTraining),
            StudioNavDestination("research", "Deep Research", "Research", Icons.Outlined.Biotech),
            StudioNavDestination("dev", "Code Editor", "Editor", Icons.Outlined.Code),
            StudioNavDestination("workspaces", "Projects", "Projects", Icons.Outlined.FolderCopy),
            StudioNavDestination("knowledge", "Knowledge Map", "Graph", Icons.Outlined.Hub),
            StudioNavDestination("workflows", "Workflows", "Flows", Icons.Outlined.AccountTree),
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
    val voiceTestStatus by mainViewModel.voiceTestStatus.collectAsStateWithLifecycle()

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

    var activePendingPermissionAction by remember {
        mutableStateOf<com.example.engine.PendingPermissionAction?>(null)
    }
    val deviceActionPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = activePendingPermissionAction
        activePendingPermissionAction = null
        if (pending != null) {
            if (granted) {
                val retryOutcome = com.example.engine.DeviceActionHelper.executeActionJson(context, pending.rawJson)
                android.widget.Toast.makeText(context, retryOutcome.summary, android.widget.Toast.LENGTH_SHORT).show()
            } else {
                android.widget.Toast.makeText(
                    context,
                    "Permission denied — tap the command card to retry anytime.",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    val pendingDevicePermission by com.example.engine.PendingDevicePermissionBus.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingDevicePermission) {
        val req = com.example.engine.PendingDevicePermissionBus.consume() ?: return@LaunchedEffect
        activePendingPermissionAction = req
        deviceActionPermissionLauncher.launch(req.permission)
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
    val creativePlaybackState by creativeViewModel.audioPlaybackState.collectAsStateWithLifecycle()

    val devFiles by studiosViewModel.devFiles.collectAsStateWithLifecycle()
    val creationCandidateMessages by studiosViewModel.creationCandidateMessages.collectAsStateWithLifecycle()
    val starredCreationIds by studiosViewModel.starredCreationIds.collectAsStateWithLifecycle()
    val creationCheckpoints by studiosViewModel.creationCheckpoints.collectAsStateWithLifecycle()
    val lastCleanupNotice by studiosViewModel.lastCleanupNotice.collectAsStateWithLifecycle()
    val pendingRetentionCleanup by studiosViewModel.pendingRetentionCleanup.collectAsStateWithLifecycle()
    val requestedFileId by studiosViewModel.requestedFileId.collectAsStateWithLifecycle()
    val pendingFixPrompt by PendingCreationFixBus.pendingPrompt.collectAsStateWithLifecycle()
    val devAiResponse by studiosViewModel.devAiResponse.collectAsStateWithLifecycle()
    val devReasoning by studiosViewModel.devReasoning.collectAsStateWithLifecycle()
    val devStageSummary by studiosViewModel.devStageSummary.collectAsStateWithLifecycle()
    val devAuditReport by studiosViewModel.devAuditReport.collectAsStateWithLifecycle()
    val devHealAttempt by studiosViewModel.devHealAttempt.collectAsStateWithLifecycle()
    val isDevBusy by studiosViewModel.isDevBusy.collectAsStateWithLifecycle()
    val remoteStatus by studiosViewModel.remoteStatus.collectAsStateWithLifecycle()
    val researchReport by studiosViewModel.researchReport.collectAsStateWithLifecycle()
    val researchCitations by studiosViewModel.researchCitations.collectAsStateWithLifecycle()
    val isResearching by studiosViewModel.isResearching.collectAsStateWithLifecycle()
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

    val latestWorkspaceId by androidx.compose.runtime.rememberUpdatedState(preferences.activeWorkspaceId)
    val latestSystemPrompt by androidx.compose.runtime.rememberUpdatedState(activeWorkspace?.systemInstructions.orEmpty())
    val latestKnowledgeSummary by androidx.compose.runtime.rememberUpdatedState(workspaceKnowledgeSummary)
    val latestCatalog by androidx.compose.runtime.rememberUpdatedState(catalog)

    // Automatically route runtime "Fix in Chat" requests from standalone GameWindowActivity into Chat
    LaunchedEffect(pendingFixPrompt) {
        val prompt = PendingCreationFixBus.consume() ?: return@LaunchedEffect
        navigateTo("chat")
        chatViewModel.sendMessage(
            userText = prompt,
            workspaceId = latestWorkspaceId,
            workspaceSystemPrompt = latestSystemPrompt,
            knowledgeContextSummary = latestKnowledgeSummary,
            catalog = latestCatalog
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        chatViewModel.startVoiceCall(
            workspaceId = latestWorkspaceId,
            workspaceSystemPrompt = latestSystemPrompt,
            knowledgeContextSummary = latestKnowledgeSummary,
            catalog = latestCatalog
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

    val isTopLevelTab = currentRoute == "chat" || currentRoute == "creations" || currentRoute == "settings"

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp
            val showBottomNav = !isWideScreen && isTopLevelTab

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (isWideScreen) {
                        NavigationRail(
                            containerColor = if (tokens.isDark) Color(0xFF070A12)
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
                        enterTransition = { fadeIn(tween(180, easing = FastOutSlowInEasing)) },
                        exitTransition = { fadeOut(tween(130, easing = FastOutSlowInEasing)) },
                        popEnterTransition = { fadeIn(tween(180, easing = FastOutSlowInEasing)) },
                        popExitTransition = { fadeOut(tween(140, easing = FastOutSlowInEasing)) },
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
                                hasBottomNavBar = showBottomNav,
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
                            starredCreationIds = starredCreationIds,
                            onToggleStarCreation = { hash, title, rawSource ->
                                studiosViewModel.toggleStarCreation(
                                    workspaceId = preferences.activeWorkspaceId,
                                    contentHash = hash,
                                    title = title,
                                    rawSource = rawSource
                                )
                            },
                            onOpenArkInStudio = { proj ->
                                val slug = proj.title.lowercase()
                                    .replace(Regex("[^a-z0-9]+"), "_")
                                    .trim('_')
                                    .ifBlank { "creation" }
                                studiosViewModel.createDevFile(
                                    workspaceId = preferences.activeWorkspaceId,
                                    path = "creations/${slug}.html",
                                    language = "html",
                                    content = proj.htmlContent,
                                    openInEditor = true
                                )
                                navigateTo("dev")
                            }
                        )
                    }

                    composable("creations") {
                        CreationsScreen(
                            devFiles = devFiles,
                            creationMessages = creationCandidateMessages,
                            creativeAssets = creativeAssets,
                            starredCreationIds = starredCreationIds,
                            unstarredRetentionDays = preferences.unstarredRetentionDays,
                            lastCleanupNotice = lastCleanupNotice,
                            pendingRetentionCleanup = pendingRetentionCleanup,
                            playingAudioPath = creativePlayingPath,
                            onTogglePlayAudio = { creativeViewModel.togglePlayAudioPath(it) },
                            audioPlaybackState = creativePlaybackState,
                            onSeekAudio = { creativeViewModel.seekAudio(it) },
                            checkpointsByCreationId = creationCheckpoints,
                            onRestoreCheckpoint = { studiosViewModel.restoreCreationCheckpoint(it) },
                            onToggleStarInteractive = { title, language, rawSource, hash ->
                                studiosViewModel.toggleStarCreation(
                                    workspaceId = preferences.activeWorkspaceId,
                                    contentHash = hash,
                                    title = title,
                                    rawSource = rawSource,
                                    language = language
                                )
                            },
                            onToggleStarAsset = {
                                creativeViewModel.toggleStarAsset(it)
                                studiosViewModel.refreshPendingRetentionCleanup()
                            },
                            onToggleStarDevFile = { studiosViewModel.toggleStarDevFile(it) },
                            onConfirmPendingCleanup = { studiosViewModel.confirmPendingRetentionCleanup() },
                            onKeepAllPendingCleanup = { studiosViewModel.keepAllPendingCleanup() },
                            onDismissPendingCleanup = { studiosViewModel.dismissPendingRetentionCleanup() },
                            onCleanAllUnstarredNow = { studiosViewModel.cleanAllUnstarredNow() },
                            onDismissCleanupNotice = { studiosViewModel.dismissCleanupNotice() },
                            onNewCreationPrompt = { prompt ->
                                chatViewModel.startNewConversation(preferences.activeWorkspaceId)
                                if (prompt.isNotBlank()) {
                                    chatViewModel.sendMessage(
                                        userText = prompt,
                                        workspaceId = preferences.activeWorkspaceId,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                }
                                navigateTo("chat")
                            },
                            onOpenInChatToImprove = { title, language, rawSource, prompt ->
                                navigateTo("chat")
                                chatViewModel.sendCreationImproveMessage(
                                    visiblePrompt = prompt,
                                    title = title,
                                    rawSource = rawSource,
                                    language = language,
                                    workspaceId = preferences.activeWorkspaceId,
                                    workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                    knowledgeContextSummary = workspaceKnowledgeSummary,
                                    catalog = catalog
                                )
                            },
                            onEditInCodeStudio = { file ->
                                if (file.workspaceId != preferences.activeWorkspaceId) {
                                    mainViewModel.setActiveWorkspace(file.workspaceId)
                                }
                                studiosViewModel.openFileInEditor(file.id)
                                navigateTo("dev")
                            },
                            onSaveAndEditChatCreation = { title, language, rawSource ->
                                val slug = title.lowercase()
                                    .replace(Regex("[^a-z0-9]+"), "_")
                                    .trim('_')
                                    .take(36)
                                    .ifBlank { "creation" }
                                val ext = if (language.equals("aio", ignoreCase = true)) "aio" else "html"
                                studiosViewModel.createDevFile(
                                    workspaceId = preferences.activeWorkspaceId,
                                    path = "creations/${slug}.$ext",
                                    language = ext,
                                    content = rawSource,
                                    openInEditor = true
                                )
                                navigateTo("dev")
                            },
                            onOpenMediaForge = { navigateTo("creative") },
                            onOpenCodeStudio = { navigateTo("dev") },
                            onDeleteDevFile = { studiosViewModel.deleteDevFile(it) },
                            onDeleteCreativeAsset = { creativeViewModel.deleteAsset(it) },
                            onOpenToolsSheet = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showStudiosSheet = true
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
                            title = "Code Editor",
                            isVoiceCallMinimized = voiceCallState.isOpen && voiceCallState.isMinimized,
                            isVoiceMuted = voiceCallState.isMuted,
                            onExpandVoiceCall = { chatViewModel.setVoiceCallMinimized(false) },
                            onBackToChat = { navigateTo("creations") },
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
                                devReasoning = devReasoning,
                                devStageSummary = devStageSummary,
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
                                onUpsertFiles = { ws, specs ->
                                    studiosViewModel.upsertDevFiles(ws, specs)
                                },
                                onDeleteFile = { studiosViewModel.deleteDevFile(it) },
                                onRunCodeAssist = { prompt, file, model ->
                                    studiosViewModel.runCodeAssist(prompt, file, model)
                                },
                                onStopCodeAssist = { studiosViewModel.stopCodeAssist() },
                                onPingRemote = { studiosViewModel.pingRemoteCompanion(it) },
                                requestedFileId = requestedFileId,
                                onConsumeRequestedFileId = { studiosViewModel.consumeRequestedFileId() }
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
                                onGenerateOrEditImage = { prompt, engine, res, ar, src ->
                                    creativeViewModel.generateOrEditImage(
                                        workspaceId = preferences.activeWorkspaceId,
                                        prompt = prompt,
                                        engine = engine,
                                        resolution = res,
                                        aspectRatio = ar,
                                        sourceBitmap = src
                                    )
                                },
                                onSynthesizeTts = { text, style, voiceEngine ->
                                    creativeViewModel.synthesizeTts(
                                        workspaceId = preferences.activeWorkspaceId,
                                        text = text,
                                        styleLabel = style,
                                        voiceEngine = voiceEngine
                                    )
                                },
                                onStartMic = { creativeViewModel.startMicTranscription() },
                                onStopAndTranscribeMic = { creativeViewModel.stopAndTranscribeMic() },
                                onTogglePlayAudio = { creativeViewModel.togglePlayAudioPath(it) },
                                onSaveTranscript = { creativeViewModel.saveTranscriptToVault(preferences.activeWorkspaceId, it) },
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
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(if (tokens.isDark) Color(0xFF000000) else MaterialTheme.colorScheme.background)
                                .windowInsetsPadding(WindowInsets.statusBars)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Settings",
                                    fontFamily = SpaceGroteskFamily,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showStudiosSheet = true
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("settings_tools_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Apps,
                                        contentDescription = "All tools",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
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
                                onSetCustomWallpaperColors = { p, s -> mainViewModel.setCustomWallpaperColors(p, s) },
                                onSetUnstarredRetentionDays = { mainViewModel.setUnstarredRetentionDays(it) },
                                onCleanUnstarredNow = { studiosViewModel.cleanAllUnstarredNow() },
                                lastCleanupNotice = lastCleanupNotice,
                                onDismissCleanupNotice = { studiosViewModel.dismissCleanupNotice() },
                                onSetExtendedVisuals = { mainViewModel.setExtendedVisuals(it) },
                                onOpenProviderSetup = { pid -> setupProviderTarget = pid },
                                onSetPaidApproval = { mainViewModel.setRequirePaidApproval(it) },
                                onSetRemoteUrl = { mainViewModel.setRemoteCompanionUrl(it) },
                                onSaveApiKey = { k, v -> mainViewModel.saveApiKey(k, v) },
                                onClearApiKey = { k -> mainViewModel.clearApiKey(k) },
                                onTriggerCloudSync = { mainViewModel.triggerCloudSync() },
                                onSetVoiceMode = { mainViewModel.setVoiceNaturalnessMode(it) },
                                onSetGeminiVoice = { mainViewModel.setGeminiVoiceName(it) },
                                onSetVoiceInputEngine = { mainViewModel.setVoiceInputEngine(it) },
                                onSelectDeviceVoice = { mainViewModel.selectDeviceVoice(it) },
                                onSetVoiceTuning = { r, p -> mainViewModel.setVoiceTuning(r, p) },
                                onAuditionVoice = { mainViewModel.auditionSelectedVoice() },
                                voiceTestStatus = voiceTestStatus,
                                onSetSystemOverlayEnabled = { mainViewModel.setSystemOverlayEnabled(it) },
                                onOpenOverlayPermission = {
                                    context.startActivity(voiceCoordinator.buildOverlayPermissionIntent())
                                },
                                onLoadDeviceVoices = { mainViewModel.loadAvailableDeviceVoices() },
                                onReplayIntro = { showIntro = true },
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                onOpenModelLibrary = { navigateTo("models") },
                                workspaces = workspaces,
                                devFiles = devFiles,
                                onSelectWorkspace = { mainViewModel.setActiveWorkspace(it) },
                                onOpenArkStudio = { navigateTo("dev") },
                                onOpenWorkspaces = { navigateTo("workspaces") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    }
                }

                if (showBottomNav) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (tokens.isDark) 0.4f else 0.7f)
                    )
                    NavigationBar(
                        containerColor = if (tokens.isDark) Color(0xFF06080F) else MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars,
                        modifier = Modifier.testTag("aio_bottom_nav")
                    ) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = if (tokens.isDark) 0.16f else 0.12f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NavigationBarItem(
                            selected = currentRoute == "chat",
                            onClick = { navigateTo("chat") },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == "chat") Icons.Filled.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = "Chat",
                                    modifier = Modifier.size(21.dp)
                                )
                            },
                            label = { Text("Chat", style = MaterialTheme.typography.labelSmall) },
                            colors = navColors,
                            modifier = Modifier.testTag("bottom_nav_chat")
                        )
                        NavigationBarItem(
                            selected = currentRoute == "creations",
                            onClick = { navigateTo("creations") },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == "creations") Icons.Filled.GridView else Icons.Outlined.GridView,
                                    contentDescription = "Creations",
                                    modifier = Modifier.size(21.dp)
                                )
                            },
                            label = { Text("Creations", style = MaterialTheme.typography.labelSmall) },
                            colors = navColors,
                            modifier = Modifier.testTag("bottom_nav_creations")
                        )
                        NavigationBarItem(
                            selected = currentRoute == "settings",
                            onClick = { navigateTo("settings") },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == "settings") Icons.Filled.Settings else Icons.Outlined.Settings,
                                    contentDescription = "Settings",
                                    modifier = Modifier.size(21.dp)
                                )
                            },
                            label = { Text("Settings", style = MaterialTheme.typography.labelSmall) },
                            colors = navColors,
                            modifier = Modifier.testTag("bottom_nav_settings")
                        )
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
                onSelectGeminiVoice = { chatViewModel.setGeminiVoiceName(it) },
                onSelectVoiceInputEngine = { chatViewModel.setVoiceInputEngine(it) },
                onCommitSpeechTurn = { chatViewModel.commitActiveVoiceTurn() },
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

        // Unified OpenRouter-style Provider Setup Sheet (Gemini, Pollinations, OpenRouter, etc.)
        setupProviderTarget?.let { targetProvider ->
            ProviderSetupSheet(
                providerId = targetProvider,
                health = providerHealth.firstOrNull { it.providerId == targetProvider },
                keyStatuses = keyStatuses,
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
        val menuReservePx = with(density) { 264.dp.toPx() }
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

                    // 2. Quick Media Play / Pause (48dp touch target)
                    val orbContext = LocalContext.current
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            DeviceActionHelper.controlMedia(orbContext, "toggle")
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("floating_voice_orb_media_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Play or Pause Media",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // 3. Transcript Peek Toggle (48dp touch target)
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
                                text = state.activeVoiceBadge.uppercase(),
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
                        val r = size.minDimension * (0.29f * (if (state.isMuted) 0.94f else breath) + ampBoost)

                        if (extendedVisuals && !state.isMuted) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(ringColor.copy(alpha = 0.28f), Color.Transparent),
                                    center = c,
                                    radius = size.minDimension * 0.49f
                                ),
                                radius = size.minDimension * 0.49f,
                                center = c
                            )
                        }

                        if (!state.isMuted) {
                            drawCircle(
                                color = ringColor.copy(alpha = (1f - ripple) * 0.42f),
                                radius = size.minDimension * (0.35f + ripple * 0.13f),
                                center = c,
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                        }

                        val stroke = Stroke(
                            width = 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                        val iconTint = when {
                            state.phase == VoiceCallPhase.ERROR -> Color(0xFFF87171)
                            state.isMuted -> Color.White.copy(alpha = 0.30f)
                            else -> Color.White
                        }
                        val arcAccent = when {
                            state.phase == VoiceCallPhase.ERROR -> Color(0xFFFCA5A5)
                            state.isMuted -> Color.White.copy(alpha = 0.20f)
                            else -> tokens.highlightRim
                        }
                        val rotDeg = if (state.isMuted) 0f else (contourPhase * 180f / PI.toFloat()) * 0.25f
                        withTransform({
                            rotate(degrees = rotDeg, pivot = c)
                        }) {
                            drawCircle(color = iconTint, radius = r, center = c, style = stroke)
                            val arc1 = Path().apply {
                                moveTo(c.x - 0.55f * r, c.y - 0.835f * r)
                                cubicTo(
                                    c.x - 0.51f * r, c.y + 0.02f * r,
                                    c.x + 0.04f * r, c.y + 0.37f * r,
                                    c.x + 0.91f * r, c.y + 0.415f * r
                                )
                            }
                            drawPath(path = arc1, color = iconTint, style = stroke)
                            val arc2 = Path().apply {
                                moveTo(c.x + 0.67f * r, c.y - 0.742f * r)
                                cubicTo(
                                    c.x - 0.43f * r, c.y - 0.49f * r,
                                    c.x - 0.65f * r, c.y + 0.16f * r,
                                    c.x - 0.34f * r, c.y + 0.940f * r
                                )
                            }
                            drawPath(path = arc2, color = arcAccent, style = stroke)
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
            contentColor = MaterialTheme.colorScheme.onSurface,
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
                    contentDescription = "Back to Chat",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontFamily = SpaceGroteskFamily,
            color = MaterialTheme.colorScheme.onSurface,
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
