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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.SolidColor
import android.widget.Toast
import com.example.ai.ProgressiveContextReader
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
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.google.firebase.auth.FirebaseUser
import java.io.File
import com.example.ai.CatalogModel
import com.example.ai.ChatAttachment
import com.example.ai.ProviderId
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.engine.AioStagedCreationEngine
import com.example.engine.AioToolInvocation
import com.example.engine.ArkProject
import com.example.engine.DeviceActionHelper
import com.example.engine.OffloadedTaskState
import com.example.engine.ToolConfirmationStatus
import com.example.ui.components.AioOrbitalEmblem
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.CitationsChipRow
import com.example.ui.components.DotMatrixDraftCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LocalExtendedVisuals
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.ModelPickerBottomSheet
import com.example.ui.components.OffloadedTaskCard
import com.example.ui.components.PaidApprovalDialog
import com.example.ui.components.ProviderEmblemIcon
import com.example.ui.components.ReasoningStatusHeader
import com.example.ui.components.StudioIconKind
import com.example.ui.components.parseCitationsJson
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.aioFluidCardAura
import com.example.ui.theme.aioGlow
import com.example.voice.VoiceCallUiState

@Composable
private fun AioToolConfirmationCard(
    invocation: AioToolInvocation,
    isOnline: Boolean,
    onApprove: () -> Unit,
    onSkip: () -> Unit
) {
    val blockedOffline = invocation.requiresNetwork && !isOnline && invocation.status == ToolConfirmationStatus.PENDING
    val statusColor = when (invocation.status) {
        ToolConfirmationStatus.APPROVED_DONE -> Color(0xFF34D399)
        ToolConfirmationStatus.FAILED -> Color(0xFFF87171)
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
        shape = RoundedCornerShape(16.dp),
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
                    shape = RoundedCornerShape(999.dp)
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
                        Color(0xFFFCA5A5)
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }

            if (blockedOffline) {
                Text(
                    text = stringResource(R.string.offline_tool_blocked),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFCA5A5)
                )
            }

            if (invocation.status == ToolConfirmationStatus.PENDING || invocation.status == ToolConfirmationStatus.FAILED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSkip,
                        shape = RoundedCornerShape(999.dp),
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
                        shape = RoundedCornerShape(999.dp),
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
    isGenerating: Boolean,
    chatError: String?,
    compactionNotice: String? = null,
    isOnline: Boolean = true,
    toolConfirmations: Map<String, List<AioToolInvocation>> = emptyMap(),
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
    onOpenArkInStudio: (ArkProject) -> Unit = {},
    currentUser: FirebaseUser? = null,
    cachedAvatarPath: String = "",
    cachedUserName: String = "",
    onOpenSignIn: () -> Unit = {},
    onOpenProviderSetup: (ProviderId) -> Unit = {},
    onRetryCodingEngine: (MessageEntity) -> Unit = {},
    offloadTasks: List<OffloadedTaskState> = emptyList(),
    onOpenOffloadedCreation: (OffloadedTaskState) -> Unit = {},
    onRefreshOffloadTask: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val extendedVisuals = LocalExtendedVisuals.current
    val tokens = LocalAioVisualTokens.current

    var composerInput by remember { mutableStateOf("") }
    var showToolsTray by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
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

    LaunchedEffect(transcribedDraft) {
        if (!transcribedDraft.isNullOrBlank()) {
            composerInput = if (composerInput.isBlank()) transcribedDraft else "$composerInput $transcribedDraft"
            onConsumeTranscribedDraft()
        }
    }

    val currentModel = remember(catalog, selectedModelId, selectedProviderId) {
        catalog.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
            ?: if (selectedModelId.isNotBlank()) null
            else catalog.firstOrNull { it.id == "gemini-4-hydrogen" }
                ?: catalog.firstOrNull { it.id == "gemini-3.8-flash" }
                ?: catalog.firstOrNull()
    }

    val plusRotation by animateFloatAsState(
        targetValue = if (showToolsTray) 45f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "tools_plus_rotation"
    )

    // Zero-permission PickVisualMedia & OpenDocument launchers
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream)
                    if (bmp != null) {
                        onAddAttachment(ChatAttachment(name = "Photo", mimeType = "image/jpeg", bitmap = bmp))
                        showToolsTray = false
                    }
                }
            }
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null) {
                    onAddAttachment(
                        ChatAttachment(
                            name = "Video (${bytes.size / 1024}KB)",
                            mimeType = context.contentResolver.getType(uri) ?: "video/mp4",
                            bytes = bytes.take(15_000_000).toByteArray()
                        )
                    )
                    showToolsTray = false
                }
            }
        }
    }
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.decodeToString()
                if (!raw.isNullOrBlank()) {
                    val fileName = ProgressiveContextReader.detectPasteFilename(raw, pendingAttachments.size + 1)
                        .replace("pasted_code", "doc")
                        .replace("pasted_text", "document")
                    onAddAttachment(ChatAttachment(name = fileName, mimeType = "text/plain", textSnippet = raw.take(250_000)))
                    showToolsTray = false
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
        if (requirePaidApproval && model != null && !model.isFree) {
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
    val hasConversationActivity = messages.isNotEmpty() || isGenerating

    val auroraAnim = rememberInfiniteTransition(label = "chat_aurora_pulse")
    val auroraPulse by auroraAnim.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isGenerating) 2200 else 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "chat_aurora_scale"
    )

    val bloomIntensity by animateFloatAsState(
        targetValue = when {
            !tokens.isDark -> if (isGenerating) 0.14f else if (hasConversationActivity) 0.08f else 0.06f
            isGenerating -> 1.0f
            hasConversationActivity -> 0.12f
            else -> 0.0f
        },
        animationSpec = tween(
            durationMillis = if (isGenerating) 460 else 650,
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        ),
        label = "chat_bloom_intensity"
    )

    val canvasBaseColor = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasBaseColor)
    ) {
        // Full-viewport Electric Nebula Bloom (pitch-black when idle; vivid royal cobalt-indigo bloom rising behind composer when thinking/streaming)
        if (extendedVisuals && bloomIntensity > 0.005f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                if (tokens.isDark) {
                    val isDefaultCobalt = tokens.profile == com.example.ui.theme.ThemeProfile.COBALT_OBSIDIAN
                    val coreBright = if (isDefaultCobalt) Color(0xFF8AB8FF) else tokens.highlightRim
                    val midElectric = if (isDefaultCobalt) Color(0xFF3E63FF) else tokens.glowPrimary
                    val outerIndigo = if (isDefaultCobalt) Color(0xFF2B22E8) else tokens.glowSecondary

                    // Lower vertical indigo veil grounding the bottom edge behind the 3-button / gesture bar
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.48f to Color.Transparent,
                            0.74f to outerIndigo.copy(alpha = 0.28f * bloomIntensity),
                            0.90f to midElectric.copy(alpha = 0.58f * bloomIntensity),
                            1.0f to outerIndigo.copy(alpha = 0.72f * bloomIntensity)
                        )
                    )

                    // Primary luminous electric blue-white core rising diagonally from lower-left behind composer
                    val c1 = Offset(w * 0.14f, h * 0.85f)
                    val r1 = size.maxDimension * 0.46f * auroraPulse
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to coreBright.copy(alpha = 0.96f * bloomIntensity),
                            0.28f to midElectric.copy(alpha = 0.88f * bloomIntensity),
                            0.58f to outerIndigo.copy(alpha = 0.46f * bloomIntensity),
                            1.0f to Color.Transparent,
                            center = c1,
                            radius = r1
                        ),
                        center = c1,
                        radius = r1
                    )

                    // Secondary electric violet-blue lobe filling the lower-right horizon
                    val c2 = Offset(w * 0.72f, h * 0.94f)
                    val r2 = size.maxDimension * 0.42f * (2f - auroraPulse)
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to outerIndigo.copy(alpha = 0.82f * bloomIntensity),
                            0.46f to midElectric.copy(alpha = 0.44f * bloomIntensity),
                            1.0f to Color.Transparent,
                            center = c2,
                            radius = r2
                        ),
                        center = c2,
                        radius = r2
                    )
                } else {
                    val c1 = Offset(w * 0.22f, h * 0.88f)
                    val r1 = size.maxDimension * 0.44f * auroraPulse
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to tokens.glowPrimary.copy(alpha = bloomIntensity * 0.16f),
                            0.46f to tokens.glowSecondary.copy(alpha = bloomIntensity * 0.08f),
                            1.0f to Color.Transparent,
                            center = c1,
                            radius = r1
                        ),
                        center = c1,
                        radius = r1
                    )
                    val topSpot = Offset(w * 0.18f, h * 0.12f)
                    val topR = size.maxDimension * 0.42f
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to tokens.glowSecondary.copy(alpha = 0.05f),
                            0.55f to tokens.glowPrimary.copy(alpha = 0.02f),
                            1.0f to Color.Transparent,
                            center = topSpot,
                            radius = topR
                        ),
                        center = topSpot,
                        radius = topR
                    )
                }
            }
        }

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
                        tint = if (tokens.isDark) Color.White.copy(alpha = 0.86f) else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Centered Sleek Floating Model Pill (weighted so right-side Settings gear never squishes)
                val pillProviderLabel = (currentModel?.providerId ?: selectedProviderId).displayName
                val pillModelLabel = currentModel?.displayName ?: selectedModelId
                val pillDisplayText = remember(pillProviderLabel, pillModelLabel) {
                    formatProviderModelLabel(pillProviderLabel, pillModelLabel)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = if (tokens.isDark) Color(0xFF0E1320).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.92f),
                        contentColor = if (tokens.isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            0.9.dp,
                            if (tokens.isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .widthIn(min = 112.dp, max = 228.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showModelPicker = true }
                            .testTag("chat_select_model_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            ProviderEmblemIcon(
                                providerId = (currentModel?.providerId ?: selectedProviderId).id,
                                tint = if (tokens.isDark) Color.White.copy(alpha = 0.90f) else MaterialTheme.colorScheme.primary,
                                accent = tokens.highlightRim,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = pillDisplayText,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = if (tokens.isDark) Color.White.copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(3.dp))
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.cd_pick_model),
                                tint = if (tokens.isDark) Color.White.copy(alpha = 0.56f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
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
                                ?: currentUser.email
                                ?: "A").first().uppercaseChar().toString()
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
                            color = if (tokens.isDark) Color(0xFF101624) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onOpenSignIn)
                                .testTag("chat_account_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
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
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (tokens.isDark) Color.White else MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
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
                                tint = if (tokens.isDark) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("New Chat") },
                                leadingIcon = { Icon(Icons.Outlined.Add, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNewConversation()
                                },
                                modifier = Modifier.testTag("chat_new_thread_btn")
                            )
                            DropdownMenuItem(
                                text = { Text("Compare Models") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.CompareArrows, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    historySheetInitialTab = 1
                                    showHistorySheet = true
                                },
                                modifier = Modifier.testTag("chat_open_compare_btn")
                            )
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

            if (chatError != null) {
                val isAppCheckOrTokenError = remember(chatError) {
                    val lower = chatError.lowercase()
                    "app check" in lower ||
                        "appcheck" in lower ||
                        "attestation" in lower ||
                        "token" in lower ||
                        "api key" in lower ||
                        "firebase" in lower ||
                        "403" in lower
                }
                ErrorBanner(
                    message = chatError,
                    onDismiss = onDismissError,
                    actionLabel = if (isAppCheckOrTokenError) "Setup Free Gemini Key" else null,
                    onAction = if (isAppCheckOrTokenError) {
                        {
                            onDismissError()
                            onOpenProviderSetup(ProviderId.GEMINI)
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
                                activeModelLabel = currentModel?.displayName ?: selectedModelId,
                                activeProviderLabel = (currentModel?.providerId ?: selectedProviderId).displayName,
                                viewportHeight = viewportHeight,
                                onSelectStarter = { starter ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dispatchPrompt(starter)
                                },
                                onBrowseModels = { showModelPicker = true }
                            )
                        }
                    }

                    items(messages, key = { it.id }) { msg ->
                        val isUser = msg.role == "user"
                        val citations = remember(msg.citationsJson) { parseCitationsJson(msg.citationsJson) }
                        var showUserActions by remember { mutableStateOf(false) }

                        if (isUser) {
                            // Volumetric smoked-glass right-aligned user bubble with specular edge
                            val userBubbleBg = if (tokens.isDark) {
                                Color(0xFF181A24)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                            val userBubbleText = if (tokens.isDark) {
                                Color(0xFFF3F5FB)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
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
                                        0.8.dp,
                                        if (tokens.isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .widthIn(max = 318.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .combinedClickable(
                                            onClick = { showUserActions = !showUserActions },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                showUserActions = !showUserActions
                                            }
                                        )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (msg.attachmentsSummary.isNotBlank()) {
                                            Text(
                                                text = "Attached: ${msg.attachmentsSummary}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.highlightRim
                                            )
                                        }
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
                            // Unboxed editorial AI prose anchored by circular orbital emblem (Ref 2)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Surface(
                                    color = if (tokens.isDark) Color(0xFF0E111A) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        1.dp,
                                        if (tokens.isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        AioOrbitalEmblem(
                                            tint = if (tokens.isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                                            accent = tokens.highlightRim,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = catalog.firstOrNull {
                                            it.id == msg.modelId && it.providerId.id == msg.providerId
                                        }?.displayName
                                            ?: catalog.firstOrNull { it.id == msg.modelId }?.displayName
                                            ?: msg.modelId,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = if (tokens.isDark) Color.White.copy(alpha = 0.56f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                    )

                                    if (msg.reasoningTrace.isNotBlank()) {
                                        ReasoningStatusHeader(
                                            reasoningTrace = msg.reasoningTrace,
                                            isStreaming = false,
                                            messageKey = msg.id
                                        )
                                    }

                                    val messageTools = toolConfirmations[msg.id].orEmpty()
                                    MarkdownMessageContent(
                                        markdown = msg.content,
                                        isStreaming = false,
                                        starredCreationIds = starredCreationIds,
                                        onToggleStarCreation = onToggleStarCreation,
                                        onOpenArkInStudio = onOpenArkInStudio,
                                        onSendFollowUp = onSendMessage,
                                        hideInlineDeviceActionCards = messageTools.isNotEmpty()
                                    )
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
                                            shape = RoundedCornerShape(999.dp),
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
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                clipboard.setText(AnnotatedString(msg.content))
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.ContentCopy,
                                                stringResource(R.string.cd_copy_content),
                                                Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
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
                                }
                            }
                        }
                    }

                    if (isGenerating) {
                        item(key = "streaming_indicator") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(28.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    GlowingNebulaOrb(size = 28.dp, isActive = true)
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = currentModel?.displayName ?: selectedModelId,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = if (tokens.isDark) Color.White.copy(alpha = 0.56f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                    )

                                    ReasoningStatusHeader(
                                        reasoningTrace = streamingReasoning,
                                        streamingContent = streamingContent,
                                        isStreaming = true,
                                        messageKey = "active_stream_${messages.size}"
                                    )

                                    if (!activeToolStatus.isNullOrBlank()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.testTag("chat_active_tool_status")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(13.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = activeToolStatus,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    val latestPromptForDraft = remember(messages) {
                                        messages.lastOrNull { it.role == "user" }?.content.orEmpty()
                                    }
                                    val earlyIntendedCategory = remember(latestPromptForDraft) {
                                        AioStagedCreationEngine.detectIntendedCategory(latestPromptForDraft)
                                    }
                                    val hasStreamingCreationFence = remember(streamingContent) {
                                        streamingContent.contains("```aio", ignoreCase = true) ||
                                            streamingContent.contains("```html", ignoreCase = true) ||
                                            streamingContent.contains("<!doctype", ignoreCase = true)
                                    }
                                    if (earlyIntendedCategory != null && !hasStreamingCreationFence && streamingReasoning.isNotBlank()) {
                                        val stagedSnapshot = remember(streamingReasoning, streamingContent, earlyIntendedCategory, latestPromptForDraft) {
                                            AioStagedCreationEngine.assessLiveProgress(
                                                reasoningTrace = streamingReasoning,
                                                streamingContent = streamingContent,
                                                category = earlyIntendedCategory,
                                                promptHint = latestPromptForDraft
                                            )
                                        }
                                        if (stagedSnapshot.hasActiveDrafting) {
                                            DotMatrixDraftCard(
                                                progressPercent = stagedSnapshot.progressPercent,
                                                draftTitle = "",
                                                kindLabel = earlyIntendedCategory.badge,
                                                categoryHint = earlyIntendedCategory
                                            )
                                        }
                                    }

                                    if (streamingContent.isNotBlank()) {
                                        val isAutoVerifying = remember(streamingReasoning) {
                                            streamingReasoning.contains("Auto-fixing code issues", ignoreCase = true) &&
                                                !streamingReasoning.contains("Verified creation ready", ignoreCase = true)
                                        }
                                        MarkdownMessageContent(
                                            markdown = streamingContent,
                                            isStreaming = true,
                                            isVerifying = isAutoVerifying,
                                            starredCreationIds = starredCreationIds,
                                            onToggleStarCreation = onToggleStarCreation,
                                            onOpenArkInStudio = onOpenArkInStudio,
                                            onSendFollowUp = onSendMessage
                                        )
                                    }
                                }
                            }
                        }
                    }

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
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.88f),
                    exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.88f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                ) {
                    Surface(
                        onClick = {
                            val last = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                            scrollScope.launch { listState.animateScrollToItem(last) }
                        },
                        shape = CircleShape,
                        color = if (tokens.isDark) tokens.glassSurfaceElevated else Color.White,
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

            // Active Armed Modes & Pending Attachments
            if (searchGroundingEnabled || highThinkingEnabled || pendingAttachments.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (searchGroundingEnabled) {
                        AssistChip(
                            onClick = onToggleSearchGrounding,
                            label = { Text("Web Search ×") },
                            leadingIcon = { Icon(Icons.Outlined.Public, null, Modifier.size(15.dp)) }
                        )
                    }
                    if (highThinkingEnabled) {
                        AssistChip(
                            onClick = onToggleHighThinking,
                            label = { Text("Deep Think ×") },
                            leadingIcon = { Icon(Icons.Outlined.Psychology, null, Modifier.size(15.dp)) }
                        )
                    }
                    pendingAttachments.forEachIndexed { idx, att ->
                        val bmp = att.bitmap
                        if (bmp != null) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onRemoveAttachment(idx) }
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Remove ${att.name}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    color = Color(0xCC0F172A),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(20.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Remove photo",
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            val lineCount = att.textSnippet?.lines()?.size ?: 0
                            val chipLabel = if (lineCount > 0) "${att.name} (${lineCount}L)" else att.name
                            AssistChip(
                                onClick = { previewingAttachment = att },
                                label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(Icons.Outlined.AttachFile, null, Modifier.size(15.dp)) },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { onRemoveAttachment(idx) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Remove ${att.name}",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("chat_attachment_chip_$idx")
                            )
                        }
                    }
                }
            }

            // Spring-Expandable Focused Attachments & Modes Tray
            AnimatedVisibility(
                visible = showToolsTray,
                enter = fadeIn() + expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    color = if (extendedVisuals) tokens.glassSurfaceElevated else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = if (extendedVisuals) null else BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    ),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .aioFluidCardAura(
                            cornerRadius = 22.dp,
                            enabled = extendedVisuals,
                            highlightLowerEdge = true
                        )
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
                            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            testTag = "chat_attach_photo_btn"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.VideoFile,
                            label = "Video",
                            active = false,
                            onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                            testTag = "chat_attach_video_btn"
                        )
                        ComposerToolTile(
                            icon = Icons.Outlined.AttachFile,
                            label = "File",
                            active = false,
                            onClick = { docPicker.launch(arrayOf("text/*", "application/json", "*/*")) },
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
                    }
                }
            }

            // Crisp Matte Floating Composer Card sitting sharply above the nebula bloom (no muddy wash)
            val cardBg = when {
                !tokens.isDark -> Color(0xFFFFFFFF)
                isGenerating -> Color(0xFF05060C)
                else -> Color(0xFF07080F)
            }
            val cardBorderColor = when {
                !tokens.isDark -> if (isComposerHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
                isGenerating -> Color.White.copy(alpha = 0.10f)
                isComposerHighlighted -> tokens.glowPrimary.copy(alpha = 0.68f)
                else -> tokens.glowPrimary.copy(alpha = 0.30f)
            }

            if (!isOnline) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.38f)),
                    shape = RoundedCornerShape(14.dp),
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
                            tint = Color(0xFFFCA5A5),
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
                contentColor = if (tokens.isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(28.dp),
                border = if (extendedVisuals) null else BorderStroke(1.dp, cardBorderColor),
                tonalElevation = 0.dp,
                shadowElevation = if (!tokens.isDark) 2.dp else if (isGenerating) 10.dp else 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 12.dp)
                    .padding(top = 4.dp, bottom = 8.dp)
                    .aioFluidCardAura(
                        cornerRadius = 28.dp,
                        activePulse = isGenerating || isComposerHighlighted || composerInput.isNotBlank(),
                        enabled = extendedVisuals,
                        highlightLowerEdge = true
                    )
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

                    val inputTextColor = if (tokens.isDark) Color.White.copy(alpha = 0.94f) else MaterialTheme.colorScheme.onSurface
                    val placeholderColor = if (tokens.isDark) Color.White.copy(alpha = 0.44f) else MaterialTheme.colorScheme.onSurfaceVariant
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
                                    Text(
                                        text = "Message AIO…",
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
                                    // Ref-1 bright white circle with crisp dark square Stop glyph
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onStopGeneration()
                                            }
                                            .testTag("chat_stop_button")
                                    ) {
                                        Surface(
                                            color = if (tokens.isDark) Color.White else MaterialTheme.colorScheme.primary,
                                            shape = CircleShape,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(11.dp)
                                                        .clip(RoundedCornerShape(2.5.dp))
                                                        .background(if (tokens.isDark) Color(0xFF070912) else MaterialTheme.colorScheme.onPrimary)
                                                )
                                            }
                                        }
                                    }
                                }
                                1 -> {
                                    // Ref-1 crisp outlined circle with forward arrow
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                dispatchPrompt(composerInput)
                                            }
                                            .testTag("chat_send_button")
                                    ) {
                                        Surface(
                                            color = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.primaryContainer,
                                            border = BorderStroke(
                                                1.2.dp,
                                                if (tokens.isDark) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.primary
                                            ),
                                            shape = CircleShape,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                                    contentDescription = stringResource(R.string.cd_send_message),
                                                    tint = if (tokens.isDark) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    // Glowing Voice Call circle
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                triggerMicOrPermission(forVoiceCall = true)
                                            }
                                            .testTag("chat_live_voice_btn")
                                    ) {
                                        Surface(
                                            color = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(
                                                1.2.dp,
                                                if (tokens.isDark) tokens.glowPrimary.copy(alpha = 0.68f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                            ),
                                            shape = CircleShape,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                AioStudioIcon(
                                                    kind = StudioIconKind.VOICE_WAVE,
                                                    tint = if (tokens.isDark) Color.White else MaterialTheme.colorScheme.primary,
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

    if (showModelPicker) {
        ModelPickerBottomSheet(
            catalog = catalog,
            selectedModelId = selectedModelId,
            selectedProviderId = selectedProviderId,
            connectedProviderIds = connectedProviderIds,
            onSelectModel = onSelectModel,
            onDismiss = { showModelPicker = false }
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
            onDismiss = { showHistorySheet = false }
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
                Button(onClick = {
                    val m = targetMsg
                    val txt = editDraft
                    editingMessage = null
                    onEditAndResend(m, txt)
                }) { Text("Resend") }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("Cancel") }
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
                Button(onClick = {
                    onRenameConversation(targetConv, renameDraft)
                    renamingConv = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingConv = null }) { Text("Cancel") }
            }
        )
    }

    previewingAttachment?.let { att ->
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "$linesCount lines · ${snippet.length} chars · Long inputs auto-read section-by-section on small-context models",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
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
                }
            },
            confirmButton = {
                TextButton(onClick = { previewingAttachment = null }) { Text("Close") }
            }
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
    val iconKind: StudioIconKind
)

