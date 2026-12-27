package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.OpenInFull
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
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ai.ChatAttachment
import com.example.ai.ProviderId
import com.example.core.security.attemptAutoSignIn
import com.example.core.security.safeCurrentFirebaseUser
import com.example.core.security.safeFirebaseUserFlow
import com.example.GameWindowActivity
import com.example.engine.DeviceActionHelper
import com.example.engine.OffloadedTaskState
import com.example.engine.PendingCreationFixBus
import com.example.engine.PendingDevicePermissionBus
import com.example.engine.PendingPermissionAction
import com.example.ui.components.GoogleSignInWelcomeScreen
import com.example.ui.components.KineticIntroOverlay
import com.example.ui.components.LocalExtendedVisuals
import com.example.ui.components.DuskWorkspaceSheet
import com.example.ui.components.ProviderSetupSheet
import com.example.ui.screens.AccountConnectionsScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CreationsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UniversalVoiceCallOverlay
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.CreativeViewModel
import com.example.viewmodel.MainWorkspaceViewModel
import com.example.viewmodel.StudiosViewModel
import com.example.voice.VoiceCallPhase
import com.example.voice.VoiceCallSessionCoordinator
import com.example.voice.VoiceCallUiState
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt

private data class StudioTabDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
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

    var showIntro by rememberSaveable { mutableStateOf(false) }
    var showSignInSheet by rememberSaveable { mutableStateOf(false) }
    var accountReturnRoute by rememberSaveable { mutableStateOf("chat") }
    var hasAttemptedLaunchAuth by rememberSaveable { mutableStateOf(false) }
    var setupProviderTarget by remember { mutableStateOf<ProviderId?>(null) }
    var canDrawOverlay by remember { mutableStateOf(voiceCoordinator.canDrawSystemOverlay()) }
    var showOverlayPromptDialog by remember { mutableStateOf(false) }
    var dismissedOverlayPrompt by rememberSaveable { mutableStateOf(false) }

    val preferences by mainViewModel.preferences.collectAsStateWithLifecycle()
    val activeBoundProjectId by chatViewModel.activeBoundProjectId.collectAsStateWithLifecycle()
    val launchScope = rememberCoroutineScope()
    val launchCredentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    DisposableEffect(lifecycleOwner, preferences.systemOverlayEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDrawOverlay = voiceCoordinator.canDrawSystemOverlay()
                voiceCoordinator.syncOverlayService(preferences.systemOverlayEnabled)
                chatViewModel.onAppResumeSync()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val destinations = remember {
        listOf(
            StudioTabDestination(
                route = "chat",
                label = "Chat",
                selectedIcon = Icons.Filled.ChatBubble,
                unselectedIcon = Icons.Outlined.ChatBubbleOutline,
                testTag = "bottom_nav_chat"
            ),
            StudioTabDestination(
                route = "creations",
                label = "Projects",
                selectedIcon = Icons.Filled.GridView,
                unselectedIcon = Icons.Outlined.GridView,
                testTag = "bottom_nav_creations"
            ),
            StudioTabDestination(
                route = "settings",
                label = "Settings",
                selectedIcon = Icons.Filled.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                testTag = "bottom_nav_settings"
            )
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
    val keyStatuses by mainViewModel.keyStatuses.collectAsStateWithLifecycle()
    val catalog by mainViewModel.catalog.collectAsStateWithLifecycle()
    val providerHealth by mainViewModel.providerHealth.collectAsStateWithLifecycle()
    val connectedProviderIds by mainViewModel.connectedProviderIds.collectAsStateWithLifecycle()
    LaunchedEffect(catalog, connectedProviderIds) {
        chatViewModel.updateProviderContext(catalog, connectedProviderIds)
    }
    val syncStatus by mainViewModel.syncStatus.collectAsStateWithLifecycle()
    val availableDeviceVoices by mainViewModel.availableDeviceVoices.collectAsStateWithLifecycle()
    val activeVoiceLabel by mainViewModel.activeVoiceLabel.collectAsStateWithLifecycle()
    val voiceTestStatus by mainViewModel.voiceTestStatus.collectAsStateWithLifecycle()
    val networkStatus by mainViewModel.networkStatus.collectAsStateWithLifecycle()
    val workspaceSnapshot by mainViewModel.workspaceSnapshot.collectAsStateWithLifecycle()
    val pendingWorkspaceConsent by mainViewModel.pendingWorkspaceConsent.collectAsStateWithLifecycle()
    val workspaceActionMessage by mainViewModel.workspaceActionMessage.collectAsStateWithLifecycle()
    val remoteComputeState by mainViewModel.remoteComputeState.collectAsStateWithLifecycle()
    val githubDevicePrompt by mainViewModel.githubDevicePrompt.collectAsStateWithLifecycle()
    val githubDeviceStatus by mainViewModel.githubDeviceStatus.collectAsStateWithLifecycle()
    val projectConstitutionText by mainViewModel.activeConstitutionText.collectAsStateWithLifecycle()
    val projectMemories by mainViewModel.activeProjectMemories.collectAsStateWithLifecycle()
    val projectCachedFiles by mainViewModel.activeProjectCachedFiles.collectAsStateWithLifecycle()
    val projectPatches by mainViewModel.activeProjectPatches.collectAsStateWithLifecycle()

    val currentUser by remember { safeFirebaseUserFlow(context) }
        .collectAsStateWithLifecycle(safeCurrentFirebaseUser(context))
    var lastAutoSyncedUid by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(currentUser?.uid) {
        val uid = currentUser?.uid
        if (!uid.isNullOrBlank() && uid != lastAutoSyncedUid) {
            lastAutoSyncedUid = uid
            mainViewModel.triggerCloudSync(silent = true)
        } else if (uid == null) {
            lastAutoSyncedUid = null
        }
    }
    val latestHasSeenSignInPrompt by rememberUpdatedState(preferences.hasSeenSignInPrompt)
    LaunchedEffect(Unit) {
        if (!hasAttemptedLaunchAuth) {
            hasAttemptedLaunchAuth = true
            if (currentUser == null) {
                if (!latestHasSeenSignInPrompt) {
                    showSignInSheet = true
                }
                attemptAutoSignIn(
                    context = context,
                    credentialManager = launchCredentialManager,
                    scope = launchScope,
                    onAuthSuccess = {
                        showSignInSheet = false
                        mainViewModel.markSignInPromptSeen()
                    },
                    onUnauthenticated = {
                        if (!latestHasSeenSignInPrompt) {
                            showSignInSheet = true
                        }
                    }
                )
            }
        }
    }

    var activePendingPermissionAction by remember { mutableStateOf<PendingPermissionAction?>(null) }
    val deviceActionPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = activePendingPermissionAction
        activePendingPermissionAction = null
        if (pending != null) {
            if (granted) {
                val retryOutcome = DeviceActionHelper.executeActionJson(context, pending.rawJson)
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
    val pendingDevicePermission by PendingDevicePermissionBus.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingDevicePermission) {
        val req = PendingDevicePermissionBus.consume() ?: return@LaunchedEffect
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
    val streamingSegments by chatViewModel.streamingSegments.collectAsStateWithLifecycle()
    val isGenerating by chatViewModel.isGenerating.collectAsStateWithLifecycle()
    val chatError by chatViewModel.chatError.collectAsStateWithLifecycle()
    val highDemandPause by chatViewModel.highDemandPause.collectAsStateWithLifecycle()
    val compactionNotice by chatViewModel.compactionNotice.collectAsStateWithLifecycle()
    val pendingAttachments by chatViewModel.pendingAttachments.collectAsStateWithLifecycle()
    val customInstructions by chatViewModel.customInstructions.collectAsStateWithLifecycle()
    val includeKnowledge by chatViewModel.includeWorkspaceKnowledge.collectAsStateWithLifecycle()
    val isRecordingChatAudio by chatViewModel.isRecordingAudio.collectAsStateWithLifecycle()
    val transcribedDraft by chatViewModel.transcribedDraft.collectAsStateWithLifecycle()
    val voiceCallState by chatViewModel.voiceCallState.collectAsStateWithLifecycle()
    val compareResults by chatViewModel.compareResults.collectAsStateWithLifecycle()
    val toolConfirmations by chatViewModel.toolConfirmations.collectAsStateWithLifecycle()
    val activeConfirmationMessageId by chatViewModel.activeConfirmationMessageId.collectAsStateWithLifecycle()
    val roadmapState by chatViewModel.roadmapState.collectAsStateWithLifecycle()
    val activeToolStatus by chatViewModel.activeToolStatus.collectAsStateWithLifecycle()
    val pendingToolConsent by chatViewModel.pendingToolConsent.collectAsStateWithLifecycle()
    val conversationOffloadTasks by chatViewModel.conversationOffloadTasks.collectAsStateWithLifecycle()
    val messageAttachments by chatViewModel.conversationAttachments.collectAsStateWithLifecycle()
    val chatAudioPlaybackState by chatViewModel.audioPlaybackState.collectAsStateWithLifecycle()

    val duskQuotaStatus by mainViewModel.duskQuotaStatus.collectAsStateWithLifecycle()
    val duskProjects by mainViewModel.duskProjects.collectAsStateWithLifecycle()
    val activeDuskFiles by mainViewModel.activeDuskFiles.collectAsStateWithLifecycle()
    val duskTerminalHistory by mainViewModel.duskTerminalHistory.collectAsStateWithLifecycle()
    val duskTerminalCwd by mainViewModel.duskTerminalCwd.collectAsStateWithLifecycle()
    val duskWorkflowRuns by mainViewModel.duskWorkflowRuns.collectAsStateWithLifecycle()
    val duskBuildStatus by mainViewModel.duskBuildStatus.collectAsStateWithLifecycle()
    val activeDuskPlanState by mainViewModel.activeDuskPlanState.collectAsStateWithLifecycle()

    val planModeEnabled by chatViewModel.planModeEnabled.collectAsStateWithLifecycle()
    val pendingPlanProposal by chatViewModel.pendingPlanProposal.collectAsStateWithLifecycle()
    val autoTodos by chatViewModel.autoTodos.collectAsStateWithLifecycle()
    val firstProjectStoragePromptVisible by chatViewModel.firstProjectStoragePromptVisible.collectAsStateWithLifecycle()
    val restoredComposerDraft by chatViewModel.restoredComposerDraft.collectAsStateWithLifecycle()
    val activeStepExecution by chatViewModel.activeStepExecution.collectAsStateWithLifecycle()
    val turnCheckpointsByProject by chatViewModel.turnCheckpointsByProject.collectAsStateWithLifecycle()
    val activeSteeringMode by chatViewModel.activeSteeringMode.collectAsStateWithLifecycle()
    val activeProjectIdForChat = remember(conversations, activeConvId) {
        val conv = conversations.firstOrNull { it.id == activeConvId }
        conv?.boundProjectId?.takeIf { it.isNotBlank() }
            ?: activeConvId?.let { cid -> "proj_${cid.takeLast(10).replace(Regex("[^A-Za-z0-9_-]"), "_")}" }
    }
    val activeTurnCheckpoint = activeProjectIdForChat?.let { turnCheckpointsByProject[it] }

    var showDuskSheet by rememberSaveable { mutableStateOf(false) }
    var duskInitialProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var duskInitialFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var duskInitialTab by rememberSaveable { mutableIntStateOf(0) }

    fun openOffloadedCreation(task: OffloadedTaskState) {
        val localFile = task.localArtifactPath.takeIf { it.isNotBlank() }?.let { java.io.File(it) }
        if (localFile != null && localFile.exists()) {
            val gwIntent = android.content.Intent(context, GameWindowActivity::class.java).apply {
                data = android.net.Uri.parse("aio://app/${task.localCreationId.ifBlank { task.taskId }}")
                putExtra("EXTRA_GAME_PATH", localFile.absolutePath)
                putExtra("EXTRA_GAME_TITLE", task.title.ifBlank { "Cloud Creation" })
                putExtra("EXTRA_APP_HASH", task.localCreationId.ifBlank { task.taskId })
                addFlags(
                    android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                        android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            runCatching { context.startActivity(gwIntent) }
        } else {
            navigateTo("creations")
        }
    }

    var pendingConsentIsTool by remember { mutableStateOf(false) }
    val workspaceConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val wasTool = pendingConsentIsTool
        pendingConsentIsTool = false
        val granted = result.resultCode == Activity.RESULT_OK
        if (wasTool) {
            chatViewModel.onToolConsentCompleted(granted = granted)
        }
        if (granted) {
            mainViewModel.onWorkspaceConsentResult(result.data)
        } else {
            mainViewModel.onWorkspaceConsentResult(null)
        }
    }
    LaunchedEffect(pendingWorkspaceConsent) {
        val sender = pendingWorkspaceConsent ?: return@LaunchedEffect
        pendingConsentIsTool = false
        runCatching {
            workspaceConsentLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }.onFailure {
            mainViewModel.onWorkspaceConsentResult(null)
        }
    }
    LaunchedEffect(pendingToolConsent) {
        val sender = pendingToolConsent ?: return@LaunchedEffect
        pendingConsentIsTool = true
        runCatching {
            workspaceConsentLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }.onFailure {
            chatViewModel.onToolConsentCompleted(granted = false)
        }
    }

    val creativeAssets by creativeViewModel.assets.collectAsStateWithLifecycle()
    val creativePlayingPath by creativeViewModel.playingFilePath.collectAsStateWithLifecycle()
    val creativePlaybackState by creativeViewModel.audioPlaybackState.collectAsStateWithLifecycle()

    val devFiles by studiosViewModel.devFiles.collectAsStateWithLifecycle()
    val creationCandidateMessages by studiosViewModel.creationCandidateMessages.collectAsStateWithLifecycle()
    val starredCreationIds by studiosViewModel.starredCreationIds.collectAsStateWithLifecycle()
    val creationCheckpoints by studiosViewModel.creationCheckpoints.collectAsStateWithLifecycle()
    val lastCleanupNotice by studiosViewModel.lastCleanupNotice.collectAsStateWithLifecycle()
    val canUndoCleanup by studiosViewModel.canUndoCleanup.collectAsStateWithLifecycle()
    val pendingRetentionCleanup by studiosViewModel.pendingRetentionCleanup.collectAsStateWithLifecycle()
    val activeTombstones by studiosViewModel.activeTombstones.collectAsStateWithLifecycle()
    val duskProjectManifests by studiosViewModel.duskProjectManifests.collectAsStateWithLifecycle()
    val modularMigrationNotice by studiosViewModel.modularMigrationNotice.collectAsStateWithLifecycle()
    val canUndoModularMigration by studiosViewModel.canUndoModularMigration.collectAsStateWithLifecycle()
    val knowledgeNodes by studiosViewModel.knowledgeNodes.collectAsStateWithLifecycle()
    val activeCooldowns by chatViewModel.activeCooldowns.collectAsStateWithLifecycle()
    val activeAutoFallbackEnabled by chatViewModel.activeAutoFallbackEnabled.collectAsStateWithLifecycle()
    val webUsageSnapshot by chatViewModel.webUsageSnapshot.collectAsStateWithLifecycle()
    val activeAccountLabel by chatViewModel.activeAccountLabel.collectAsStateWithLifecycle()
    val rateLimitAskPrompt by chatViewModel.rateLimitAskPrompt.collectAsStateWithLifecycle()
    val emptyReplyPrompt by chatViewModel.emptyReplyPrompt.collectAsStateWithLifecycle()
    val recoverableJournal by chatViewModel.recoverableJournal.collectAsStateWithLifecycle()
    val activeAgentEvents by chatViewModel.activeAgentEvents.collectAsStateWithLifecycle()
    val interruptedRuns by chatViewModel.interruptedRuns.collectAsStateWithLifecycle()
    val activeSyncCursor by mainViewModel.activeSyncCursor.collectAsStateWithLifecycle()
    val pendingFixPrompt by PendingCreationFixBus.pendingPrompt.collectAsStateWithLifecycle()
    val pendingFixRequest by PendingCreationFixBus.pendingRequest.collectAsStateWithLifecycle()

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

    val latestWorkspaceId by rememberUpdatedState(preferences.activeWorkspaceId)
    val latestSystemPrompt by rememberUpdatedState(activeWorkspace?.systemInstructions.orEmpty())
    val latestKnowledgeSummary by rememberUpdatedState(workspaceKnowledgeSummary)
    val latestCatalog by rememberUpdatedState(catalog)

    LaunchedEffect(pendingFixPrompt, pendingFixRequest) {
        val structured = PendingCreationFixBus.consumeStructured()
        if (structured != null) {
            navigateTo("chat")
            chatViewModel.sendStructuredRepairRequest(
                request = structured,
                workspaceId = latestWorkspaceId,
                workspaceSystemPrompt = latestSystemPrompt,
                knowledgeContextSummary = latestKnowledgeSummary,
                catalog = latestCatalog
            )
            return@LaunchedEffect
        }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp
            val showBottomNav = !isWideScreen

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (isWideScreen) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)
                        ) {
                            Spacer(Modifier.size(8.dp))
                            destinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = if (tokens.isDark) 0.16f else 0.12f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = "chat",
                        enterTransition = { fadeIn(tween(110, easing = FastOutSlowInEasing)) },
                        exitTransition = { fadeOut(tween(80, easing = FastOutSlowInEasing)) },
                        popEnterTransition = { fadeIn(tween(110, easing = FastOutSlowInEasing)) },
                        popExitTransition = { fadeOut(tween(85, easing = FastOutSlowInEasing)) },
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
                                streamingSegments = streamingSegments,
                                isGenerating = isGenerating,
                                chatError = chatError,
                                compactionNotice = compactionNotice,
                                isOnline = networkStatus.isOnline,
                                toolConfirmations = toolConfirmations,
                                activeConfirmationMessageId = activeConfirmationMessageId,
                                roadmapState = roadmapState,
                                activeToolStatus = activeToolStatus,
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
                                hasBottomNavBar = showBottomNav,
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
                                onRetryError = {
                                    val blockedId = roadmapState?.blockedPointId
                                    if (!blockedId.isNullOrBlank()) {
                                        chatViewModel.retryBlockedPoint(
                                            pointId = blockedId,
                                            workspaceId = preferences.activeWorkspaceId,
                                            workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                            knowledgeContextSummary = workspaceKnowledgeSummary,
                                            catalog = catalog
                                        )
                                    } else {
                                        chatViewModel.regenerateLastResponse(
                                            workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                            knowledgeContextSummary = workspaceKnowledgeSummary,
                                            catalog = catalog
                                        )
                                    }
                                },
                                onApproveTool = { msgId, invId -> chatViewModel.approveToolConfirmation(msgId, invId) },
                                onSkipTool = { msgId, invId -> chatViewModel.skipToolConfirmation(msgId, invId) },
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
                                        openInEditor = false
                                    )
                                    navigateTo("creations")
                                },
                                currentUser = currentUser,
                                cachedAvatarPath = preferences.cachedGoogleAvatarPath,
                                cachedUserName = preferences.cachedGoogleName,
                                onOpenSignIn = {
                                    accountReturnRoute = "chat"
                                    navController.navigate("account") {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenProviderSetup = { pid -> setupProviderTarget = pid },
                                onRetryCodingEngine = { msg ->
                                    chatViewModel.retryWithCodingEngine(
                                        assistantMessage = msg,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog,
                                        connectedProviderIds = connectedProviderIds
                                    )
                                },
                                offloadTasks = conversationOffloadTasks,
                                onOpenOffloadedCreation = { task -> openOffloadedCreation(task) },
                                onRefreshOffloadTask = { mainViewModel.refreshOffloadTasksNow() },
                                developerMode = preferences.developerMode,
                                aioTier = preferences.aioTier,
                                onSelectAioTier = { mainViewModel.setAioTier(it) },
                                highDemandPause = highDemandPause,
                                onRetryHighDemand = {
                                    chatViewModel.retryPausedRequest(
                                        workspaceId = preferences.activeWorkspaceId,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                onSwitchTierAndRetry = { tier ->
                                    chatViewModel.switchTierAndRetry(
                                        tier = tier,
                                        workspaceId = preferences.activeWorkspaceId,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                onDismissHighDemand = { chatViewModel.dismissHighDemandPause() },
                                onSwitchWebAccount = { navigateTo("settings") },
                                audioPlaybackState = chatAudioPlaybackState,
                                onTogglePlayAudio = { chatViewModel.togglePlayAudioFile(it) },
                                onSeekAudio = { chatViewModel.seekAudio(it) },
                                onLoadPastedArtifact = { artId -> chatViewModel.loadPastedArtifactContent(artId) },
                                activeCooldowns = activeCooldowns,
                                autoFallbackEnabled = activeAutoFallbackEnabled,
                                onToggleAutoFallback = { chatViewModel.setAutoFallbackEnabled(it) },
                                onRetryCooldown = { chatViewModel.retryCooldownNow(it) },
                                syncCursor = activeSyncCursor,
                                messageAttachments = messageAttachments,
                                onProceedPlan = {
                                    chatViewModel.proceedWithPlan(
                                        workspaceId = preferences.activeWorkspaceId,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                planModeEnabled = planModeEnabled,
                                autoTodos = autoTodos,
                                onTogglePlanMode = { chatViewModel.togglePlanMode() },
                                pendingPlanProposal = pendingPlanProposal,
                                onRevisePlan = { feedback ->
                                    chatViewModel.revisePlan(
                                        feedback = feedback,
                                        workspaceId = preferences.activeWorkspaceId,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                onDismissPlanProposal = { chatViewModel.dismissPlanProposal() },
                                restoredComposerDraft = restoredComposerDraft,
                                onConsumeRestoredDraft = { chatViewModel.consumeRestoredComposerDraft() },
                                activeStepExecution = activeStepExecution,
                                firstProjectStoragePromptVisible = firstProjectStoragePromptVisible,
                                defaultStorageBackend = preferences.defaultStorageBackend,
                                onSelectFirstProjectStorage = { backend -> chatViewModel.confirmFirstProjectStorage(backend) },
                                onDismissFirstProjectStoragePrompt = { chatViewModel.dismissFirstProjectStoragePrompt() },
                                onOpenDuskWorkspace = {
                                    duskInitialFilePath = null
                                    duskInitialTab = 0
                                    showDuskSheet = true
                                },
                                onOpenDuskFile = { pid, rel ->
                                    duskInitialProjectId = pid
                                    duskInitialFilePath = rel.takeIf { it.isNotBlank() }
                                    duskInitialTab = 0
                                    showDuskSheet = true
                                },
                                onEditPlanPoint = { pointId, newTitle, newCheckHint ->
                                    chatViewModel.editPlanPoint(pointId, newTitle, newCheckHint)
                                },
                                onRetryBlockedPoint = { pointId ->
                                    chatViewModel.retryBlockedPoint(
                                        pointId = pointId,
                                        workspaceId = preferences.activeWorkspaceId,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                onSkipBlockedPoint = { pointId ->
                                    chatViewModel.skipBlockedPoint(
                                        pointId = pointId,
                                        workspaceId = preferences.activeWorkspaceId,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                onRevertPlanChange = {
                                    chatViewModel.revertPlanChange()
                                },
                                webUsageSnapshot = webUsageSnapshot,
                                activeAccountLabel = activeAccountLabel,
                                rateLimitAskPrompt = rateLimitAskPrompt,
                                onRateLimitAction = { chatViewModel.handleRateLimitAction(it) },
                                onDismissRateLimitAsk = { chatViewModel.dismissRateLimitAsk() },
                                emptyReplyPrompt = emptyReplyPrompt,
                                onRetryEmptyReply = {
                                    chatViewModel.retryEmptyReply(
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                onContinueOnGeminiSite = {
                                    runCatching {
                                        val intent = android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse("https://gemini.google.com/app")
                                        )
                                        context.startActivity(intent)
                                    }
                                },
                                onSyncRemoteChats = { chatViewModel.syncRemoteChats() },
                                geminiConnectionMode = preferences.geminiConnectionMode,
                                activeWebAccountId = preferences.activeWebAccountId,
                                dockedCallTray = if (voiceCallState.isOpen && voiceCallState.isMinimized) {
                                    {
                                        com.example.ui.components.FloatingCallTray(
                                            state = voiceCallState,
                                            owningChatTitle = voiceCallState.boundConversationTitle?.takeIf { it.isNotBlank() }
                                                ?: conversations.firstOrNull { it.id == activeConvId }?.title?.ifBlank { "Current chat" }
                                                ?: "Current chat",
                                            reducedMotionEnabled = preferences.reducedMotionEnabled,
                                            leftHandedTrayEnabled = preferences.leftHandedTrayEnabled,
                                            onExpandToFullCall = { chatViewModel.setVoiceCallMinimized(false) },
                                            onToggleMute = { chatViewModel.toggleMuteVoice() },
                                            onEndCall = { chatViewModel.stopVoiceCall() },
                                            onCycleAudioRoute = { chatViewModel.cycleVoiceAudioRoute() },
                                            onInterruptSpeaking = { chatViewModel.interruptVoiceAndListen() },
                                            onSendTypedMessage = { text ->
                                                chatViewModel.sendTypedMessageInActiveVoiceCall(text)
                                            },
                                            onJumpToChat = { navigateTo("chat") }
                                        )
                                    }
                                } else null,
                                recoverableJournal = recoverableJournal,
                                onContinueRecoveredJournal = { chatViewModel.continueRecoveredJournal() },
                                onRetryRecoveredJournal = {
                                    chatViewModel.retryRecoveredJournal(
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                onDismissRecoveredJournal = { chatViewModel.dismissRecoveredJournal() },
                                agentEvents = activeAgentEvents,
                                interruptedRuns = interruptedRuns,
                                onResumeInterruptedRun = { run ->
                                    chatViewModel.resumeInterruptedRun(
                                        item = run,
                                        workspaceSystemPrompt = activeWorkspace?.systemInstructions.orEmpty(),
                                        knowledgeContextSummary = workspaceKnowledgeSummary,
                                        catalog = catalog
                                    )
                                },
                                onDismissInterruptedRun = { runId -> chatViewModel.dismissInterruptedRun(runId) },
                                onDeleteConversationWithRemote = { convId, alsoDeleteRemote ->
                                    chatViewModel.deleteConversationWithRemote(convId, alsoDeleteRemote)
                                },
                                turnCheckpoint = activeTurnCheckpoint,
                                activeSteeringMode = activeSteeringMode,
                                onSetSteeringMode = { chatViewModel.setSteeringMode(it) },
                                onRollbackTurn = { chatViewModel.rollbackLatestTurnCheckpoint(activeProjectIdForChat) },
                                onRebuildClean = { chatViewModel.rebuildCleanFromSpec(activeProjectIdForChat) }
                            )
                        }

                        composable("creations") {
                            CreationsScreen(
                                devFiles = devFiles,
                                creationMessages = creationCandidateMessages,
                                creativeAssets = creativeAssets,
                                starredCreationIds = starredCreationIds,
                                isOnline = networkStatus.isOnline,
                                isSignedIn = currentUser != null,
                                onBackupToDrive = { mainViewModel.backupWorkspacesToDrive() },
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
                                canUndoCleanup = canUndoCleanup,
                                onUndoCleanup = { studiosViewModel.undoLastUnstarredWipe() },
                                showUnstarredDrafts = preferences.showUnstarredDrafts,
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
                                onSaveCodeChanges = { existingFile, title, language, updatedContent ->
                                    if (existingFile != null) {
                                        studiosViewModel.saveDevFile(existingFile.copy(content = updatedContent))
                                    } else {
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
                                            content = updatedContent,
                                            openInEditor = false
                                        )
                                    }
                                },
                                onOpenMediaForge = {
                                    chatViewModel.startNewConversation(preferences.activeWorkspaceId)
                                    navigateTo("chat")
                                },
                                onDeleteDevFile = {
                                    studiosViewModel.deleteDevFile(it)
                                    mainViewModel.refreshDuskWorkspace()
                                },
                                onDeleteCreativeAsset = { creativeViewModel.deleteAsset(it) },
                                activeTombstones = activeTombstones,
                                duskManifestsByProjectId = (duskProjects.associateBy { it.projectId } + duskProjectManifests),
                                duskBuildStatus = duskBuildStatus,
                                onDeleteHistoricalCreation = { title, hash, pid, cid ->
                                    studiosViewModel.deleteHistoricalCreation(title, hash, pid, cid)
                                    mainViewModel.refreshDuskWorkspace()
                                },
                                onOpenInDusk = { pid ->
                                    duskInitialProjectId = pid
                                    duskInitialFilePath = null
                                    duskInitialTab = 0
                                    showDuskSheet = true
                                },
                                onRunDuskCheck = { pid -> mainViewModel.runDuskProjectCheck(pid) },
                                onBuildApkInCi = { pid, _ ->
                                    mainViewModel.triggerDuskAndroidApkBuild(pid)
                                    duskInitialProjectId = pid
                                    duskInitialFilePath = null
                                    duskInitialTab = 0
                                    showDuskSheet = true
                                },
                                modularMigrationNotice = modularMigrationNotice,
                                canUndoModularMigration = canUndoModularMigration,
                                onUndoModularMigration = { studiosViewModel.undoAutoModularMigration() },
                                onDismissModularMigrationNotice = { studiosViewModel.dismissModularMigrationNotice() },
                                onToggleFavoriteManifest = { studiosViewModel.toggleManifestFavorite(it) },
                                onExportProjectAiop = { pid -> studiosViewModel.exportProjectAiopBytes(pid) },
                                onExportProjectZip = { pid -> mainViewModel.exportDuskProjectZip(pid) },
                                onResolveBundledHtml = { pid, title -> mainViewModel.resolveDuskBundledHtml(pid, title) },
                                onImportProjectAiopBytes = { bytes ->
                                    studiosViewModel.importProjectAiopBytes(bytes)
                                    mainViewModel.refreshDuskWorkspace()
                                }
                            )
                        }

                        composable("settings") {
                            SettingsScreen(
                                preferences = preferences,
                                keyStatuses = keyStatuses,
                                currentUser = currentUser,
                                syncStatus = syncStatus,
                                isOnline = networkStatus.isOnline,
                                workspaceSnapshot = workspaceSnapshot,
                                workspaceActionMessage = workspaceActionMessage,
                                remoteComputeState = remoteComputeState,
                                voiceLabel = activeVoiceLabel,
                                availableVoices = availableDeviceVoices,
                                canDrawSystemOverlay = canDrawOverlay,
                                onSetTheme = { mainViewModel.setTheme(it) },
                                onSetThemeProfile = { mainViewModel.setThemeProfile(it) },
                                onSetIconCostume = { mainViewModel.setIconCostume(it) },
                                onSetDynamicColor = { mainViewModel.setDynamicColor(it) },
                                onSetUseGoogleAvatarAccent = { mainViewModel.setUseGoogleAvatarAccent(it) },
                                onSetCustomWallpaperColors = { p, s -> mainViewModel.setCustomWallpaperColors(p, s) },
                                onSetUnstarredRetentionDays = { mainViewModel.setUnstarredRetentionDays(it) },
                                onCleanUnstarredNow = { studiosViewModel.cleanAllUnstarredNow() },
                                canUndoCleanup = canUndoCleanup,
                                onUndoCleanup = { studiosViewModel.undoLastUnstarredWipe() },
                                onSetShowUnstarredDrafts = { mainViewModel.setShowUnstarredDrafts(it) },
                                lastCleanupNotice = lastCleanupNotice,
                                onDismissCleanupNotice = { studiosViewModel.dismissCleanupNotice() },
                                onSetExtendedVisuals = { mainViewModel.setExtendedVisuals(it) },
                                onOpenProviderSetup = { pid -> setupProviderTarget = pid },
                                onSetPaidApproval = { mainViewModel.setRequirePaidApproval(it) },
                                onSaveApiKey = { k, v -> mainViewModel.saveApiKey(k, v) },
                                onClearApiKey = { k -> mainViewModel.clearApiKey(k) },
                                onTriggerCloudSync = { mainViewModel.triggerCloudSync() },
                                onClearWorkspaceActionMessage = { mainViewModel.clearWorkspaceActionMessage() },
                                onRequestWorkspaceConsent = { serviceKey -> mainViewModel.requestWorkspaceConsent(serviceKey) },
                                onBackupWorkspacesToDrive = { mainViewModel.backupWorkspacesToDrive() },
                                onExportWorkspacesJson = { mainViewModel.exportAllWorkspacesJson() },
                                onImportWorkspacesJson = { raw -> mainViewModel.importWorkspaceFromJson(raw) },
                                onWorkspaceActionFeedback = { msg -> mainViewModel.postWorkspaceMessage(msg) },
                                onSignOutClearCache = { mainViewModel.clearCachedGoogleProfileOnSignOut() },
                                onSaveGithubToken = { mainViewModel.saveGithubCodespacesToken(it) },
                                onDisconnectGithub = { mainViewModel.disconnectGithubCodespaces() },
                                onControlCodespace = { name, action -> mainViewModel.controlCodespace(name, action) },
                                onInitializeWorkspaceRepo = { mainViewModel.initializePrivateWorkspaceRepo(true) },
                                onCreateWorkspaceCodespace = { mainViewModel.createWorkspaceCodespace() },
                                onSyncSecretsToGithub = { mainViewModel.syncKeysToGitHubSecrets() },
                                onRefreshOffloadTasks = { mainViewModel.refreshOffloadTasksNow() },
                                onOpenOffloadedCreation = { task -> openOffloadedCreation(task) },
                                onPingRemoteBridge = { mainViewModel.pingRemoteBridge(it) },
                                onRefreshRemoteCompute = { mainViewModel.refreshRemoteComputeState() },
                                onSetVoiceMode = { mainViewModel.setVoiceNaturalnessMode(it) },
                                onSetGeminiVoice = { mainViewModel.setGeminiVoiceName(it) },
                                onSetVoiceInputEngine = { mainViewModel.setVoiceInputEngine(it) },
                                onSelectDeviceVoice = { mainViewModel.selectDeviceVoice(it) },
                                onSetVoiceTuning = { r, p -> mainViewModel.setVoiceTuning(r, p) },
                                onAuditionVoice = { mainViewModel.auditionSelectedVoice() },
                                voiceTestStatus = voiceTestStatus,
                                onSetSystemOverlayEnabled = { mainViewModel.setSystemOverlayEnabled(it) },
                                onOpenOverlayPermission = {
                                    runCatching {
                                        context.startActivity(voiceCoordinator.buildOverlayPermissionIntent())
                                    }.onFailure {
                                        android.widget.Toast.makeText(
                                            context,
                                            "Overlay settings are unavailable on this device.",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                onLoadDeviceVoices = { mainViewModel.loadAvailableDeviceVoices() },
                                onReplayIntro = { showIntro = true },
                                selectedModelId = selectedModelId,
                                selectedProviderId = selectedProviderId,
                                catalog = catalog,
                                connectedProviderIds = connectedProviderIds,
                                onSelectModel = { model ->
                                    chatViewModel.selectModel(model)
                                    mainViewModel.recordRecentModel(model)
                                },
                                workspaces = workspaces,
                                onSelectWorkspace = { mainViewModel.setActiveWorkspace(it) },
                                onCreateWorkspace = { name, instructions ->
                                    mainViewModel.createOrUpdateWorkspace(
                                        id = null,
                                        name = name,
                                        description = "",
                                        systemInstructions = instructions,
                                        projectTarget = "",
                                        remoteEndpoint = ""
                                    )
                                },
                                onDeleteWorkspace = { mainViewModel.deleteWorkspace(it) },
                                onSetDeveloperMode = { mainViewModel.setDeveloperMode(it) },
                                onSetAutoApproveActions = { mainViewModel.setAutoApproveActions(it) },
                                githubDevicePrompt = githubDevicePrompt,
                                githubDeviceStatus = githubDeviceStatus,
                                onStartGithubDeviceFlow = { mainViewModel.startGithubDeviceFlow(it) },
                                onCancelGithubDeviceFlow = { mainViewModel.cancelGithubDeviceFlow() },
                                onOpenAccountPage = {
                                    accountReturnRoute = "settings"
                                    navController.navigate("account") {
                                        launchSingleTop = true
                                    }
                                },
                                projectConstitutionText = projectConstitutionText,
                                projectMemories = projectMemories,
                                projectCachedFiles = projectCachedFiles,
                                projectPatches = projectPatches,
                                onOpenProjectMemory = { mainViewModel.refreshProjectMemorySnapshot() },
                                onSaveProjectConstitution = { mainViewModel.saveProjectConstitution(it) },
                                onResetProjectConstitution = { mainViewModel.resetProjectConstitution() },
                                onDeleteProjectMemory = { mainViewModel.deleteProjectMemoryEntry(it) },
                                onConsolidateProjectMemory = { mainViewModel.consolidateProjectMemoryNow() },
                                onClearProjectMemory = { mainViewModel.clearActiveProjectMemory() },
                                onOpenDuskWorkspace = {
                                    duskInitialFilePath = null
                                    duskInitialTab = 0
                                    showDuskSheet = true
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        composable("account") {
                            AccountConnectionsScreen(
                                currentUser = currentUser,
                                preferences = preferences,
                                isOnline = networkStatus.isOnline,
                                syncStatus = syncStatus,
                                workspaceSnapshot = workspaceSnapshot,
                                workspaceActionMessage = workspaceActionMessage,
                                remoteComputeState = remoteComputeState,
                                githubDevicePrompt = githubDevicePrompt,
                                githubDeviceStatus = githubDeviceStatus,
                                onBack = {
                                    if (!navController.popBackStack()) {
                                        navigateTo(accountReturnRoute)
                                    }
                                },
                                onClearWorkspaceActionMessage = { mainViewModel.clearWorkspaceActionMessage() },
                                onSetUseGoogleAvatarAccent = { mainViewModel.setUseGoogleAvatarAccent(it) },
                                onRequestWorkspaceConsent = { serviceKey -> mainViewModel.requestWorkspaceConsent(serviceKey) },
                                onBackupWorkspacesToDrive = { mainViewModel.backupWorkspacesToDrive() },
                                onExportWorkspacesJson = { mainViewModel.exportAllWorkspacesJson() },
                                onImportWorkspacesJson = { raw -> mainViewModel.importWorkspaceFromJson(raw) },
                                onWorkspaceActionFeedback = { msg -> mainViewModel.postWorkspaceMessage(msg) },
                                onTriggerCloudSync = { mainViewModel.triggerCloudSync() },
                                onRefreshWorkspaceStatus = {
                                    mainViewModel.refreshWorkspaceStatus()
                                    mainViewModel.refreshRemoteComputeState()
                                },
                                onSignOutClearCache = { mainViewModel.clearCachedGoogleProfileOnSignOut() },
                                onSaveGithubToken = { mainViewModel.saveGithubCodespacesToken(it) },
                                onDisconnectGithub = { mainViewModel.disconnectGithubCodespaces() },
                                onControlCodespace = { name, action -> mainViewModel.controlCodespace(name, action) },
                                onInitializeWorkspaceRepo = { mainViewModel.initializePrivateWorkspaceRepo(true) },
                                onCreateWorkspaceCodespace = { mainViewModel.createWorkspaceCodespace() },
                                onSyncSecretsToGithub = { mainViewModel.syncKeysToGitHubSecrets() },
                                onRefreshOffloadTasks = { mainViewModel.refreshOffloadTasksNow() },
                                onOpenOffloadedCreation = { task -> openOffloadedCreation(task) },
                                onPingRemoteBridge = { mainViewModel.pingRemoteBridge(it) },
                                onRefreshRemoteCompute = { mainViewModel.refreshRemoteComputeState() },
                                onStartGithubDeviceFlow = { mainViewModel.startGithubDeviceFlow(it) },
                                onCancelGithubDeviceFlow = { mainViewModel.cancelGithubDeviceFlow() },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = !networkStatus.isOnline) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("global_offline_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = stringResource(R.string.cd_offline_status),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.offline_banner_message),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (showBottomNav) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars,
                        modifier = Modifier.testTag("aio_bottom_nav")
                    ) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                        modifier = Modifier.size(21.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = navColors,
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }

            if (voiceCallState.isOpen && voiceCallState.isMinimized && currentRoute != "chat") {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = if (showBottomNav) 84.dp else 12.dp)
                ) {
                    com.example.ui.components.FloatingCallTray(
                        state = voiceCallState,
                        owningChatTitle = voiceCallState.boundConversationTitle?.takeIf { it.isNotBlank() }
                            ?: conversations.firstOrNull { it.id == activeConvId }?.title?.ifBlank { "Current chat" }
                            ?: "Current chat",
                        reducedMotionEnabled = preferences.reducedMotionEnabled,
                        leftHandedTrayEnabled = preferences.leftHandedTrayEnabled,
                        onExpandToFullCall = { chatViewModel.setVoiceCallMinimized(false) },
                        onToggleMute = { chatViewModel.toggleMuteVoice() },
                        onEndCall = { chatViewModel.stopVoiceCall() },
                        onCycleAudioRoute = { chatViewModel.cycleVoiceAudioRoute() },
                        onInterruptSpeaking = { chatViewModel.interruptVoiceAndListen() },
                        onSendTypedMessage = { text ->
                            chatViewModel.sendTypedMessageInActiveVoiceCall(text)
                        },
                        onJumpToChat = { navigateTo("chat") }
                    )
                }
            }
        }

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
                onCycleAudioRoute = { chatViewModel.cycleVoiceAudioRoute() },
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
                    runCatching {
                        context.startActivity(voiceCoordinator.buildOverlayPermissionIntent())
                    }.onFailure {
                        android.widget.Toast.makeText(
                            context,
                            "Overlay settings are unavailable on this device.",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                developerMode = preferences.developerMode,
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
                title = { Text("Keep Live Voice Control Active?") },
                text = {
                    Text(
                        "Allow 'Display over other apps' to keep floating voice controls accessible over other apps during active sessions."
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        showOverlayPromptDialog = false
                        chatViewModel.setVoiceCallMinimized(true)
                        runCatching {
                            context.startActivity(voiceCoordinator.buildOverlayPermissionIntent())
                        }.onFailure {
                            android.widget.Toast.makeText(
                                context,
                                "Overlay settings are unavailable on this device.",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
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

        if (showSignInSheet) {
            GoogleSignInWelcomeScreen(
                isOnline = networkStatus.isOnline,
                onSignedIn = {
                    showSignInSheet = false
                    mainViewModel.markSignInPromptSeen()
                    mainViewModel.triggerCloudSync()
                },
                onContinueLocal = {
                    showSignInSheet = false
                    mainViewModel.markSignInPromptSeen()
                },
                onDismiss = {
                    showSignInSheet = false
                    mainViewModel.markSignInPromptSeen()
                },
                showCloseButton = preferences.hasSeenSignInPrompt
            )
        }

        if (showDuskSheet) {
            DuskWorkspaceSheet(
                quotaStatus = duskQuotaStatus,
                projects = duskProjects,
                activeFiles = activeDuskFiles,
                terminalHistory = duskTerminalHistory,
                terminalCwd = duskTerminalCwd,
                workflowRuns = duskWorkflowRuns,
                defaultStorageBackend = preferences.defaultStorageBackend,
                initialProjectId = duskInitialProjectId,
                initialFilePath = duskInitialFilePath,
                initialTab = duskInitialTab,
                onSelectProject = { pid -> mainViewModel.refreshDuskWorkspace(pid) },
                onReadFile = { pid, rel -> mainViewModel.readDuskFileText(pid, rel) },
                onSaveFile = { pid, rel, content -> mainViewModel.saveDuskFileText(pid, rel, content) },
                onExecuteCommand = { cmd, pid -> mainViewModel.executeDuskShellCommand(cmd, pid) },
                onClearTerminal = { mainViewModel.clearDuskTerminal() },
                onSyncProject = { pid, backend -> mainViewModel.syncProjectToCloud(pid, backend) },
                onBuildAndroidApk = { pid -> mainViewModel.triggerDuskAndroidApkBuild(pid) },
                onRefreshWorkflowRuns = { mainViewModel.refreshDuskWorkflowRuns() },
                onExportAiop = { pid ->
                    launchScope.launch {
                        val exported = mainViewModel.exportDuskProjectAiop(pid)
                        if (exported != null) {
                            val (fileName, bytes) = exported
                            val shared = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    val outFile = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
                                        .let { dir -> java.io.File(dir, fileName).apply { writeBytes(bytes) } }
                                    androidx.core.content.FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        outFile
                                    )
                                }.getOrNull()
                            }
                            if (shared != null) {
                                val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "application/octet-stream"
                                    putExtra(android.content.Intent.EXTRA_STREAM, shared)
                                    putExtra(android.content.Intent.EXTRA_SUBJECT, fileName)
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(android.content.Intent.createChooser(sendIntent, "Share $fileName"))
                                }.onFailure {
                                    android.widget.Toast.makeText(context, "Unable to open share sheet.", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                android.widget.Toast.makeText(context, "Could not prepare .aiop archive.", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            android.widget.Toast.makeText(context, "Could not export .aiop archive.", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onExportZip = { pid ->
                    launchScope.launch {
                        val exported = mainViewModel.exportDuskProjectZip(pid)
                        if (exported != null) {
                            val (fileName, bytes) = exported
                            val shared = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    val outFile = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
                                        .let { dir -> java.io.File(dir, fileName).apply { writeBytes(bytes) } }
                                    androidx.core.content.FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        outFile
                                    )
                                }.getOrNull()
                            }
                            if (shared != null) {
                                val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(android.content.Intent.EXTRA_STREAM, shared)
                                    putExtra(android.content.Intent.EXTRA_SUBJECT, fileName)
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(android.content.Intent.createChooser(sendIntent, "Share $fileName"))
                                }.onFailure {
                                    android.widget.Toast.makeText(context, "Unable to open share sheet.", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                android.widget.Toast.makeText(context, "Could not prepare .zip archive.", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            android.widget.Toast.makeText(context, "Could not export .zip archive.", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onRunProjectCheck = { pid -> mainViewModel.runDuskProjectCheck(pid) },
                buildStatus = duskBuildStatus,
                planState = activeDuskPlanState,
                boundProjectId = activeBoundProjectId,
                onUseProjectInChat = { pid, title ->
                    chatViewModel.bindConversationToProject(pid, title)
                    showDuskSheet = false
                    navigateTo("chat")
                },
                onChangeProjectStorage = { pid, backend ->
                    mainViewModel.setProjectAndDefaultStorageBackend(pid, backend)
                },
                onDismiss = { showDuskSheet = false }
            )
        }

        KineticIntroOverlay(
            visible = showIntro,
            onDismiss = { showIntro = false }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingVoiceCallOrb(
    state: VoiceCallUiState,
    developerMode: Boolean = false,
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
            animation = tween(1200, easing = FastOutSlowInEasing),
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
                shape = RoundedCornerShape(12.dp),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .testTag("floating_voice_orb_quick_menu")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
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

        val peekText = when {
            state.liveUserPartial.isNotBlank() -> "You: ${state.liveUserPartial}"
            state.currentReplyPartial.isNotBlank() -> state.currentReplyPartial
            state.transcriptTurns.isNotEmpty() -> {
                val last = state.transcriptTurns.last()
                val speaker = if (last.isUser) "You" else if (developerMode) state.modelName else "AIO"
                "$speaker: ${last.text}"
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
                    shape = RoundedCornerShape(12.dp),
                    shadowElevation = 2.dp,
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
                                text = state.displayBadge(developerMode).uppercase(),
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
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMedium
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
                    .shadow(if (extendedVisuals) 8.dp else 4.dp, CircleShape)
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
                            cap = StrokeCap.Square,
                            join = StrokeJoin.Miter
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
