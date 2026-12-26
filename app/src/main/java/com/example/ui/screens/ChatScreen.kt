package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.rememberCoroutineScope
import android.widget.Toast
import com.example.ai.ProgressiveContextReader
import com.example.engine.ChatAttachmentLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.google.firebase.auth.FirebaseUser
import java.io.File
import com.example.ai.AgenticRoadmapState
import com.example.ai.CatalogModel
import com.example.ai.ChatAttachment
import com.example.ai.ProviderId
import com.example.data.local.ChatAttachmentEntity
import com.example.data.local.ConversationEntity
import com.example.data.local.LocalSourceArtifactEntity
import com.example.data.local.MessageEntity
import com.example.data.local.ProviderCooldownEntity
import com.example.data.local.SyncCursorEntity
import com.example.engine.AioStagedCreationEngine
import com.example.engine.AioToolInvocation
import com.example.engine.CreationProject
import com.example.engine.ChatAttachmentStore
import com.example.engine.CrashRecoveryCoordinator
import com.example.engine.DeviceActionHelper
import com.example.engine.OffloadedTaskState
import com.example.engine.ToolConfirmationStatus
import com.example.engine.TurnSegment
import com.example.engine.TurnTimelineCodec
import com.example.data.local.AioTier
import com.example.ui.components.AioOrbitalEmblem
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.AioTierPickerBottomSheet
import com.example.ui.components.ArtifactCategory
import com.example.ui.components.CitationsChipRow
import com.example.ui.components.DotMatrixDraftCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.GitHubReleaseCelebrationDialog
import com.example.ui.components.InterleavedTurnContent
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.ModelPickerBottomSheet
import com.example.ui.components.OffloadedTaskCard
import com.example.ui.components.PaidApprovalDialog
import com.example.ui.components.ProviderEmblemIcon
import com.example.ui.components.ReasoningStatusHeader
import com.example.ui.components.StudioIconKind
import com.example.ui.components.ThumbnailLifecycleState
import com.example.ui.components.WorkSummarySheet
import com.example.ui.components.parseCitationsJson
import com.example.ui.theme.EditorialGreenDark
import com.example.ui.theme.EditorialGreenLight
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.viewmodel.HighDemandPauseState
import com.example.viewmodel.PlanProposalUi
import com.example.data.local.ProjectStorageBackend
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Assignment
import com.example.voice.VoiceCallUiState
import com.example.gemini.protocol.UsageSnapshot
import com.example.ui.components.EmptyReplyCard
import com.example.ui.components.EmptyReplyPromptUi
import com.example.ui.components.RateLimitAskAction
import com.example.ui.components.RateLimitAskDialog
import com.example.ui.components.RateLimitAskPromptUi
import com.example.ui.components.TurnCheckpointActionBar