@Composable
private fun GlowingNebulaOrb(
    size: Dp = 30.dp,
    isActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAioVisualTokens.current
    val infinite = rememberInfiniteTransition(label = "nebula_mini_orb")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 2000 else 5600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "nebula_orb_spin"
    )

    Canvas(modifier = modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension * 0.41f

        // Soft glowing rim halo
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to tokens.glowPrimary.copy(alpha = if (isActive) 0.45f else 0.25f),
                0.65f to tokens.glowSecondary.copy(alpha = if (isActive) 0.30f else 0.14f),
                1.0f to Color.Transparent,
                center = c,
                radius = this.size.minDimension * 0.56f
            ),
            radius = this.size.minDimension * 0.56f,
            center = c
        )

        // Sphere core: sculpted obsidian pupil with inner volumetric shimmer so Light mode never looks like a flat red dot
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to if (tokens.isDark) Color(0xFF0E1426) else Color(0xFF1E293B),
                0.68f to Color(0xFF060812),
                1.0f to tokens.glowPrimary.copy(alpha = if (tokens.isDark) 0.55f else 0.75f),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )

        // Rotating sweep luminous ring matching Ref-1 mini orb
        rotate(degrees = spin, pivot = c) {
            drawCircle(
                brush = Brush.sweepGradient(
                    0.0f to tokens.glowPrimary.copy(alpha = 0.28f),
                    0.28f to tokens.highlightRim.copy(alpha = 0.96f),
                    0.55f to tokens.glowSecondary.copy(alpha = 0.90f),
                    0.82f to tokens.glowPrimary.copy(alpha = 0.34f),
                    1.0f to tokens.glowPrimary.copy(alpha = 0.28f),
                    center = c
                ),
                radius = r,
                center = c,
                style = Stroke(width = 2.2.dp.toPx())
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatWelcomeStage(
    workspaceName: String,
    activeModelLabel: String,
    activeProviderLabel: String,
    viewportHeight: Dp = 520.dp,
    onSelectStarter: (String) -> Unit,
    onBrowseModels: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    val isCompact = viewportHeight < 440.dp
    val isSpacious = viewportHeight > 580.dp
    val starters = remember {
        listOf(
            StarterItem(
                prompt = "Build a fast, playable arcade game with crisp touch controls, sound effects, score counter, and restart screen",
                title = "Arcade Game",
                iconKind = StudioIconKind.ARK
            ),
            StarterItem(
                prompt = "Build a clean, practical focus timer and daily task micro-app with local storage",
                title = "Micro-App",
                iconKind = StudioIconKind.HUB
            ),
            StarterItem(
                prompt = "Make me a crisp pitch deck for an original startup idea with real content and keyboard/swipe navigation",
                title = "Pitch Deck",
                iconKind = StudioIconKind.CHAT
            ),
            StarterItem(
                prompt = "Build a responsive landing page for a modern local business with interactive sections",
                title = "Landing Page",
                iconKind = StudioIconKind.HUB
            )
        )
    }

    val subtitleModel = remember(activeProviderLabel, activeModelLabel, workspaceName) {
        val base = formatProviderModelLabel(activeProviderLabel, activeModelLabel)
        if (workspaceName != "Default" && workspaceName.isNotBlank()) "$base · $workspaceName" else base
    }

    // Calm, spacious welcome stage sized cleanly for compact phones and tablets
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = when {
                    isCompact -> 10.dp
                    isSpacious -> (viewportHeight * 0.10f).coerceAtMost(72.dp)
                    else -> 24.dp
                },
                bottom = if (isCompact) 12.dp else 20.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 12.dp else 18.dp)
    ) {
        if (!isCompact) {
            Surface(
                color = if (tokens.isDark) Color(0xFF0A0E18) else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = if (tokens.isDark) 0.34f else 0.24f)
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .fillMaxWidth(0.84f)
                    .height(112.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(R.drawable.img_welcome_obsidian_1796963101122),
                        contentDescription = stringResource(R.string.cd_aio_banner),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    0.0f to Color.Black.copy(alpha = 0.22f),
                                    0.72f to Color(0xFF060912).copy(alpha = if (tokens.isDark) 0.54f else 0.45f),
                                    1.0f to Color(0xFF060912).copy(alpha = 0.78f)
                                )
                            )
                    )
                    GlowingNebulaOrb(size = 54.dp, isActive = true)
                }
            }
        } else {
            GlowingNebulaOrb(size = 42.dp, isActive = true)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Ask or build anything",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = if (isCompact) 23.sp else if (isSpacious) 30.sp else 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp
                ),
                fontFamily = SpaceGroteskFamily,
                color = if (tokens.isDark) Color.White.copy(alpha = 0.94f) else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitleModel,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onBrowseModels)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("empty_state_action_button")
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            starters.forEachIndexed { idx, starter ->
                Surface(
                    color = if (tokens.isDark) Color(0xFF0E121D) else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (tokens.isDark) 0.55f else 0.85f)
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSelectStarter(starter.prompt) }
                        .testTag("chat_starter_card_$idx")
                ) {
                    Text(
                        text = starter.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (tokens.isDark) Color.White.copy(alpha = 0.90f) else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp)
                    )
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
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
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