@Composable
private fun AioToolConfirmationCard(
    invocation: AioToolInvocation,
    isOnline: Boolean,
    onApprove: () -> Unit,
    onSkip: () -> Unit
) {
    val blockedOffline = invocation.requiresNetwork && !isOnline && invocation.status == ToolConfirmationStatus.PENDING
    val isDark = LocalAioVisualTokens.current.isDark
    val statusColor = when (invocation.status) {
        ToolConfirmationStatus.APPROVED_DONE -> if (isDark) EditorialGreenDark else EditorialGreenLight
        ToolConfirmationStatus.FAILED -> MaterialTheme.colorScheme.error
        ToolConfirmationStatus.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
        ToolConfirmationStatus.RUNNING -> MaterialTheme.colorScheme.primary
        ToolConfirmationStatus.PENDING -> MaterialTheme.colorScheme.primary
    }
    val statusLabel = when (invocation.status) {
        ToolConfirmationStatus.PENDING -> stringResource(R.string.tool_status_pending)
        ToolConfirmationStatus.RUNNING -> stringResource(R.string.tool_status_running)
        ToolConfirmationStatus.APPROVED_DONE -> stringResource(R.string.tool_status_done)
        ToolConfirmationStatus.SKIPPED -> stringResource(R.string.tool_status_skipped)
        ToolConfirmationStatus.FAILED -> stringResource(R.string.tool_status_failed)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tool_confirmation_card_${invocation.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = invocation.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(2.dp)
                ) {
                    Text(
                        text = statusLabel,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (invocation.subtitle.isNotBlank()) {
                Text(
                    text = invocation.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (invocation.resultDetail.isNotBlank()) {
                Text(
                    text = invocation.resultDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (invocation.status == ToolConfirmationStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }

            if (blockedOffline) {
                Text(
                    text = stringResource(R.string.offline_tool_blocked),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (invocation.status == ToolConfirmationStatus.PENDING || invocation.status == ToolConfirmationStatus.FAILED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSkip,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("tool_skip_${invocation.id}")
                    ) {
                        Icon(Icons.Outlined.Close, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.tool_confirm_skip))
                    }
                    Button(
                        onClick = onApprove,
                        enabled = !blockedOffline,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("tool_approve_${invocation.id}")
                    ) {
                        Icon(Icons.Outlined.Check, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.tool_confirm_approve))
                    }
                }
            } else if (invocation.status == ToolConfirmationStatus.RUNNING) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.tool_status_running),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private data class SummarySheetConfig(
    val isStreaming: Boolean,
    val reasoningTrace: String,
    val content: String = ""
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    conversations: List<ConversationEntity>,
    activeConversationId: String?,
    messages: List<MessageEntity>,
    catalog: List<CatalogModel>,
    selectedModelId: String,
    selectedProviderId: ProviderId,
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI),
    searchGroundingEnabled: Boolean,
    highThinkingEnabled: Boolean,
    streamingContent: String,
    streamingReasoning: String,
    streamingSegments: List<TurnSegment> = emptyList(),
    isGenerating: Boolean,
    chatError: String?,
    compactionNotice: String? = null,
    isOnline: Boolean = true,
    toolConfirmations: Map<String, List<AioToolInvocation>> = emptyMap(),
    activeConfirmationMessageId: String? = null,
    roadmapState: AgenticRoadmapState? = null,
    activeToolStatus: String? = null,
    pendingAttachments: List<ChatAttachment>,
    customInstructions: String,
    includeWorkspaceKnowledge: Boolean,
    workspaceName: String,
    workspacePrompt: String,
    knowledgeContextSummary: String,
    knowledgeCount: Int,
    workspaceId: String,
    requirePaidApproval: Boolean,
    isRecordingAudio: Boolean,
    transcribedDraft: String?,
    voiceCallState: VoiceCallUiState,
    compareResults: List<Pair<String, String>>,
    hasBottomNavBar: Boolean = false,
    onSelectConversation: (ConversationEntity) -> Unit,
    onNewConversation: () -> Unit,
    onPinConversation: (ConversationEntity) -> Unit,
    onRenameConversation: (ConversationEntity, String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onSelectModel: (CatalogModel) -> Unit,
    onToggleSearchGrounding: () -> Unit,
    onToggleHighThinking: () -> Unit,
    onSetCustomInstructions: (String) -> Unit,
    onSetIncludeKnowledge: (Boolean) -> Unit,
    onAddAttachment: (ChatAttachment) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSendMessage: (String) -> Unit,
    onRegenerate: () -> Unit,
    onEditAndResend: (MessageEntity, String) -> Unit,
    onStopGeneration: () -> Unit,
    onSpeakTts: (String) -> Unit,
    onStartMic: () -> Unit,
    onStopMicAndTranscribe: () -> Unit,
    onConsumeTranscribedDraft: () -> Unit,
    onStartVoiceCall: () -> Unit,
    onExpandVoiceCall: () -> Unit,
    onRunCompare: (String, List<CatalogModel>) -> Unit,
    onExportMarkdown: (ConversationEntity, List<MessageEntity>) -> String,
    onDismissError: () -> Unit,
    onApproveTool: (messageId: String, invocationId: String) -> Unit = { _, _ -> },
    onSkipTool: (messageId: String, invocationId: String) -> Unit = { _, _ -> },
    starredCreationIds: Set<String> = emptySet(),
    onToggleStarCreation: (contentHash: String, title: String, rawSource: String) -> Unit = { _, _, _ -> },
    onOpenArkInStudio: (CreationProject) -> Unit = {},
    currentUser: FirebaseUser? = null,
    cachedAvatarPath: String = "",
    cachedUserName: String = "",
    onOpenSignIn: () -> Unit = {},
    onOpenProviderSetup: (ProviderId) -> Unit = {},
    onRetryCodingEngine: (MessageEntity) -> Unit = {},
    offloadTasks: List<OffloadedTaskState> = emptyList(),
    onOpenOffloadedCreation: (OffloadedTaskState) -> Unit = {},
    onRefreshOffloadTask: (String) -> Unit = {},
    developerMode: Boolean = false,
    aioTier: AioTier = AioTier.HIGH,
    onSelectAioTier: (AioTier) -> Unit = {},
    highDemandPause: HighDemandPauseState? = null,
    onRetryHighDemand: () -> Unit = {},
    onSwitchTierAndRetry: (AioTier) -> Unit = {},
    onDismissHighDemand: () -> Unit = {},
    onSwitchWebAccount: () -> Unit = {},
    audioPlaybackState: com.example.engine.AudioPlaybackState = com.example.engine.AudioPlaybackState(),
    onTogglePlayAudio: (String) -> Unit = {},
    onSeekAudio: (Int) -> Unit = {},
    onLoadPastedArtifact: suspend (String) -> LocalSourceArtifactEntity? = { null },
    activeCooldowns: List<ProviderCooldownEntity> = emptyList(),
    autoFallbackEnabled: Boolean = false,
    onToggleAutoFallback: (Boolean) -> Unit = {},
    onRetryCooldown: (ProviderCooldownEntity) -> Unit = {},
    syncCursor: SyncCursorEntity? = null,
    messageAttachments: Map<String, List<ChatAttachmentEntity>> = emptyMap(),
    onProceedPlan: () -> Unit = {},
    planModeEnabled: Boolean = false,
    autoTodos: List<com.example.engine.AutoTodoItem> = emptyList(),
    onTogglePlanMode: () -> Unit = {},
    pendingPlanProposal: PlanProposalUi? = null,
    onRevisePlan: (feedback: String) -> Unit = {},
    onDismissPlanProposal: () -> Unit = {},
    restoredComposerDraft: String? = null,
    onConsumeRestoredDraft: () -> Unit = {},
    activeStepExecution: com.example.viewmodel.ActiveStepExecution? = null,
    firstProjectStoragePromptVisible: Boolean = false,
    defaultStorageBackend: ProjectStorageBackend = ProjectStorageBackend.DUSK_LOCAL,
    onSelectFirstProjectStorage: (ProjectStorageBackend) -> Unit = {},
    onDismissFirstProjectStoragePrompt: () -> Unit = {},
    onOpenDuskWorkspace: () -> Unit = {},
    onOpenDuskFile: (projectId: String, relativePath: String) -> Unit = { _, _ -> },
    onEditPlanPoint: (pointId: String, newTitle: String, newCheckHint: String?) -> Unit = { _, _, _ -> },
    onRetryBlockedPoint: (String) -> Unit = {},
    onSkipBlockedPoint: (String) -> Unit = {},
    onRevertPlanChange: () -> Unit = {},
    webUsageSnapshot: UsageSnapshot? = null,
    activeAccountLabel: String? = null,
    rateLimitAskPrompt: RateLimitAskPromptUi? = null,
    onRateLimitAction: (RateLimitAskAction) -> Unit = {},
    emptyReplyPrompt: EmptyReplyPromptUi? = null,
    onRetryEmptyReply: () -> Unit = {},
    onContinueOnGeminiSite: (() -> Unit)? = null,
    onSyncRemoteChats: (() -> Unit)? = null,
    geminiConnectionMode: com.example.data.local.GeminiConnectionMode = com.example.data.local.GeminiConnectionMode.WEB_SESSION,
    activeWebAccountId: String = "",
    dockedCallTray: (@Composable () -> Unit)? = null,
    recoverableJournal: com.example.gemini.android.RequestJournalEntry? = null,
    onContinueRecoveredJournal: () -> Unit = {},
    onRetryRecoveredJournal: () -> Unit = {},
    onDismissRecoveredJournal: () -> Unit = {},
    agentEvents: List<com.example.engine.AgentEvent> = emptyList(),
    interruptedRuns: List<com.example.engine.RecoverableAgentRun> = emptyList(),
    onResumeInterruptedRun: (com.example.engine.RecoverableAgentRun) -> Unit = {},
    onDismissInterruptedRun: (String) -> Unit = {},
    onDismissRateLimitAsk: () -> Unit = {},
    onDeleteConversationWithRemote: ((String, Boolean) -> Unit)? = null,
    onRetryError: (() -> Unit)? = null,
    turnCheckpoint: com.example.engine.TurnCheckpointSummary? = null,
    activeSteeringMode: com.example.engine.TurnSteeringMode = com.example.engine.TurnSteeringMode.AUTO,
    onSetSteeringMode: (com.example.engine.TurnSteeringMode) -> Unit = {},
    onRollbackTurn: () -> Unit = {},
    onRebuildClean: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current

    var composerInput by remember { mutableStateOf("") }
    var showToolsTray by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showTierPicker by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var historySheetInitialTab by remember { mutableIntStateOf(0) }
    var showContextInspector by remember { mutableStateOf(false) }
    var showQuickToolsDialog by remember { mutableStateOf(false) }
    var pendingVoicePermissionCall by remember { mutableStateOf(false) }
    var showPaidDialogFor by remember { mutableStateOf<CatalogModel?>(null) }
    var pendingSendText by remember { mutableStateOf("") }
    var editingMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var editDraft by remember { mutableStateOf("") }
    var renamingConv by remember { mutableStateOf<ConversationEntity?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var previewingAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var lightboxGallery by remember { mutableStateOf<Pair<List<ChatAttachmentEntity>, Int>?>(null) }
    var previewingPastedArtifact by remember { mutableStateOf<LocalSourceArtifactEntity?>(null) }
    var showAllAttachmentsSheet by remember { mutableStateOf(false) }
    var summarySheetConfig by remember { mutableStateOf<SummarySheetConfig?>(null) }
    var celebratingReleaseSummary by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toolConfirmations) {
        toolConfirmations.values.flatten().forEach { inv ->
            if (inv.toolName == "github_create_release" && inv.status == ToolConfirmationStatus.APPROVED_DONE && inv.resultDetail.isNotBlank()) {
                if (celebratingReleaseSummary == null) {
                    celebratingReleaseSummary = inv.resultDetail
                }
            }
        }
    }

    LaunchedEffect(transcribedDraft) {
        if (!transcribedDraft.isNullOrBlank()) {
            composerInput = if (composerInput.isBlank()) transcribedDraft else "$composerInput $transcribedDraft"
            onConsumeTranscribedDraft()
        }
    }

    LaunchedEffect(restoredComposerDraft) {
        if (!restoredComposerDraft.isNullOrBlank()) {
            composerInput = restoredComposerDraft
            onConsumeRestoredDraft()
        }
    }

    val currentModel = remember(catalog, selectedModelId, selectedProviderId, geminiConnectionMode) {
        val isWebMode = geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
        catalog.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
            ?: if (selectedModelId.isNotBlank()) null
            else if (isWebMode) {
                catalog.firstOrNull { it.id == "gemini-4-hydrogen" }
                    ?: catalog.firstOrNull { it.id == "gemini-2.5-flash" }
                    ?: catalog.firstOrNull { it.providerId == ProviderId.GEMINI }
            } else {
                catalog.firstOrNull { it.id == "gemini-4-hydrogen" }
                    ?: catalog.firstOrNull { it.id == "gemini-3.8-flash" }
                    ?: catalog.firstOrNull()
            }
    }

    val plusRotation by animateFloatAsState(
        targetValue = if (showToolsTray) 45f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tools_plus_rotation"
    )

    val attachmentScope = rememberCoroutineScope()
    // Zero-permission PickVisualMedia & OpenDocument launchers backed by async ChatAttachmentLoader
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            attachmentScope.launch {
                val att = ChatAttachmentLoader.loadPhotoFromUri(context, uri)
                if (att != null) {
                    onAddAttachment(att)
                    showToolsTray = false
                } else {
                    Toast.makeText(context, "Could not decode image attachment.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            attachmentScope.launch {
                val att = ChatAttachmentLoader.loadVideoFromUri(context, uri)
                if (att != null) {
                    onAddAttachment(att)
                    showToolsTray = false
                } else {
                    Toast.makeText(context, "Could not read video attachment.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            attachmentScope.launch {
                val att = ChatAttachmentLoader.loadFromUri(context, uri)
                if (att != null) {
                    onAddAttachment(att)
                    showToolsTray = false
                } else {
                    Toast.makeText(context, "Could not read selected document.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val launchVoice = pendingVoicePermissionCall
        pendingVoicePermissionCall = false
        if (granted) {
            if (launchVoice) onStartVoiceCall() else onStartMic()
        }
    }

    fun triggerMicOrPermission(forVoiceCall: Boolean) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            if (forVoiceCall) {
                if (voiceCallState.isOpen && voiceCallState.isMinimized) onExpandVoiceCall()
                else onStartVoiceCall()
            } else if (isRecordingAudio) {
                onStopMicAndTranscribe()
            } else {
                onStartMic()
            }
        } else {
            pendingVoicePermissionCall = forVoiceCall
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun dispatchPrompt(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank() && pendingAttachments.isEmpty()) return
        val model = currentModel
        if (developerMode && requirePaidApproval && model != null && !model.isFree) {
            pendingSendText = text
            showPaidDialogFor = model
        } else {
            composerInput = ""
            showToolsTray = false
            onSendMessage(text)
        }
    }

    val hasSendable = composerInput.isNotBlank() || pendingAttachments.isNotEmpty()
    val isComposerHighlighted = hasSendable || showToolsTray || isRecordingAudio

    val canvasBaseColor = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasBaseColor)
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .then(if (hasBottomNavBar) Modifier else Modifier.navigationBarsPadding())
                .imePadding()
        ) {
            // Minimal Header: History Menu · Centered Pill Model Selector · Overflow & Tools
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        historySheetInitialTab = 0
                        showHistorySheet = true
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("chat_open_history_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Menu,
                        contentDescription = "Chat history",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Centered Sleek Floating Mode/Model Pill
                val pillProviderLabel = (currentModel?.providerId ?: selectedProviderId).displayName
                val pillModelLabel = currentModel?.displayName ?: selectedModelId
                val pillDisplayText = remember(developerMode, aioTier, pillProviderLabel, pillModelLabel) {
                    if (developerMode) {
                        formatProviderModelLabel(pillProviderLabel, pillModelLabel)
                    } else {
                        aioTier.label
                    }
                }
                val curPct = webUsageSnapshot?.currentPercent
                val curReset = webUsageSnapshot?.currentResetAt
                val isWebMode = geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
                androidx.compose.foundation.layout.BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val headerAvailableWidth = maxWidth
                    val showInlineUsageChip = (curPct != null || isWebMode) && headerAvailableWidth >= 196.dp
                    val modelPillMaxWidth = if (showInlineUsageChip) (headerAvailableWidth - 78.dp).coerceAtLeast(104.dp) else headerAvailableWidth.coerceAtMost(220.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .widthIn(min = 84.dp, max = modelPillMaxWidth)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    if (developerMode) showModelPicker = true else showTierPicker = true
                                }
                                .testTag("chat_select_model_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if (developerMode) {
                                    ProviderEmblemIcon(
                                        providerId = (currentModel?.providerId ?: selectedProviderId).id,
                                        tint = if (tokens.isDark) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f) else MaterialTheme.colorScheme.primary,
                                        accent = tokens.highlightRim,
                                        modifier = Modifier.size(14.dp)
                                    )
                                } else {
                                    AioOrbitalEmblem(
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        accent = tokens.highlightRim,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = pillDisplayText,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.cd_pick_model),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        if (showInlineUsageChip) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onSyncRemoteChats?.invoke() }
                                    .testTag("chat_header_usage_chip")
                            ) {
                                val chipText = if (curPct != null) {
                                    if (headerAvailableWidth >= 250.dp && !curReset.isNullOrBlank()) {
                                        "$curPct% · $curReset"
                                    } else {
                                        "$curPct%"
                                    }
                                } else {
                                    "Sync"
                                }
                                Text(
                                    text = chipText,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = if ((curPct ?: 0) >= 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (currentUser != null) {
                        val avatarModel: Any? = remember(cachedAvatarPath, currentUser.photoUrl) {
                            val localFile = cachedAvatarPath.takeIf { it.isNotBlank() }?.let(::File)
                            if (localFile != null && localFile.exists()) localFile else currentUser.photoUrl
                        }
                        val initial = remember(cachedUserName, currentUser.displayName, currentUser.email) {
                            (currentUser.displayName?.takeIf { it.isNotBlank() }
                                ?: cachedUserName.takeIf { it.isNotBlank() }
                                ?: currentUser.email?.takeIf { it.isNotBlank() }
                                ?: "A").firstOrNull()?.uppercaseChar()?.toString() ?: "A"
                        }
                        IconButton(
                            onClick = onOpenSignIn,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("chat_account_btn")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                                modifier = Modifier.size(30.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (avatarModel != null) {
                                        AsyncImage(
                                            model = avatarModel,
                                            contentDescription = stringResource(R.string.cd_google_avatar),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                        )
                                    } else {
                                        Text(
                                            text = initial,
                                            fontFamily = SpaceGroteskFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenSignIn)
                                .testTag("chat_account_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Login,
                                    contentDescription = stringResource(R.string.cd_google_sign_in),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.chat_signin_pill),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = if (tokens.isDark) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onNewConversation,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_top_new_chat_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "New chat",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("chat_overflow_menu_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Conversation Options",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            if (developerMode) {
                                DropdownMenuItem(
                                    text = { Text("Compare Models") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.CompareArrows, null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        historySheetInitialTab = 2
                                        showHistorySheet = true
                                    },
                                    modifier = Modifier.testTag("chat_open_compare_btn")
                                )
                            }
                            if (onSyncRemoteChats != null && (geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION || webUsageSnapshot?.currentPercent != null)) {
                                val syncLabel = webUsageSnapshot?.currentPercent?.let { pct ->
                                    val resetPart = webUsageSnapshot.currentResetAt?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                                    "Sync & usage ($pct%$resetPart)"
                                } ?: "Sync chats"
                                DropdownMenuItem(
                                    text = { Text(syncLabel) },
                                    leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onSyncRemoteChats()
                                    },
                                    modifier = Modifier.testTag("chat_overflow_sync_btn")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Thread Instructions") },
                                leadingIcon = { Icon(Icons.Outlined.Tune, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showContextInspector = true
                                },
                                modifier = Modifier.testTag("chat_context_inspector_btn")
                            )
                            val activeConv = conversations.firstOrNull { it.id == activeConversationId }
                            if (activeConv != null && messages.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Copy Thread Markdown") },
                                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                                    onClick = {
                                        val md = onExportMarkdown(activeConv, messages)
                                        clipboard.setText(AnnotatedString(md))
                                        showOverflowMenu = false
                                    },
                                    modifier = Modifier.testTag("chat_export_md_btn")
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            if (interruptedRuns.isNotEmpty() && !isGenerating) {
                val topRun = interruptedRuns.first()
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("interrupted_run_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Interrupted task recovered",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        val checkpointTitle = topRun.nextPendingStep?.title?.takeIf { it.isNotBlank() }
                        val promptPreview = topRun.run.prompt.trim().take(120)
                        val detailLine = buildString {
                            if (promptPreview.isNotBlank()) append(promptPreview)
                            if (!checkpointTitle.isNullOrBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append("Checkpoint: ").append(checkpointTitle)
                            }
                        }.ifBlank { "An earlier project task was interrupted before finishing." }
                        Text(
                            text = detailLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.Button(
                                onClick = { onResumeInterruptedRun(topRun) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("interrupted_run_resume_btn")
                            ) {
                                Text("Resume")
                            }
                            TextButton(
                                onClick = { onDismissInterruptedRun(topRun.run.runId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("interrupted_run_dismiss_btn")
                            ) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }

            if (recoverableJournal != null && !isGenerating) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("journal_recovery_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Interrupted reply saved",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val snippet = recoverableJournal.partialText.trim().take(160)
                        Text(
                            text = if (snippet.isNotBlank()) snippet else "A previous Gemini turn stopped before finishing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.Button(
                                onClick = onContinueRecoveredJournal,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("journal_continue_btn")
                            ) {
                                Text("Continue")
                            }
                            OutlinedButton(
                                onClick = onRetryRecoveredJournal,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("journal_retry_btn")
                            ) {
                                Text("Retry")
                            }
                            TextButton(
                                onClick = onDismissRecoveredJournal,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("journal_dismiss_btn")
                            ) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }

            if (chatError != null) {
                val isAppCheckOrTokenError = remember(chatError, developerMode) {
                    if (!developerMode) false else {
                        val lower = chatError.lowercase()
                        "app check" in lower ||
                            "appcheck" in lower ||
                            "attestation" in lower ||
                            "token" in lower ||
                            "api key" in lower ||
                            "firebase" in lower ||
                            "403" in lower
                    }
                }
                val retryCallback = onRetryError ?: onRegenerate
                ErrorBanner(
                    message = chatError,
                    onDismiss = onDismissError,
                    actionLabel = if (isAppCheckOrTokenError) "Setup Free Gemini Key" else if (!isGenerating) "Retry" else null,
                    onAction = if (isAppCheckOrTokenError) {
                        {
                            onDismissError()
                            onOpenProviderSetup(ProviderId.GEMINI)
                        }
                    } else if (!isGenerating) {
                        {
                            onDismissError()
                            retryCallback()
                        }
                    } else null,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            // Main Conversation Viewport with smart near-bottom auto-scroll (zero token jitter)
            val listState = rememberLazyListState()
            val scrollScope = androidx.compose.runtime.rememberCoroutineScope()
            val isNearBottom by remember {
                derivedStateOf {
                    val info = listState.layoutInfo
                    val total = info.totalItemsCount
                    if (total <= 1) true
                    else {
                        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                        lastVisible >= total - 2
                    }
                }
            }
            LaunchedEffect(messages.size, offloadTasks.size) {
                val total = listState.layoutInfo.totalItemsCount
                if ((messages.isNotEmpty() || offloadTasks.isNotEmpty()) && total > 0 && isNearBottom) {
                    listState.animateScrollToItem((total - 1).coerceAtLeast(0), Int.MAX_VALUE / 2)
                }
            }
            LaunchedEffect(streamingContent.length / 48) {
                val total = listState.layoutInfo.totalItemsCount
                if (isGenerating && total > 0 && isNearBottom) {
                    listState.scrollToItem((total - 1).coerceAtLeast(0), Int.MAX_VALUE / 2)
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                val viewportHeight = maxHeight
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp),
                    contentPadding = PaddingValues(
                        start = if (maxWidth < 360.dp) 12.dp else 18.dp,
                        end = if (maxWidth < 360.dp) 12.dp else 18.dp,
                        top = if (viewportHeight < 430.dp) 8.dp else 14.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (viewportHeight < 430.dp) 14.dp else 20.dp)
                ) {
                    if (messages.isEmpty() && !isGenerating) {
                        item(key = "chat_welcome_empty") {
                            ChatWelcomeStage(
                                workspaceName = workspaceName,
                                viewportHeight = viewportHeight,
                                onSelectStarter = { starter ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dispatchPrompt(starter)
                                },
                                onBrowseModes = {
                                    if (developerMode) showModelPicker = true else showTierPicker = true
                                }
                            )
                        }
                    }

                    items(messages, key = { it.id }) { msg ->
                        val isUser = msg.role == "user"
                        val citations = remember(msg.citationsJson) { parseCitationsJson(msg.citationsJson) }
                        var showUserActions by remember { mutableStateOf(false) }

                        if (isUser) {
                            val userBubbleBg = MaterialTheme.colorScheme.surfaceContainerLow
                            val userBubbleText = MaterialTheme.colorScheme.onSurface
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    color = userBubbleBg,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier
                                        .widthIn(max = 318.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .combinedClickable(
                                            onClick = { showUserActions = !showUserActions },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showUserActions = !showUserActions
                                            }
                                        )
                                ) {
                                    val persistedAtts = messageAttachments[msg.id].orEmpty()
                                    val imageAtts = remember(persistedAtts) {
                                        persistedAtts.filter { att ->
                                            ChatAttachmentStore.isImageMime(att.mimeType) ||
                                                (att.thumbnailPath.isNotBlank() && !att.mimeType.equals("application/pdf", ignoreCase = true))
                                        }
                                    }
                                    val fileAtts = remember(persistedAtts, imageAtts) {
                                        persistedAtts.filterNot { it in imageAtts }
                                    }
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (imageAtts.isNotEmpty()) {
                                            val displayedImages = imageAtts.take(4)
                                            val extraImages = (imageAtts.size - 4).coerceAtLeast(0)
                                            if (displayedImages.size == 1) {
                                                val single = displayedImages.first()
                                                val modelPath = single.thumbnailPath.ifBlank { single.localFilePath }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 120.dp, max = 210.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                        .clickable { lightboxGallery = imageAtts to 0 }
                                                        .testTag("msg_attachment_image_0")
                                                ) {
                                                    AsyncImage(
                                                        model = File(modelPath),
                                                        contentDescription = single.displayName,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            } else {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    displayedImages.chunked(2).forEachIndexed { rIdx, pair ->
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            pair.forEachIndexed { cIdx, imgAtt ->
                                                                val gIdx = rIdx * 2 + cIdx
                                                                val imgPath = imgAtt.thumbnailPath.ifBlank { imgAtt.localFilePath }
                                                                Box(
                                                                    modifier = Modifier
                                                                        .weight(1f)
                                                                        .height(104.dp)
                                                                        .clip(RoundedCornerShape(4.dp))
                                                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                                        .clickable { lightboxGallery = imageAtts to gIdx }
                                                                        .testTag("msg_attachment_image_$gIdx")
                                                                ) {
                                                                    AsyncImage(
                                                                        model = File(imgPath),
                                                                        contentDescription = imgAtt.displayName,
                                                                        contentScale = ContentScale.Crop,
                                                                        modifier = Modifier.fillMaxSize()
                                                                    )
                                                                    if (gIdx == 3 && extraImages > 0) {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .fillMaxSize()
                                                                                .background(Color(0x99080C16)),
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            Text(
                                                                                text = "+$extraImages",
                                                                                style = MaterialTheme.typography.titleMedium.copy(
                                                                                    fontWeight = FontWeight.Bold
                                                                                ),
                                                                                color = Color.White
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            if (pair.size == 1) {
                                                                Spacer(modifier = Modifier.weight(1f))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (fileAtts.isNotEmpty()) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                fileAtts.forEachIndexed { fIdx, fAtt ->
                                                    val sizeStr = ChatAttachmentStore.formatByteSize(fAtt.byteSize)
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                        shape = RoundedCornerShape(4.dp),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .clickable {
                                                                val snippet = runCatching {
                                                                    val file = File(fAtt.localFilePath)
                                                                    if (file.exists() && file.length() <= 512_000L && !fAtt.mimeType.startsWith("video/") && !fAtt.mimeType.startsWith("audio/")) {
                                                                        file.readText(Charsets.UTF_8).take(12_000)
                                                                    } else {
                                                                        "${fAtt.displayName} (${fAtt.mimeType}${if (sizeStr.isNotBlank()) " · $sizeStr" else ""})"
                                                                    }
                                                                }.getOrDefault(fAtt.displayName)
                                                                previewingAttachment = ChatAttachment(
                                                                    name = fAtt.displayName,
                                                                    mimeType = fAtt.mimeType,
                                                                    textSnippet = snippet
                                                                )
                                                            }
                                                            .testTag("msg_attachment_file_$fIdx")
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = if (fAtt.mimeType.startsWith("video/")) {
                                                                    Icons.Outlined.VideoFile
                                                                } else {
                                                                    Icons.Outlined.AttachFile
                                                                },
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Text(
                                                                text = fAtt.displayName,
                                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            if (sizeStr.isNotBlank()) {
                                                                Text(
                                                                    text = sizeStr,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } else if (persistedAtts.isEmpty() && msg.attachmentsSummary.isNotBlank() && !msg.isPastedText) {
                                            Text(
                                                text = msg.attachmentsSummary,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        if (msg.isPastedText && msg.pastedArtifactId.isNotBlank()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                shape = RoundedCornerShape(4.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .clickable {
                                                        attachmentScope.launch {
                                                            previewingPastedArtifact = onLoadPastedArtifact(msg.pastedArtifactId)
                                                        }
                                                    }
                                                    .testTag("chat_pasted_text_chip")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.AttachFile,
                                                        contentDescription = stringResource(R.string.pasted_text_chip_title),
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = stringResource(R.string.pasted_text_chip_title),
                                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = "${msg.pastedLineCount} lines · Tap to inspect source",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            attachmentScope.launch {
                                                                val art = onLoadPastedArtifact(msg.pastedArtifactId)
                                                                val textToCopy = art?.content ?: msg.content
                                                                clipboard.setText(AnnotatedString(textToCopy))
                                                                android.widget.Toast.makeText(context, "Copied pasted source (${msg.pastedLineCount} lines)", android.widget.Toast.LENGTH_SHORT).show()
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .testTag("chat_pasted_chip_copy_btn")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.ContentCopy,
                                                            contentDescription = "Copy pasted source",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (msg.content.isNotBlank()) {
                                            Text(
                                                text = msg.content,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontSize = 14.5.sp,
                                                    lineHeight = 20.sp
                                                ),
                                                color = userBubbleText
                                            )
                                        }
                                    }
                                }
                                AnimatedVisibility(visible = showUserActions) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        IconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                clipboard.setText(AnnotatedString(msg.content))
                                                showUserActions = false
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.ContentCopy,
                                                stringResource(R.string.cd_copy_content),
                                                Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                editingMessage = msg
                                                editDraft = msg.content
                                                showUserActions = false
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.Edit,
                                                "Edit and resend",
                                                Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // Spec §10.6.A.3: Full width unindented assistant reply layout
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val msgHeaderLabel = if (developerMode) {
                                    catalog.firstOrNull {
                                        it.id == msg.modelId && it.providerId.id == msg.providerId
                                    }?.displayName
                                        ?: catalog.firstOrNull { it.id == msg.modelId }?.displayName
                                        ?: msg.modelId
                                } else {
                                    aioTier.label
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            AioOrbitalEmblem(
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                accent = tokens.highlightRim,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = msgHeaderLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (msg.switchNotice.isNotBlank()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.58f),
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier.testTag("message_switch_notice")
                                        ) {
                                            Text(
                                                text = msg.switchNotice,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                val msgIdx = remember(messages, msg.id) {
                                    messages.indexOfFirst { it.id == msg.id }
                                }
                                val turnElapsedSec = remember(messages, msgIdx, msg.createdAtMillis) {
                                    if (msgIdx > 0) {
                                        val prevUser = messages.subList(0, msgIdx).lastOrNull { it.role == "user" }
                                        prevUser?.let { ((msg.createdAtMillis - it.createdAtMillis) / 1000L).toInt().takeIf { sec -> sec > 0 } }
                                    } else null
                                }

                                val savedSegments = remember(msg.reasoningTrace) {
                                    TurnTimelineCodec.extractFromTrace(msg.reasoningTrace)
                                }
                                val useInterleavedSaved = remember(savedSegments) {
                                    savedSegments.any { it is TurnSegment.Activity } &&
                                        savedSegments.any { it is TurnSegment.Prose } &&
                                        savedSegments.size >= 2
                                }
                                val messageTools = toolConfirmations[msg.id].orEmpty()
                                val isPlanMessage = remember(msg.content) {
                                    msg.content.contains("<aio_plan", ignoreCase = true)
                                }
                                val displayContent = remember(msg.content) {
                                    com.example.gemini.protocol.GeminiTextSanitizer.sanitizeFinalText(
                                        com.example.ai.PromptInjectionBuilder.stripPlanBlocks(msg.content)
                                    )
                                }
                                if (useInterleavedSaved) {
                                    InterleavedTurnContent(
                                        segments = savedSegments,
                                        isStreaming = false,
                                        foldLongReplies = !isPlanMessage,
                                        starredCreationIds = starredCreationIds,
                                        onToggleStarCreation = onToggleStarCreation,
                                        onOpenArkInStudio = onOpenArkInStudio,
                                        onOpenDuskFile = onOpenDuskFile,
                                        onSendFollowUp = onSendMessage,
                                        hideInlineDeviceActionCards = messageTools.isNotEmpty(),
                                        audioPlaybackState = audioPlaybackState,
                                        onTogglePlayAudio = onTogglePlayAudio,
                                        onSeekAudio = onSeekAudio
                                    )
                                } else {
                                    if (msg.reasoningTrace.isNotBlank()) {
                                        ReasoningStatusHeader(
                                            reasoningTrace = msg.reasoningTrace,
                                            isStreaming = false,
                                            messageKey = msg.id,
                                            elapsedSeconds = turnElapsedSec,
                                            onOpenTimelineSheet = if (agentEvents.isNotEmpty() || roadmapState != null) {
                                                {
                                                    summarySheetConfig = SummarySheetConfig(
                                                        isStreaming = false,
                                                        reasoningTrace = msg.reasoningTrace,
                                                        content = msg.content
                                                    )
                                                }
                                            } else null
                                        )
                                    }
                                    MarkdownMessageContent(
                                        markdown = displayContent,
                                        isStreaming = false,
                                        foldLongReplies = !isPlanMessage,
                                        starredCreationIds = starredCreationIds,
                                        onToggleStarCreation = onToggleStarCreation,
                                        onOpenArkInStudio = onOpenArkInStudio,
                                        onOpenDuskFile = onOpenDuskFile,
                                        onSendFollowUp = onSendMessage,
                                        hideInlineDeviceActionCards = messageTools.isNotEmpty(),
                                        audioPlaybackState = audioPlaybackState,
                                        onTogglePlayAudio = onTogglePlayAudio,
                                        onSeekAudio = onSeekAudio
                                    )
                                }
                                val mediaItems = remember(msg.citationsJson) {
                                    com.example.ui.components.parseMediaItemsJson(msg.citationsJson)
                                }
                                mediaItems.forEach { mediaItem ->
                                    com.example.ui.components.GeminiMediaPlayerCard(
                                        accountId = activeWebAccountId,
                                        item = mediaItem,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                                CitationsChipRow(citations = citations)
                                messageTools.forEach { invocation ->
                                    AioToolConfirmationCard(
                                        invocation = invocation,
                                        isOnline = isOnline,
                                        onApprove = { onApproveTool(msg.id, invocation.id) },
                                        onSkip = { onSkipTool(msg.id, invocation.id) }
                                    )
                                }

                                val msgIndex = remember(messages.size, msg.id) {
                                    messages.indexOfFirst { it.id == msg.id }
                                }
                                val precedingUserPrompt = remember(messages, msgIndex) {
                                    if (msgIndex > 0) {
                                        messages.subList(0, msgIndex)
                                            .lastOrNull { it.role == "user" }
                                            ?.content
                                            .orEmpty()
                                    } else {
                                        ""
                                    }
                                }
                                val showCodingEngineRetry = remember(msg.content, msg.reasoningTrace, precedingUserPrompt, isGenerating) {
                                    !isGenerating && com.example.ai.RefusalDetector.isFalseRefusal(
                                        content = msg.content,
                                        reasoningTrace = msg.reasoningTrace,
                                        userPrompt = precedingUserPrompt
                                    )
                                }
                                if (showCodingEngineRetry) {
                                    OutlinedButton(
                                        onClick = { onRetryCodingEngine(msg) },
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("retry_coding_engine_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Psychology,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Switch to Coding Engine & Retry")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    var copiedMsg by remember(msg.id) { mutableStateOf(false) }
                                    LaunchedEffect(copiedMsg) {
                                        if (copiedMsg) {
                                            delay(1500L)
                                            copiedMsg = false
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                clipboard.setText(AnnotatedString(msg.content))
                                                copiedMsg = true
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (copiedMsg) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                                contentDescription = if (copiedMsg) "Copied" else stringResource(R.string.cd_copy_content),
                                                modifier = Modifier.size(16.dp),
                                                tint = if (copiedMsg) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onSpeakTts(msg.content) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.VolumeUp,
                                                stringResource(R.string.cd_speak_tts),
                                                Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                            )
                                        }
                                        if (msg.id == messages.lastOrNull()?.id) {
                                            IconButton(
                                                onClick = onRegenerate,
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Refresh,
                                                    "Regenerate response",
                                                    Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                                )
                                            }
                                        }
                                    }

                                    // Subtle footer caption: respect Developer Mode so raw internal model IDs never clutter standard chat
                                    val answerCaption = if (developerMode) {
                                        buildString {
                                            append(msgHeaderLabel)
                                            if (!activeAccountLabel.isNullOrBlank() && msg.providerId.equals("gemini", ignoreCase = true)) {
                                                append(" · $activeAccountLabel")
                                            } else if (msg.providerId.isNotBlank() && !msg.providerId.equals("gemini", ignoreCase = true)) {
                                                append(" · ${msg.providerId}")
                                            }
                                        }
                                    } else {
                                        if (copiedMsg) "Copied" else ""
                                    }
                                    if (answerCaption.isNotEmpty()) {
                                        Text(
                                            text = answerCaption,
                                            fontFamily = if (developerMode) JetBrainsMonoFamily else MaterialTheme.typography.labelSmall.fontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (copiedMsg && !developerMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (!isGenerating &&
                                    turnCheckpoint != null &&
                                    msg.id == messages.lastOrNull { it.role == "assistant" }?.id
                                ) {
                                    TurnCheckpointActionBar(
                                        checkpoint = turnCheckpoint,
                                        onRollbackTurn = onRollbackTurn,
                                        onPolish = {
                                            onSetSteeringMode(com.example.engine.TurnSteeringMode.SURGICAL_POLISH)
                                            Toast.makeText(
                                                context,
                                                "Polish Lock armed — next prompt refines in-place without changing architecture",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        onRebuildClean = onRebuildClean,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (isGenerating) {
                        item(key = "streaming_indicator") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = if (tokens.isDark) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                        ),
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            AioOrbitalEmblem(
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                accent = tokens.highlightRim,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }

                                    val waitingLabel = if (developerMode) {
                                        currentModel?.displayName ?: selectedModelId
                                    } else {
                                        aioTier.label
                                    }
                                    Text(
                                        text = waitingLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                val waitingLabel = if (developerMode) {
                                    currentModel?.displayName ?: selectedModelId
                                } else {
                                    aioTier.label
                                }

                                val useInterleavedStreaming = streamingSegments.isNotEmpty()
                                val isImageGenTool = remember(activeToolStatus) {
                                    val lower = activeToolStatus.orEmpty().lowercase()
                                    lower.isNotBlank() && (
                                        lower.contains("generate_image") ||
                                            lower.contains("create_image") ||
                                            lower.contains("image_generation") ||
                                            lower.contains("creating artwork") ||
                                            lower.startsWith("running generate_image") ||
                                            lower.startsWith("auto-running generate_image")
                                        )
                                }
                                val showUnifiedDraftCard = isImageGenTool
                                val liveConfirmations = remember(activeConfirmationMessageId, toolConfirmations) {
                                    activeConfirmationMessageId?.let { toolConfirmations[it].orEmpty() }.orEmpty()
                                }

                                if (useInterleavedStreaming) {
                                    InterleavedTurnContent(
                                        segments = streamingSegments,
                                        isStreaming = true,
                                        foldLongReplies = false,
                                        suppressStreamingDraftCard = showUnifiedDraftCard,
                                        starredCreationIds = starredCreationIds,
                                        onToggleStarCreation = onToggleStarCreation,
                                        onOpenArkInStudio = onOpenArkInStudio,
                                        onOpenDuskFile = onOpenDuskFile,
                                        onSendFollowUp = onSendMessage,
                                        hideInlineDeviceActionCards = liveConfirmations.isNotEmpty(),
                                        audioPlaybackState = audioPlaybackState,
                                        onTogglePlayAudio = onTogglePlayAudio,
                                        onSeekAudio = onSeekAudio
                                    )
                                    if (isImageGenTool) {
                                        DotMatrixDraftCard(
                                            progressPercent = 54,
                                            draftTitle = "Creating Artwork",
                                            kindLabel = "IMAGE",
                                            categoryHint = ArtifactCategory.ART_IMAGE,
                                            lifecycleHint = ThumbnailLifecycleState.PROVISIONAL,
                                            syncCursor = syncCursor
                                        )
                                    }
                                    liveConfirmations.forEach { invocation ->
                                        AioToolConfirmationCard(
                                            invocation = invocation,
                                            isOnline = isOnline,
                                            onApprove = { activeConfirmationMessageId?.let { onApproveTool(it, invocation.id) } },
                                            onSkip = { activeConfirmationMessageId?.let { onSkipTool(it, invocation.id) } }
                                        )
                                    }
                                } else {
                                    ReasoningStatusHeader(
                                        reasoningTrace = streamingReasoning,
                                        streamingContent = streamingContent,
                                        isStreaming = true,
                                        activeToolStatus = activeToolStatus,
                                        autoTodos = autoTodos,
                                        messageKey = "active_stream_${messages.size}",
                                        waitingModelLabel = waitingLabel,
                                        onOpenTimelineSheet = if (agentEvents.isNotEmpty() || roadmapState != null) {
                                            {
                                                summarySheetConfig = SummarySheetConfig(
                                                    isStreaming = true,
                                                    reasoningTrace = streamingReasoning,
                                                    content = streamingContent
                                                )
                                            }
                                        } else null
                                    )

                                    if (isImageGenTool) {
                                        DotMatrixDraftCard(
                                            progressPercent = 54,
                                            draftTitle = "Creating Artwork",
                                            kindLabel = "IMAGE",
                                            categoryHint = ArtifactCategory.ART_IMAGE,
                                            lifecycleHint = ThumbnailLifecycleState.PROVISIONAL,
                                            syncCursor = syncCursor
                                        )
                                    }

                                    liveConfirmations.forEach { invocation ->
                                        AioToolConfirmationCard(
                                            invocation = invocation,
                                            isOnline = isOnline,
                                            onApprove = { activeConfirmationMessageId?.let { onApproveTool(it, invocation.id) } },
                                            onSkip = { activeConfirmationMessageId?.let { onSkipTool(it, invocation.id) } }
                                        )
                                    }

                                    if (streamingContent.isNotBlank()) {
                                        val isAutoVerifying = remember(streamingReasoning) {
                                            streamingReasoning.contains("Auto-fixing code issues", ignoreCase = true) &&
                                                !streamingReasoning.contains("Verified creation ready", ignoreCase = true)
                                        }
                                        val displayStreaming = remember(streamingContent) {
                                            com.example.gemini.protocol.GeminiTextSanitizer.sanitizeStreamingText(
                                                com.example.ai.PromptInjectionBuilder.stripPlanBlocks(streamingContent)
                                            )
                                        }
                                        if (displayStreaming.isNotBlank()) {
                                            MarkdownMessageContent(
                                                markdown = displayStreaming,
                                                isStreaming = true,
                                                isVerifying = isAutoVerifying,
                                                foldLongReplies = false,
                                                suppressStreamingDraftCard = showUnifiedDraftCard,
                                                starredCreationIds = starredCreationIds,
                                                onToggleStarCreation = onToggleStarCreation,
                                                onOpenArkInStudio = onOpenArkInStudio,
                                                onOpenDuskFile = onOpenDuskFile,
                                                onSendFollowUp = onSendMessage,
                                                hideInlineDeviceActionCards = liveConfirmations.isNotEmpty(),
                                                audioPlaybackState = audioPlaybackState,
                                                onTogglePlayAudio = onTogglePlayAudio,
                                                onSeekAudio = onSeekAudio
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isGenerating && emptyReplyPrompt != null) {
                        item(key = "empty_reply_notice_${emptyReplyPrompt.messageId}") {
                            EmptyReplyCard(
                                promptUi = emptyReplyPrompt,
                                onRetry = onRetryEmptyReply,
                                onPickOtherModel = {
                                    if (developerMode) showModelPicker = true else showTierPicker = true
                                },
                                onContinueOnSite = onContinueOnGeminiSite,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }

                    // Blocking Plan Mode approval cards are frozen in favor of direct execution & auto-todos.

                    if (offloadTasks.isNotEmpty()) {
                        items(offloadTasks, key = { "offload_${it.taskId}" }) { task ->
                            OffloadedTaskCard(
                                task = task,
                                onOpenCreation = onOpenOffloadedCreation,
                                onOpenRepoOrRun = { url ->
                                    openExternalUrl(context, url)
                                },
                                onRefreshNow = onRefreshOffloadTask,
                                modifier = Modifier.animateItem()
                            )
                        }
                    }

                    item(key = "chat_bottom_clearance") {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isNearBottom && messages.isNotEmpty(),
                    enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.92f),
                    exit = fadeOut(tween(90)) + scaleOut(targetScale = 0.92f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                ) {
                    Surface(
                        onClick = {
                            val last = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                            scrollScope.launch { listState.animateScrollToItem(last) }
                        },
                        shape = RoundedCornerShape(4.dp),
                        color = if (tokens.isDark) tokens.glassSurfaceElevated else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            1.dp,
                            if (tokens.isDark) tokens.glassBorderTop else MaterialTheme.colorScheme.outlineVariant
                        ),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_scroll_to_bottom_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "Scroll to latest message",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // Non-blocking cooldown countdown chip scoped strictly to active provider/model
            var cooldownNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            val activeModelKeyProvider = selectedProviderId.id
            val activeModelKeyId = if (developerMode) selectedModelId else ""
            val activeCooldown = remember(
                activeCooldowns,
                cooldownNowMs,
                activeModelKeyProvider,
                activeModelKeyId,
                developerMode
            ) {
                activeCooldowns.firstOrNull { cd ->
                    cd.resetAtMillis > cooldownNowMs &&
                        cd.providerId == activeModelKeyProvider &&
                        (!developerMode || cd.modelId.isBlank() || cd.modelId == activeModelKeyId)
                }
            }
            LaunchedEffect(activeCooldowns) {
                cooldownNowMs = System.currentTimeMillis()
                while (activeCooldowns.any { it.resetAtMillis > cooldownNowMs }) {
                    delay(1000L)
                    cooldownNowMs = System.currentTimeMillis()
                }
            }
            if (activeCooldown != null) {
                val remainingStr = CrashRecoveryCoordinator.formatCooldownRemaining(
                    resetAtMillis = activeCooldown.resetAtMillis,
                    nowMillis = cooldownNowMs
                )
                val cooldownModelLabel = currentModel?.displayName
                    ?: activeCooldown.modelId.ifBlank { activeCooldown.providerId }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("chat_cooldown_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Schedule,
                            contentDescription = "Provider cooldown active",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.cooldown_chip_format, cooldownModelLabel, remainingStr),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { onRetryCooldown(activeCooldown) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .testTag("chat_cooldown_retry_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.cooldown_retry_now),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            // Consolidated mode chip bar rendered cleanly once below before composer

            // Compact horizontal attachment tray (<= 6 visible + View all)
            if (pendingAttachments.isNotEmpty()) {
                val visibleLimit = 6
                val visibleAttachments = pendingAttachments.take(visibleLimit)
                val overflowCount = (pendingAttachments.size - visibleLimit).coerceAtLeast(0)
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .testTag("chat_attachment_tray"),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(visibleAttachments) { idx, att ->
                        val bmp = att.bitmap
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable { previewingAttachment = att }
                                .testTag("chat_attachment_thumb_$idx")
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = stringResource(R.string.cd_preview_attachment),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AttachFile,
                                        contentDescription = att.name,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = att.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box(
                                contentAlignment = Alignment.TopEnd,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(48.dp)
                                    .clickable { onRemoveAttachment(idx) }
                                    .testTag("chat_attachment_remove_$idx")
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(2.dp),
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = stringResource(R.string.cd_remove_attachment),
                                            tint = MaterialTheme.colorScheme.inverseOnSurface,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (overflowCount > 0) {
                        item(key = "attachments_view_all") {
                            AssistChip(
                                onClick = { showAllAttachmentsSheet = true },
                                label = { Text(stringResource(R.string.attachments_view_all, overflowCount)) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("chat_attachments_view_all")
                            )
                        }
                    }
                }
            }

            // Spring-Expandable Focused Attachments & Modes Tray
            AnimatedVisibility(
                visible = showToolsTray,
                enter = fadeIn(tween(110)) + expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)),
                exit = fadeOut(tween(85)) + shrinkVertically(tween(110))
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    ),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ComposerToolTile(
                            icon = Icons.Outlined.Image,
                            label = "Photo",
                            active = false,
                            onClick = {
                                showToolsTray = false
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            testTag = "chat_attach_photo_btn"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.VideoFile,
                            label = "Video",
                            active = false,
                            onClick = {
                                showToolsTray = false
                                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            },
                            testTag = "chat_attach_video_btn"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.AttachFile,
                            label = "File",
                            active = false,
                            onClick = {
                                showToolsTray = false
                                docPicker.launch(arrayOf("text/*", "application/json", "*/*"))
                            },
                            testTag = "chat_attach_doc_btn"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.Public,
                            label = "Web Search",
                            active = searchGroundingEnabled,
                            onClick = onToggleSearchGrounding,
                            testTag = "chat_search_toggle"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.Psychology,
                            label = "Think Deeper",
                            active = highThinkingEnabled,
                            onClick = onToggleHighThinking,
                            testTag = "chat_thinking_toggle"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.School,
                            label = "Flashcards",
                            active = false,
                            onClick = {
                                showToolsTray = false
                                composerInput = "Create 5 interactive study flashcards on "
                            },
                            testTag = "chat_quick_flashcards_btn"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.Schedule,
                            label = "Schedule",
                            active = false,
                            onClick = {
                                showToolsTray = false
                                showQuickToolsDialog = true
                            },
                            testTag = "chat_quick_schedule_btn"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.AutoFixHigh,
                            label = "Polish Prompt",
                            active = composerInput.isNotBlank(),
                            onClick = {
                                val raw = composerInput.trim()
                                composerInput = if (raw.isBlank()) {
                                    "Goal: \nContext: \nConstraints: concise, accurate, step-by-step"
                                } else if (!raw.contains("Goal:", ignoreCase = true)) {
                                    "Goal: $raw\nRequirements: provide clear reasoning, edge cases, and ready-to-use output."
                                } else raw
                                showToolsTray = false
                            },
                            testTag = "chat_enhance_prompt_btn"
                        )
                        // Plan Mode toggle frozen — AIO now tracks steps automatically via compact auto-todos.
                        ComposerToolTile(
                            icon = Icons.Outlined.Terminal,
                            label = stringResource(R.string.composer_open_dusk),
                            active = false,
                            onClick = {
                                showToolsTray = false
                                onOpenDuskWorkspace()
                            },
                            testTag = "chat_open_dusk_btn"
                        )
                    }
                }
            }

            if (dockedCallTray != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .align(Alignment.CenterHorizontally)
                ) {
                    dockedCallTray()
                }
            }

            // One slim row of active mode chips above the input (Plan Mode chip frozen)
            val isPolishLockActive = activeSteeringMode == com.example.engine.TurnSteeringMode.SURGICAL_POLISH
            if (highThinkingEnabled || searchGroundingEnabled || isPolishLockActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isPolishLockActive) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onSetSteeringMode(com.example.engine.TurnSteeringMode.AUTO) }
                                .testTag("chat_mode_chip_polish")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp))
                                )
                                Text(
                                    text = "Polish Lock",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Turn off polish lock",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (highThinkingEnabled) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onToggleHighThinking() }
                                .testTag("chat_mode_chip_deep_think")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Text(
                                    text = "Deep Think",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Turn off deep think",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (searchGroundingEnabled) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onToggleSearchGrounding() }
                                .testTag("chat_mode_chip_web_search")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(MaterialTheme.colorScheme.secondary)
                                )
                                Text(
                                    text = "Web Search",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Turn off web search",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (highDemandPause != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("chat_high_demand_pause_card")
                ) {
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
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Schedule,
                                    contentDescription = if (highDemandPause.isEmptyResponse) "No answer came back" else "Request paused",
                                    tint = if (highDemandPause.isEmptyResponse) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (highDemandPause.isEmptyResponse) "No answer came back" else "Request paused",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = onDismissHighDemand,
                                modifier = Modifier.testTag("high_demand_dismiss_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Dismiss pause notice",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = highDemandPause.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (highDemandPause.failedModelName.isNotBlank() || highDemandPause.resetTimeHint.isNotBlank()) {
                            val metaLine = buildString {
                                if (highDemandPause.failedModelName.isNotBlank()) append(highDemandPause.failedModelName)
                                if (highDemandPause.resetTimeHint.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append("Resets ${highDemandPause.resetTimeHint}")
                                }
                            }
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onRetryHighDemand,
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("high_demand_retry_btn")
                            ) {
                                Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                            if (highDemandPause.canSwitchWebAccount) {
                                OutlinedButton(
                                    onClick = onSwitchWebAccount,
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("high_demand_switch_account_btn")
                                ) {
                                    Text("Switch account")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (developerMode) showModelPicker = true else showTierPicker = true
                                },
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("high_demand_choose_model_btn")
                            ) {
                                Text("Choose another model")
                            }
                            AioTier.entries.filter { it != highDemandPause.tier }.forEach { altTier ->
                                OutlinedButton(
                                    onClick = { onSwitchTierAndRetry(altTier) },
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("high_demand_switch_${altTier.name.lowercase()}")
                                ) {
                                    Text("Try ${altTier.label}")
                                }
                            }
                        }
                    }
                }
            }

            // Crisp flat Slate composer container
            val cardBg = MaterialTheme.colorScheme.surfaceContainerLow
            val cardBorderColor = if (isComposerHighlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }

            if (!isOnline) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.38f)),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                        .testTag("chat_offline_notice")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = stringResource(R.string.cd_offline_status),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.offline_banner_message),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Surface(
                color = cardBg,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, cardBorderColor),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 14.dp)
                    .padding(top = 4.dp, bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showToolsTray = !showToolsTray
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_tools_toggle_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Toggle attachments and tools",
                            tint = if (tokens.isDark) tokens.glowPrimary.copy(alpha = 0.90f) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(21.dp)
                                .graphicsLayer { rotationZ = plusRotation }
                        )
                    }

                    val inputTextColor = MaterialTheme.colorScheme.onSurface
                    val placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    BasicTextField(
                        value = composerInput,
                        onValueChange = { newText ->
                            val deltaChars = newText.length - composerInput.length
                            val deltaLines = newText.lines().size - composerInput.lines().size
                            val isLargePaste = deltaChars >= ProgressiveContextReader.AUTO_ATTACH_PASTE_MIN_CHARS ||
                                deltaLines >= ProgressiveContextReader.AUTO_ATTACH_PASTE_MIN_LINES
                            if (isLargePaste) {
                                val old = composerInput
                                var prefixLen = 0
                                val minLen = minOf(old.length, newText.length)
                                while (prefixLen < minLen && old[prefixLen] == newText[prefixLen]) {
                                    prefixLen++
                                }
                                var suffixLen = 0
                                val maxSuffix = minOf(old.length - prefixLen, newText.length - prefixLen)
                                while (
                                    suffixLen < maxSuffix &&
                                    old[old.length - 1 - suffixLen] == newText[newText.length - 1 - suffixLen]
                                ) {
                                    suffixLen++
                                }
                                val pasted = newText.substring(prefixLen, newText.length - suffixLen)
                                if (pasted.length >= ProgressiveContextReader.AUTO_ATTACH_PASTE_MIN_CHARS ||
                                    pasted.lines().size >= ProgressiveContextReader.AUTO_ATTACH_PASTE_MIN_LINES
                                ) {
                                    val fileName = ProgressiveContextReader.detectPasteFilename(
                                        pasted,
                                        pendingAttachments.size + 1
                                    )
                                    onAddAttachment(
                                        ChatAttachment(
                                            name = fileName,
                                            mimeType = "text/plain",
                                            textSnippet = pasted
                                        )
                                    )
                                    composerInput = (newText.substring(0, prefixLen) +
                                        newText.substring(newText.length - suffixLen)).trim()
                                    Toast.makeText(
                                        context,
                                        "Attached large text (${pasted.lines().size} lines) as $fileName",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    composerInput = newText
                                }
                            } else {
                                composerInput = newText
                            }
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            color = inputTextColor
                        ),
                        cursorBrush = SolidColor(if (tokens.isDark) tokens.glowPrimary else MaterialTheme.colorScheme.primary),
                        maxLines = 5,
                        decorationBox = { innerTextField ->
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .padding(horizontal = 4.dp, vertical = 10.dp)
                            ) {
                                if (composerInput.isEmpty()) {
                                    val hint = when {
                                        activeSteeringMode == com.example.engine.TurnSteeringMode.SURGICAL_POLISH ->
                                            "Describe polish tweak (keeps layout & architecture)…"
                                        searchGroundingEnabled -> "Search the web and ask…"
                                        else -> "Message AIO…"
                                    }
                                    Text(
                                        text = hint,
                                        color = placeholderColor,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_composer_input")
                    )

                    if (!isGenerating && (!hasSendable || isRecordingAudio)) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                triggerMicOrPermission(forVoiceCall = false)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("chat_mic_transcribe_btn")
                        ) {
                            Icon(
                                imageVector = if (isRecordingAudio) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = stringResource(R.string.cd_mic_transcribe),
                                tint = when {
                                    isRecordingAudio -> MaterialTheme.colorScheme.error
                                    tokens.isDark -> tokens.glowPrimary.copy(alpha = 0.84f)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    val actionMode = when {
                        isGenerating -> 2
                        hasSendable -> 1
                        else -> 0
                    }
                        AnimatedContent(
                            targetState = actionMode,
                            transitionSpec = {
                                (fadeIn() + scaleIn(initialScale = 0.8f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.8f))
                            },
                            label = "composer_primary_action"
                        ) { mode ->
                            when (mode) {
                                2 -> {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onStopGeneration()
                                            }
                                            .testTag("chat_stop_button")
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(11.dp)
                                                        .clip(RoundedCornerShape(2.dp))
                                                        .background(MaterialTheme.colorScheme.surface)
                                                )
                                            }
                                        }
                                    }
                                }
                                1 -> {
                                    // Primary PFP/theme accent scoped exclusively to the send button
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                dispatchPrompt(composerInput)
                                            }
                                            .testTag("chat_send_button")
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                                    contentDescription = stringResource(R.string.cd_send_message),
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                triggerMicOrPermission(forVoiceCall = true)
                                            }
                                            .testTag("chat_live_voice_btn")
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                AioStudioIcon(
                                                    kind = StudioIconKind.VOICE_WAVE,
                                                    tint = MaterialTheme.colorScheme.onSurface,
                                                    accent = tokens.highlightRim,
                                                    modifier = Modifier.size(19.dp)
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

    if (showModelPicker && developerMode) {
        ModelPickerBottomSheet(
            catalog = catalog,
            selectedModelId = selectedModelId,
            selectedProviderId = selectedProviderId,
            connectedProviderIds = connectedProviderIds,
            onSelectModel = onSelectModel,
            onDismiss = { showModelPicker = false },
            geminiConnectionMode = geminiConnectionMode,
            activeWebAccountLabel = activeAccountLabel
        )
    }

    if (showTierPicker) {
        AioTierPickerBottomSheet(
            selectedTier = aioTier,
            onSelectTier = onSelectAioTier,
            onDismiss = { showTierPicker = false }
        )
    }

    if (showHistorySheet) {
        HistoryAndCompareSheet(
            initialTab = historySheetInitialTab,
            conversations = conversations,
            activeConversationId = activeConversationId,
            catalog = catalog,
            compareResults = compareResults,
            isGenerating = isGenerating,
            onSelectConversation = onSelectConversation,
            onNewConversation = onNewConversation,
            onPinConversation = onPinConversation,
            onRenameConversation = { conv ->
                renamingConv = conv
                renameDraft = conv.title
            },
            onDeleteConversation = onDeleteConversation,
            onRunCompare = onRunCompare,
            onDismiss = { showHistorySheet = false },
            onSyncRemoteChats = onSyncRemoteChats,
            onDeleteConversationWithRemote = onDeleteConversationWithRemote
        )
    }

    if (showContextInspector) {
        val estTokens = remember(messages) { messages.sumOf { (it.content.length / 4).coerceAtLeast(1) } }
        ContextInspectorSheet(
            workspaceName = workspaceName,
            workspacePrompt = workspacePrompt,
            customInstructions = customInstructions,
            includeKnowledge = includeWorkspaceKnowledge,
            knowledgeCount = knowledgeCount,
            estimatedTokens = estTokens,
            autoFallbackEnabled = autoFallbackEnabled,
            onAutoFallbackChange = onToggleAutoFallback,
            onCustomInstructionsChange = onSetCustomInstructions,
            onIncludeKnowledgeChange = onSetIncludeKnowledge,
            onDismiss = { showContextInspector = false }
        )
    }

    if (showQuickToolsDialog) {
        QuickDeviceScheduleDialog(
            onLaunchTimer = { secs, label ->
                DeviceActionHelper.launchSetTimer(context, secs, label)
                showQuickToolsDialog = false
            },
            onLaunchAlarm = { hr, min, label ->
                DeviceActionHelper.launchSetAlarm(context, hr, min, label)
                showQuickToolsDialog = false
            },
            onLaunchCalendar = { title, mins ->
                DeviceActionHelper.launchCalendarEvent(context, title = title, durationMinutes = mins)
                showQuickToolsDialog = false
            },
            onAskAssistant = { prompt ->
                showQuickToolsDialog = false
                dispatchPrompt(prompt)
            },
            onDismiss = { showQuickToolsDialog = false }
        )
    }

    showPaidDialogFor?.let { paidModel ->
        PaidApprovalDialog(
            model = paidModel,
            actionDescription = "Send prompt to paid external model",
            onConfirm = {
                showPaidDialogFor = null
                composerInput = ""
                showToolsTray = false
                onSendMessage(pendingSendText)
            },
            onDismiss = { showPaidDialogFor = null }
        )
    }

    celebratingReleaseSummary?.let { summary ->
        GitHubReleaseCelebrationDialog(
            releaseResultSummary = summary,
            onDismiss = { celebratingReleaseSummary = null },
            onOpenUrl = { url ->
                celebratingReleaseSummary = null
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                runCatching { context.startActivity(intent) }
            }
        )
    }

    if (firstProjectStoragePromptVisible) {
        var selectedStorage by remember(firstProjectStoragePromptVisible) {
            mutableStateOf(defaultStorageBackend)
        }
        AlertDialog(
            onDismissRequest = onDismissFirstProjectStoragePrompt,
            title = {
                Text(
                    text = stringResource(R.string.storage_picker_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.storage_picker_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    ProjectStorageBackend.entries.forEach { backend ->
                        val isSelected = selectedStorage == backend
                        Surface(
                            onClick = { selectedStorage = backend },
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .testTag("storage_picker_choice_${backend.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                androidx.compose.material3.RadioButton(
                                    selected = isSelected,
                                    onClick = { selectedStorage = backend }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = backend.shortLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = backend.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSelectFirstProjectStorage(selectedStorage) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("storage_picker_confirm_btn")
                ) {
                    Text("Save & continue")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissFirstProjectStoragePrompt,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("storage_picker_dismiss_btn")
                ) {
                    Text("Not now")
                }
            }
        )
    }

    rateLimitAskPrompt?.let { rlPrompt ->
        RateLimitAskDialog(
            promptUi = rlPrompt,
            onAction = onRateLimitAction,
            onDismiss = onDismissRateLimitAsk
        )
    }

    editingMessage?.let { targetMsg ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Edit & Resend Message") },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = editDraft.isNotBlank(),
                    onClick = {
                        val m = targetMsg
                        val txt = editDraft.trim()
                        editingMessage = null
                        onEditAndResend(m, txt)
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Resend") }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingMessage = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    renamingConv?.let { targetConv ->
        AlertDialog(
            onDismissRequest = { renamingConv = null },
            title = { Text("Rename Conversation") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = renameDraft.isNotBlank(),
                    onClick = {
                        onRenameConversation(targetConv, renameDraft.trim())
                        renamingConv = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { renamingConv = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    previewingAttachment?.let { att ->
        val bmp = att.bitmap
        val snippet = att.textSnippet.orEmpty()
        val linesCount = if (snippet.isBlank()) 0 else snippet.lines().size
        AlertDialog(
            onDismissRequest = { previewingAttachment = null },
            title = {
                Text(
                    text = att.name,
                    fontFamily = SpaceGroteskFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = att.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "${bmp.width} × ${bmp.height} · ${att.mimeType}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (snippet.isNotBlank()) {
                        Text(
                            text = "$linesCount lines · ${snippet.length} chars · Long inputs auto-read section-by-section",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                        ) {
                            Text(
                                text = snippet.take(12_000),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    } else if (bmp == null) {
                        Text(
                            text = "${att.name} (${att.mimeType})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                if (snippet.isNotBlank()) {
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(snippet))
                            android.widget.Toast.makeText(context, "Copied attachment to clipboard", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("copy_attachment_btn")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy")
                    }
                } else {
                    TextButton(onClick = { previewingAttachment = null }) { Text("Done") }
                }
            },
            dismissButton = {
                if (snippet.isNotBlank()) {
                    TextButton(onClick = { previewingAttachment = null }) { Text("Close") }
                }
            }
        )
    }

    lightboxGallery?.let { (gallery, startIdx) ->
        if (gallery.isNotEmpty()) {
            AttachmentLightboxDialog(
                attachments = gallery,
                initialIndex = startIdx.coerceIn(0, gallery.lastIndex),
                onDismiss = { lightboxGallery = null }
            )
        }
    }

    previewingPastedArtifact?.let { artifact ->
        PastedSourceViewerSheet(
            artifact = artifact,
            onDismiss = { previewingPastedArtifact = null }
        )
    }

    if (showAllAttachmentsSheet && pendingAttachments.isNotEmpty()) {
        AllAttachmentsSheet(
            attachments = pendingAttachments,
            onRemoveAttachment = { idx ->
                onRemoveAttachment(idx)
                if (pendingAttachments.size <= 1) showAllAttachmentsSheet = false
            },
            onPreviewTextAttachment = { att ->
                showAllAttachmentsSheet = false
                previewingAttachment = att
            },
            onDismiss = { showAllAttachmentsSheet = false }
        )
    }

    summarySheetConfig?.let { cfg ->
        val trace = if (cfg.isStreaming) streamingReasoning else cfg.reasoningTrace
        WorkSummarySheet(
            events = agentEvents,
            thinkingTrace = trace,
            planPoints = roadmapState?.planPoints.orEmpty(),
            turnCheckpoint = if (cfg.isStreaming) null else turnCheckpoint,
            onRollbackTurn = if (turnCheckpoint?.canRollback == true) onRollbackTurn else null,
            onSwitchToPolish = {
                onSetSteeringMode(com.example.engine.TurnSteeringMode.SURGICAL_POLISH)
                Toast.makeText(
                    context,
                    "Polish Lock armed — next prompt refines in-place without changing architecture",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onRebuildClean = if (!isGenerating && turnCheckpoint != null) onRebuildClean else null,
            onDismiss = { summarySheetConfig = null }
        )
    }
}

private fun formatProviderModelLabel(providerLabel: String, modelLabel: String): String {
    val cleanProvider = providerLabel.trim()
    val cleanModel = modelLabel.trim()
    if (cleanModel.isBlank()) return cleanProvider
    val stripped = when {
        cleanModel.startsWith("$cleanProvider ·", ignoreCase = true) ->
            cleanModel.substring(cleanProvider.length + 2).trim()
        cleanModel.startsWith("$cleanProvider:", ignoreCase = true) ->
            cleanModel.substring(cleanProvider.length + 1).trim()
        cleanModel.startsWith("$cleanProvider -", ignoreCase = true) ->
            cleanModel.substring(cleanProvider.length + 2).trim()
        else -> cleanModel
    }
    if (stripped.isBlank() || stripped.equals(cleanProvider, ignoreCase = true)) {
        return cleanProvider
    }
    // Provider icon is already displayed beside the label; keep compact pills readable on narrow phones.
    return stripped
}

private data class StarterItem(
    val prompt: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatWelcomeStage(
    workspaceName: String,
    viewportHeight: Dp = 520.dp,
    onSelectStarter: (String) -> Unit,
    onBrowseModes: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    val isCompact = viewportHeight < 440.dp
    val isSpacious = viewportHeight > 580.dp
    val starters = remember {
        listOf(
            StarterItem(
                prompt = "Build a multi-file Dusk WebGL 3D game architecture with Three.js importmap, fixed-timestep physics loop, instanced world geometry, tactical HUD, and WebAudio procedural sound effects",
                title = "WebGL / 3D Engine",
                subtitle = "Three.js · Importmap · GLSL",
                icon = Icons.Outlined.SportsEsports
            ),
            StarterItem(
                prompt = "Build a multi-file Dusk HTML5 Canvas 2D simulation engine with delta-time state machine, spatial collision grid, particle pool, hitstop feedback, and responsive touch + keyboard controls",
                title = "Canvas 2D Engine",
                subtitle = "Fixed timestep · Input rig",
                icon = Icons.Outlined.Terminal
            ),
            StarterItem(
                prompt = "Build a multi-file Dusk SaaS telemetry workstation dashboard with real-time SVG trend charts, filterable execution ledger, keyboard command palette, and persistent local state",
                title = "SaaS Workstation",
                subtitle = "Telemetry · Ledger · Palette",
                icon = Icons.Outlined.Web
            ),
            StarterItem(
                prompt = "Build an interactive technical architecture deck with slide transitions, live SVG system diagrams, monospace benchmarks, and keyboard/swipe navigation",
                title = "Architecture Deck",
                subtitle = "SVG diagrams · Benchmarks",
                icon = Icons.Outlined.Slideshow
            )
        )
    }

    val hasCustomWorkspace = workspaceName.isNotBlank() &&
        !workspaceName.equals("Default", ignoreCase = true) &&
        !workspaceName.equals("AIO Workspace", ignoreCase = true)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = when {
                    isCompact -> 12.dp
                    isSpacious -> (viewportHeight * 0.08f).coerceAtMost(60.dp)
                    else -> 22.dp
                },
                bottom = if (isCompact) 12.dp else 20.dp
            )
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 14.dp else 18.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(2.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp))
                )
                Text(
                    text = "AIO WORKSTATION · VERIFIED PIPELINE",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.6.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.size(if (isCompact) 44.dp else 52.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                AioOrbitalEmblem(
                    tint = MaterialTheme.colorScheme.onSurface,
                    accent = tokens.highlightRim,
                    modifier = Modifier.size(if (isCompact) 24.dp else 28.dp)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Text(
                text = "Start a project or build",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = if (isCompact) 22.sp else if (isSpacious) 27.sp else 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp
                ),
                fontFamily = SpaceGroteskFamily,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Multi-file WebGL engines, Dusk workspaces, and checkpointed production builds across frontier and compact models.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (hasCustomWorkspace) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(2.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(2.dp))
                        .clickable(onClick = onBrowseModes)
                        .testTag("empty_state_action_button")
                ) {
                    Text(
                        text = workspaceName,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            starters.chunked(2).forEachIndexed { rowIdx, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEachIndexed { colIdx, starter ->
                        val idx = rowIdx * 2 + colIdx
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 68.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onSelectStarter(starter.prompt) }
                                .testTag("chat_starter_card_$idx")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = starter.icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = starter.title,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = starter.subtitle,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            val surprisePrompts = remember {
                listOf(
                    "Build a multi-file Dusk Three.js low-poly orbital docking simulator with Newtonian RCS thrusters, docking alignment reticle, and WebAudio thruster foley",
                    "Build a multi-file Dusk Canvas 2D tactical roguelike arena with fixed-timestep AI waves, cooldown hotbar, hitstop feedback, and deterministic seed support",
                    "Build a multi-file Dusk WebGL shader terrain flyover with custom GLSL heightmap vertex/fragment shaders, HUD altimeter, and camera autopilot",
                    "Build a multi-file Dusk SaaS release pipeline monitor with build matrix cards, live log inspector, latency sparklines, and state-backed run history"
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onSelectStarter(surprisePrompts.random()) }
                    .testTag("chat_surprise_me_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.welcome_surprise_me),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("AUTO-CHECKPOINT", "ATOMIC PATCHES", "GLSL / ES VERIFY").forEach { spec ->
                Text(
                    text = spec,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.4.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AttachmentLightboxDialog(
    attachments: List<ChatAttachmentEntity>,
    initialIndex: Int,
    onDismiss: () -> Unit
) {
    var activeIndex by remember(attachments, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, attachments.lastIndex))
    }
    val current = attachments[activeIndex]
    var scale by remember(activeIndex) { mutableStateOf(1f) }
    var offset by remember(activeIndex) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        offset = if (nextScale > 1.02f) offset + panChange else Offset.Zero
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF0050811))
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .testTag("attachment_lightbox_dialog")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(activeIndex) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.4f
                                }
                            }
                        )
                    }
                    .transformable(state = transformState),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = File(current.localFilePath.ifBlank { current.thumbnailPath }),
                    contentDescription = current.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 56.dp)
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (attachments.size > 1) {
                        "${current.displayName} (${activeIndex + 1}/${attachments.size})"
                    } else {
                        current.displayName
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("attachment_lightbox_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close preview",
                        tint = Color.White
                    )
                }
            }

            if (attachments.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color(0x991E293B),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        IconButton(
                            onClick = { if (activeIndex > 0) activeIndex-- },
                            enabled = activeIndex > 0,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Previous image",
                                tint = if (activeIndex > 0) Color.White else Color.White.copy(alpha = 0.35f)
                            )
                        }
                    }
                    Surface(
                        color = Color(0x991E293B),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        IconButton(
                            onClick = { if (activeIndex < attachments.lastIndex) activeIndex++ },
                            enabled = activeIndex < attachments.lastIndex,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "Next image",
                                tint = if (activeIndex < attachments.lastIndex) Color.White else Color.White.copy(alpha = 0.35f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposerToolTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickDeviceScheduleDialog(
    onLaunchTimer: (Int, String) -> Unit,
    onLaunchAlarm: (Int, Int, String) -> Unit,
    onLaunchCalendar: (String, Int) -> Unit,
    onAskAssistant: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableIntStateOf(0) } // 0: Timer, 1: Alarm, 2: Calendar
    var titleDraft by remember { mutableStateOf("") }
    var minutesInput by remember { mutableStateOf("25") }
    var alarmHour by remember { mutableStateOf("07") }
    var alarmMin by remember { mutableStateOf("30") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Device Schedule & Timers", fontFamily = SpaceGroteskFamily) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        leadingIcon = { Icon(Icons.Outlined.Timer, null, Modifier.size(16.dp)) },
                        label = { Text("Timer") }
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        leadingIcon = { Icon(Icons.Outlined.Alarm, null, Modifier.size(16.dp)) },
                        label = { Text("Alarm") }
                    )
                    FilterChip(
                        selected = mode == 2,
                        onClick = { mode = 2 },
                        leadingIcon = { Icon(Icons.Outlined.Event, null, Modifier.size(16.dp)) },
                        label = { Text("Calendar") }
                    )
                }

                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text(if (mode == 2) "Event title" else "Label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                when (mode) {
                    0 -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("5", "15", "25", "45").forEach { preset ->
                                FilterChip(
                                    selected = minutesInput == preset,
                                    onClick = { minutesInput = preset },
                                    label = { Text("${preset}m") }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = minutesInput,
                            onValueChange = { s -> minutesInput = s.filter { it.isDigit() }.take(3) },
                            label = { Text("Minutes") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    1 -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = alarmHour,
                                onValueChange = { s -> alarmHour = s.filter { it.isDigit() }.take(2) },
                                label = { Text("Hour (0-23)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = alarmMin,
                                onValueChange = { s -> alarmMin = s.filter { it.isDigit() }.take(2) },
                                label = { Text("Min (0-59)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    else -> {
                        OutlinedTextField(
                            value = minutesInput,
                            onValueChange = { s -> minutesInput = s.filter { it.isDigit() }.take(3) },
                            label = { Text("Duration (minutes)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val label = titleDraft.trim()
                    when (mode) {
                        0 -> onLaunchTimer((minutesInput.toIntOrNull() ?: 25).coerceAtLeast(1) * 60, label.ifBlank { "Focus Timer" })
                        1 -> onLaunchAlarm(alarmHour.toIntOrNull() ?: 7, alarmMin.toIntOrNull() ?: 30, label.ifBlank { "Alarm" })
                        else -> onLaunchCalendar(label.ifBlank { "Scheduled Session" }, (minutesInput.toIntOrNull() ?: 60).coerceAtLeast(15))
                    }
                },
                modifier = Modifier.testTag("quick_schedule_launch_btn")
            ) {
                Text("Launch Now")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        val label = titleDraft.trim().ifBlank { "session" }
                        val prompt = when (mode) {
                            0 -> "Set a ${minutesInput.ifBlank { "25" }} minute timer for $label"
                            1 -> "Set an alarm at ${alarmHour.ifBlank { "07" }}:${alarmMin.ifBlank { "30" }} for $label"
                            else -> "Schedule a calendar event for $label lasting ${minutesInput.ifBlank { "60" }} minutes"
                        }
                        onAskAssistant(prompt)
                    }
                ) {
                    Text("Ask Chat")
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun InlinePlanProposalCard(
    proposal: PlanProposalUi,
    onDismiss: () -> Unit,
    onRevisePlan: (String) -> Unit,
    onProceedPlan: () -> Unit
) {
    var expandedSteps by remember(proposal.projectId, proposal.title) { mutableStateOf(true) }
    var showInlineRevise by remember(proposal.projectId, proposal.title) { mutableStateOf(false) }
    var showFullMarkdown by remember(proposal.projectId, proposal.title) { mutableStateOf(false) }
    var reviseText by remember(proposal.projectId, proposal.title) { mutableStateOf("") }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("plan_proposal_card")
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { expandedSteps = !expandedSteps }
                        .testTag("plan_proposal_collapse_toggle"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Assignment,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = proposal.title.ifBlank { "Implementation Plan" },
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (proposal.milestones.isNotEmpty()) {
                                "${proposal.milestones.size} ${if (proposal.milestones.size == 1) "step" else "steps"} · Tap to ${if (expandedSteps) "collapse" else "expand"}"
                            } else {
                                "Proposed blueprint · Ready to review"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("plan_proposal_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss plan proposal",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expandedSteps && proposal.milestones.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp)
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    proposal.milestones.forEachIndexed { idx, ms ->
                        val isLast = idx == proposal.milestones.lastIndex
                        val indexNum = "%02d".format(idx + 1)
                        val rawId = ms.id.ifBlank { "P${idx + 1}" }
                        val cleanLabel = ms.label
                            .removePrefix("$rawId ")
                            .removePrefix("${rawId}: ")
                            .removePrefix("$rawId — ")
                            .trim()
                            .ifBlank { ms.label }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(24.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = indexNum,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 9.sp,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (!isLast) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .weight(1f)
                                            .padding(vertical = 3.dp)
                                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(top = 2.dp, bottom = if (isLast) 2.dp else 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = cleanLabel,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.5.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (ms.detail.isNotBlank()) {
                                    Text(
                                        text = ms.detail,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (expandedSteps && proposal.markdown.isNotBlank()) {
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { showFullMarkdown = !showFullMarkdown }
                        .testTag("plan_proposal_expand_md_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showFullMarkdown) "Hide details" else "Read full plan",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (showFullMarkdown) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                AnimatedVisibility(visible = showFullMarkdown) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            MarkdownMessageContent(
                                markdown = proposal.markdown,
                                isStreaming = false,
                                foldLongReplies = false
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showInlineRevise) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Simpler scope", "More modular", "Add tests").forEach { quick ->
                            Surface(
                                onClick = {
                                    reviseText = if (reviseText.isBlank()) quick else "$reviseText, $quick"
                                },
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = quick,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = reviseText,
                        onValueChange = { reviseText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 84.dp)
                            .testTag("plan_revise_input"),
                        placeholder = { Text("Describe changes to steps, architecture, or files…") },
                        maxLines = 4,
                        shape = RoundedCornerShape(4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showInlineRevise) {
                    TextButton(
                        onClick = {
                            showInlineRevise = false
                            reviseText = ""
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("plan_revise_cancel_btn")
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            val feedback = reviseText.trim()
                            if (feedback.isNotBlank()) {
                                showInlineRevise = false
                                reviseText = ""
                                onRevisePlan(feedback)
                            }
                        },
                        enabled = reviseText.trim().isNotBlank(),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("plan_revise_submit_btn")
                    ) {
                        Text("Apply revision", maxLines = 1, softWrap = false)
                    }
                } else {
                    OutlinedButton(
                        onClick = { showInlineRevise = true },
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("plan_proposal_revise_btn")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.plan_proposal_revise_cta), maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = onProceedPlan,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("plan_proposal_proceed_btn")
                    ) {
                        Text(stringResource(R.string.roadmap_proceed_cta), maxLines = 1, softWrap = false)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

