package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.setValue
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.CatalogModel
import com.example.data.local.ConversationEntity
import com.example.data.local.VoiceNaturalnessMode
import com.example.engine.NaturalVoiceOption
import com.example.ui.components.AioOrbitalEmblem
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.LocalExtendedVisuals
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.ProviderBadge
import com.example.ui.components.SegmentedPillRow
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioIconKind
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.voice.VoiceCallMode
import com.example.voice.VoiceCallPhase
import com.example.voice.VoiceCallUiState
import com.example.voice.VoicePipelineMode
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HistoryAndCompareSheet(
    initialTab: Int = 0,
    conversations: List<ConversationEntity>,
    activeConversationId: String?,
    catalog: List<CatalogModel>,
    compareResults: List<Pair<String, String>>,
    isGenerating: Boolean,
    onSelectConversation: (ConversationEntity) -> Unit,
    onNewConversation: () -> Unit,
    onPinConversation: (ConversationEntity) -> Unit,
    onRenameConversation: (ConversationEntity) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onRunCompare: (String, List<CatalogModel>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sheetTab by remember(initialTab) { mutableIntStateOf(initialTab) } // 0: Threads, 1: Compare
    var historyQuery by remember { mutableStateOf("") }
    var comparePrompt by remember { mutableStateOf("") }
    var showComparePicker by remember { mutableStateOf(false) }
    var compareModels by remember(catalog) {
        mutableStateOf(catalog.filter { it.isFree }.take(2))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = if (sheetTab == 0) "Conversations" else "Model Compare",
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = SpaceGroteskFamily
                    )
                }
                Button(
                    onClick = {
                        onNewConversation()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("sheet_new_thread_btn")
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Chat")
                }
            }

            SegmentedPillRow(
                items = listOf(
                    "threads" to "Threads (${conversations.size})",
                    "compare" to "Compare"
                ),
                selectedIndex = sheetTab,
                onSelect = { sheetTab = it },
                testTagPrefix = "history_sheet_tab"
            )

            if (sheetTab == 0) {
                OutlinedTextField(
                    value = historyQuery,
                    onValueChange = { historyQuery = it },
                    placeholder = { Text("Search threads or models...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .testTag("history_search_input")
                )

                val filteredConvs = remember(conversations, historyQuery) {
                    conversations.filter {
                        historyQuery.isBlank() || it.title.contains(historyQuery, true) || it.modelId.contains(historyQuery, true)
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 420.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (filteredConvs.isEmpty()) {
                        item {
                            EmptyStudioState(
                                icon = Icons.Outlined.History,
                                title = "No Threads Found",
                                subtitle = "Start a new conversation or clear your search filter."
                            )
                        }
                    }
                    items(filteredConvs, key = { it.id }) { conv ->
                        val isSelected = conv.id == activeConversationId
                        StudioCard(
                            highlighted = isSelected,
                            onClick = {
                                onSelectConversation(conv)
                                onDismiss()
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = (if (conv.pinned) "★ " else "") + conv.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${conv.providerId.uppercase()} · ${conv.modelId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onPinConversation(conv) }) {
                                    Icon(
                                        Icons.Outlined.PushPin,
                                        "Pin conversation",
                                        tint = if (conv.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onRenameConversation(conv) }) {
                                    Icon(Icons.Outlined.Edit, "Rename conversation")
                                }
                                IconButton(onClick = { onDeleteConversation(conv.id) }) {
                                    Icon(Icons.Outlined.Delete, "Delete conversation")
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 460.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(
                            text = "Dispatch one prompt across up to 3 providers concurrently.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            compareModels.forEach { m ->
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ProviderBadge(m.providerId)
                                        Text(m.displayName, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            AssistChip(
                                onClick = { showComparePicker = true },
                                label = { Text("Change Models") },
                                modifier = Modifier.testTag("compare_pick_models_btn")
                            )
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = comparePrompt,
                            onValueChange = { comparePrompt = it },
                            label = { Text("Comparison Prompt") },
                            minLines = 2,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("compare_prompt_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onRunCompare(comparePrompt, compareModels) },
                            enabled = comparePrompt.isNotBlank() && compareModels.isNotEmpty() && !isGenerating,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("run_multi_compare_btn")
                        ) {
                            Text(if (isGenerating) "Running concurrently..." else "Run Across ${compareModels.size} Models")
                        }
                    }
                    items(compareResults) { (name, response) ->
                        StudioCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                MarkdownMessageContent(markdown = response)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showComparePicker) {
        MultiComparePickerDialog(
            catalog = catalog,
            initialSelected = compareModels,
            onConfirmRun = { chosen ->
                compareModels = chosen
                showComparePicker = false
            },
            onDismiss = { showComparePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextInspectorSheet(
    workspaceName: String,
    workspacePrompt: String,
    customInstructions: String,
    includeKnowledge: Boolean,
    knowledgeCount: Int,
    estimatedTokens: Int,
    onCustomInstructionsChange: (String) -> Unit,
    onIncludeKnowledgeChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Thread Context", style = MaterialTheme.typography.headlineSmall, fontFamily = SpaceGroteskFamily)
            StudioCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Workspace: $workspaceName", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Est. tokens: ~$estimatedTokens · Knowledge nodes: $knowledgeCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (workspacePrompt.isNotBlank()) {
                        Text(
                            text = "Workspace Instructions: $workspacePrompt",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Inject Workspace Knowledge", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Include verified workspace facts & hypotheses in system context.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = includeKnowledge,
                    onCheckedChange = onIncludeKnowledgeChange,
                    modifier = Modifier.testTag("toggle_inject_knowledge")
                )
            }
            OutlinedTextField(
                value = customInstructions,
                onValueChange = onCustomInstructionsChange,
                label = { Text("Thread-Specific Instructions") },
                placeholder = { Text("e.g., Answer concisely, verify assumptions, show steps...") },
                minLines = 3,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("thread_custom_instructions_input")
            )
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Done")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UniversalVoiceCallOverlay(
    state: VoiceCallUiState,
    availableDeviceVoices: List<NaturalVoiceOption> = emptyList(),
    canDrawSystemOverlay: Boolean = true,
    onStartOrRetry: () -> Unit,
    onSwitchToUniversal: () -> Unit,
    onMinimize: () -> Unit,
    onInterruptOrSpeakTap: () -> Unit,
    onToggleMute: () -> Unit = {},
    onSelectPipeline: (VoicePipelineMode) -> Unit = {},
    onToggleFallbackRecording: (Boolean) -> Unit,
    onToggleNaturalVoice: () -> Unit = {},
    onSelectVoiceMode: (VoiceNaturalnessMode) -> Unit = {},
    onSelectPuterVoice: (String) -> Unit = {},
    onSelectDeviceVoice: (String) -> Unit = {},
    onSetVoiceTuning: (rate: Float, pitch: Float) -> Unit = { _, _ -> },
    onAuditionVoice: () -> Unit = {},
    onInstallSystemVoices: () -> Unit = {},
    onRequestSystemOverlay: () -> Unit = {},
    onEndCall: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val extendedVisuals = LocalExtendedVisuals.current || state.extendedVisuals
    val tokens = LocalAioVisualTokens.current
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var showTranscriptDrawer by remember { mutableStateOf(false) }
    var showVoiceOptionsSheet by remember { mutableStateOf(false) }
    var orbVisualStyle by remember { mutableIntStateOf(0) } // 0: Luminous Fluid (AGSL / Fallback), 1: Dot Matrix, 2: Contour 3D

    LaunchedEffect(state.isCallRunning) {
        if (state.isCallRunning) {
            while (true) {
                delay(1000L)
                elapsedSeconds++
            }
        } else {
            elapsedSeconds = 0
        }
    }

    val timerText = remember(elapsedSeconds) {
        val m = elapsedSeconds / 60
        val s = elapsedSeconds % 60
        "%02d:%02d".format(m, s)
    }

    val animatedAmp by animateFloatAsState(
        targetValue = if (state.isMuted) 0f else state.amplitude.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "vc_amp"
    )

    val infinite = rememberInfiniteTransition(label = "vc_orb_motion")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    state.isMuted -> 6800
                    state.phase == VoiceCallPhase.SPEAKING -> 1850
                    state.phase == VoiceCallPhase.LISTENING -> 2750
                    state.phase == VoiceCallPhase.THINKING || state.phase == VoiceCallPhase.CONNECTING -> 1600
                    else -> 6400
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "vc_phase"
    )
    val rippleProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vc_ripple"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state.phase == VoiceCallPhase.SPEAKING) 680 else 1700,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vc_breathe"
    )

    Dialog(
        onDismissRequest = onMinimize,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val obsidianBg = tokens.voiceBackdrop
        val surfaceLow = Color(0xFF10141C).copy(alpha = 0.86f)
        val borderColor = tokens.glowPrimary.copy(alpha = 0.28f)
        val phaseAccent = when {
            state.phase == VoiceCallPhase.ERROR -> Color(0xFFEF4444)
            state.isMuted -> Color(0xFF64748B)
            state.phase == VoiceCallPhase.SPEAKING -> tokens.highlightRim
            state.phase == VoiceCallPhase.LISTENING -> tokens.glowPrimary
            state.phase == VoiceCallPhase.THINKING || state.phase == VoiceCallPhase.CONNECTING -> tokens.glowSecondary
            else -> Color(0xFF94A3B8)
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF04060A),
                            obsidianBg,
                            tokens.orbCoreOuter.copy(alpha = 0.96f)
                        )
                    )
                )
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .testTag("live_voice_call_overlay")
        ) {
            val isWide = maxWidth >= 600.dp

            // Subtle atmospheric contour field when More Visuals enabled
            if (extendedVisuals) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                phaseAccent.copy(alpha = if (state.isMuted) 0.04f else 0.16f),
                                tokens.glowSecondary.copy(alpha = if (state.isMuted) 0.02f else 0.06f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * if (isWide) 0.30f else 0.50f, size.height * 0.36f),
                            radius = size.minDimension * 0.72f
                        )
                    )
                }
            }

            // Minimal Ref-2 Header: Minimal 2-Bar Minimize · Orbital Emblem + Title · Compact Voice Settings Pill
            val headerBar: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onMinimize()
                            }
                            .testTag("vc_minimize_button"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(start = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(20.dp)
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.90f))
                            )
                            Box(
                                modifier = Modifier
                                    .width(12.dp)
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.65f))
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    ) {
                        AioOrbitalEmblem(
                            tint = Color.White.copy(alpha = 0.88f),
                            accent = phaseAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        val titleLabel = when {
                            state.isMuted -> "MUTED"
                            state.mode == VoiceCallMode.GEMINI_LIVE -> "AIO LIVE"
                            else -> state.modelName.uppercase().take(16)
                        }
                        Text(
                            text = if (state.isCallRunning) "$titleLabel · $timerText" else titleLabel,
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 12.sp,
                            letterSpacing = 1.4.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Compact Voice Settings Pill
                    val compactEngineTag = when {
                        state.mode == VoiceCallMode.GEMINI_LIVE -> "Live"
                        state.voiceNaturalnessMode == VoiceNaturalnessMode.PUTER_NEURAL ->
                            state.puterVoicePreset.substringAfter(":").replaceFirstChar { it.uppercase() }
                        state.voiceNaturalnessMode == VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> "HD"
                        else -> "Voice"
                    }
                    Surface(
                        color = if (showVoiceOptionsSheet) tokens.glowPrimary.copy(alpha = 0.28f) else surfaceLow,
                        border = BorderStroke(
                            1.dp,
                            if (showVoiceOptionsSheet) tokens.highlightRim else Color.White.copy(alpha = 0.14f)
                        ),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showVoiceOptionsSheet = true
                            }
                            .testTag("vc_voice_engine_toggle")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = "Voice Settings",
                                tint = tokens.highlightRim,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = compactEngineTag,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.90f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Centerpiece: Luminous Fluid Smoked-Glass Orb (default) / Dot Matrix / Contour 3D
            val orbSection: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod.padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isWide) 224.dp else 256.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (state.phase == VoiceCallPhase.SPEAKING || state.phase == VoiceCallPhase.THINKING) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onInterruptOrSpeakTap()
                                } else if (state.isFallbackCaptureActive ||
                                    state.pipelineMode == VoicePipelineMode.MANUAL_HOLD ||
                                    state.liveUserPartial.contains("Tap", ignoreCase = true)
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleFallbackRecording(state.isFallbackCaptureActive)
                                }
                            }
                            .testTag("vc_center_orb"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (orbVisualStyle == 0) {
                            LuminousFluidVoiceOrb(
                                phase = phase,
                                amplitude = animatedAmp,
                                breathe = breathe,
                                rippleProgress = rippleProgress,
                                isMuted = state.isMuted,
                                isError = state.phase == VoiceCallPhase.ERROR,
                                isActiveSpeech = state.phase == VoiceCallPhase.SPEAKING || state.phase == VoiceCallPhase.LISTENING,
                                isThinking = state.phase == VoiceCallPhase.THINKING || state.phase == VoiceCallPhase.CONNECTING,
                                primaryColor = tokens.glowPrimary,
                                secondaryColor = tokens.glowSecondary,
                                highlightColor = tokens.highlightRim,
                                phaseAccent = phaseAccent,
                                extendedVisuals = extendedVisuals,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val center = Offset(cx, cy)
                                val maxRadius = size.minDimension * 0.43f *
                                    ((if (state.isMuted) 0.93f else breathe) + animatedAmp * 0.09f)

                                if (extendedVisuals && !state.isMuted) {
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                phaseAccent.copy(alpha = 0.28f),
                                                tokens.orbCoreMid.copy(alpha = 0.16f),
                                                Color.Transparent
                                            ),
                                            center = center,
                                            radius = maxRadius * 1.24f
                                        ),
                                        radius = maxRadius * 1.24f,
                                        center = center
                                    )
                                }

                                if (!state.isMuted && (state.phase == VoiceCallPhase.LISTENING || state.phase == VoiceCallPhase.SPEAKING)) {
                                    val pulseR = maxRadius * (0.94f + rippleProgress * 0.22f)
                                    drawCircle(
                                        color = phaseAccent.copy(alpha = (1f - rippleProgress) * 0.30f),
                                        radius = pulseR,
                                        center = center,
                                        style = Stroke(width = 1.2.dp.toPx())
                                    )
                                }

                                if (orbVisualStyle == 1) {
                                    // 3D Fibonacci Dot-Matrix Halftone Sphere
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                Color(0xFF1E3A8A).copy(alpha = if (state.isMuted) 0.18f else 0.34f),
                                                Color(0xFF312E81).copy(alpha = if (state.isMuted) 0.10f else 0.20f),
                                                Color.Transparent
                                            ),
                                            center = center,
                                            radius = maxRadius * 1.05f
                                        ),
                                        radius = maxRadius * 1.05f,
                                        center = center
                                    )

                                    val dotCount = 210
                                    val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
                                    val rotY = phase * 0.72f
                                    val rotX = 0.28f * sin(phase * 0.45f)
                                    val cosY = cos(rotY)
                                    val sinY = sin(rotY)
                                    val cosX = cos(rotX)
                                    val sinX = sin(rotX)
                                    val energy = when {
                                        state.isMuted -> 0.02f
                                        state.phase == VoiceCallPhase.SPEAKING -> 0.12f + animatedAmp * 0.18f
                                        state.phase == VoiceCallPhase.LISTENING -> 0.07f + animatedAmp * 0.14f
                                        state.phase == VoiceCallPhase.THINKING || state.phase == VoiceCallPhase.CONNECTING -> 0.09f
                                        else -> 0.04f
                                    }

                                    val cobalt = Color(0xFF2563EB)
                                    val cyan = Color(0xFF38BDF8)
                                    val violet = Color(0xFFA78BFA)
                                    val errColor = Color(0xFFEF4444)
                                    val mutedColor = Color(0xFF64748B)

                                    data class DotSample(val x: Float, val y: Float, val z: Float, val normX: Float, val normY: Float)
                                    val dots = ArrayList<DotSample>(dotCount)
                                    for (i in 0 until dotCount) {
                                        val y0 = 1f - (i.toFloat() / (dotCount - 1).toFloat()) * 2f
                                        val radAtY = sqrt((1f - y0 * y0).coerceAtLeast(0f))
                                        val theta = goldenAngle * i
                                        val x0 = cos(theta) * radAtY
                                        val z0 = sin(theta) * radAtY

                                        val x1 = x0 * cosY - z0 * sinY
                                        val z1 = x0 * sinY + z0 * cosY
                                        val y2 = y0 * cosX - z1 * sinX
                                        val z2 = y0 * sinX + z1 * cosX

                                        val rippleScale = 1f + energy * sin(phase * 2.1f + y0 * 4.2f + theta * 0.35f)
                                        val r = maxRadius * 0.86f * rippleScale
                                        dots.add(DotSample(cx + x1 * r, cy + y2 * r, z2, x1, y2))
                                    }
                                    dots.sortBy { it.z }

                                    for (d in dots) {
                                        val depth = ((d.z + 1f) * 0.5f).coerceIn(0f, 1f)
                                        val dotRadius = (1.35.dp.toPx() + depth * 2.15.dp.toPx()) *
                                            (1f + if (state.phase == VoiceCallPhase.SPEAKING) animatedAmp * 0.25f else 0f)
                                        val gradientMix = ((d.normX * 0.45f - d.normY * 0.45f) + 0.5f).coerceIn(0f, 1f)
                                        val baseDotColor = when {
                                            state.phase == VoiceCallPhase.ERROR -> errColor
                                            state.isMuted -> mutedColor
                                            gradientMix < 0.45f -> Color(
                                                red = cobalt.red + (cyan.red - cobalt.red) * (gradientMix / 0.45f),
                                                green = cobalt.green + (cyan.green - cobalt.green) * (gradientMix / 0.45f),
                                                blue = cobalt.blue + (cyan.blue - cobalt.blue) * (gradientMix / 0.45f)
                                            )
                                            else -> Color(
                                                red = cyan.red + (violet.red - cyan.red) * ((gradientMix - 0.45f) / 0.55f),
                                                green = cyan.green + (violet.green - cyan.green) * ((gradientMix - 0.45f) / 0.55f),
                                                blue = cyan.blue + (violet.blue - cyan.blue) * ((gradientMix - 0.45f) / 0.55f)
                                            )
                                        }
                                        val dotAlpha = (0.14f + depth * 0.84f).coerceIn(0.12f, 0.98f)
                                        drawCircle(
                                            color = baseDotColor.copy(alpha = dotAlpha),
                                            radius = dotRadius,
                                            center = Offset(d.x, d.y)
                                        )
                                    }
                                } else {
                                    // Sculptural 3D Contour Wave Orb
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                Color(0xFF1F2733).copy(alpha = if (state.isMuted) 0.55f else 0.78f),
                                                Color(0xFF0A0D14).copy(alpha = 0.92f),
                                                Color.Transparent
                                            ),
                                            center = Offset(cx - maxRadius * 0.16f, cy - maxRadius * 0.18f),
                                            radius = maxRadius * 1.02f
                                        ),
                                        radius = maxRadius * 0.92f,
                                        center = center
                                    )

                                    val ringLayers = 18
                                    val vertices = 76
                                    val motionEnergy = when {
                                        state.phase == VoiceCallPhase.ERROR -> 0.06f
                                        state.isMuted -> 0.03f
                                        state.phase == VoiceCallPhase.SPEAKING -> 0.14f + animatedAmp * 0.12f
                                        state.phase == VoiceCallPhase.LISTENING -> 0.09f + animatedAmp * 0.11f
                                        state.phase == VoiceCallPhase.THINKING || state.phase == VoiceCallPhase.CONNECTING -> 0.08f
                                        else -> 0.045f
                                    }

                                    val coolSilver = Color(0xFFDDE7EE)
                                    val slateMint = Color(0xFF93A8B3)

                                    for (layer in 0 until ringLayers) {
                                        val t = layer.toFloat() / (ringLayers - 1).toFloat()
                                        val layerBaseR = maxRadius * (0.28f + t * 0.68f)
                                        val twist = phase * (if (layer % 2 == 0) 1f else -0.82f) + t * 2.8f
                                        val offsetShiftX = cos(phase * 0.6f + t * 3.1f) * maxRadius * 0.055f * (1f - t * 0.4f)
                                        val offsetShiftY = sin(phase * 0.8f - t * 2.4f) * maxRadius * 0.045f * (1f - t * 0.4f)

                                        val path = Path()
                                        for (v in 0 until vertices) {
                                            val theta = (2.0 * PI * v / vertices).toFloat()
                                            val w1 = sin(theta * 3f + twist)
                                            val w2 = cos(theta * 5f - twist * 1.35f) * 0.55f
                                            val w3 = sin(theta * 2f + phase * 1.1f + t * 4f) * 0.45f
                                            val radialMod = 1f + motionEnergy * (0.45f + t * 0.65f) * (w1 + w2 + w3)
                                            val r = layerBaseR * radialMod
                                            val px = cx + offsetShiftX + cos(theta) * r
                                            val py = cy + offsetShiftY + sin(theta) * r * (0.94f + 0.06f * sin(twist * 0.5f))
                                            if (v == 0) path.moveTo(px, py) else path.lineTo(px, py)
                                        }
                                        path.close()

                                        val strokeColor = when {
                                            state.phase == VoiceCallPhase.ERROR -> Color(0xFFF87171).copy(alpha = 0.22f + t * 0.45f)
                                            state.isMuted -> slateMint.copy(alpha = 0.14f + t * 0.24f)
                                            layer % 3 == 0 -> coolSilver.copy(alpha = 0.18f + t * 0.48f)
                                            layer % 3 == 1 -> phaseAccent.copy(alpha = if (extendedVisuals) 0.20f + t * 0.44f else 0.14f + t * 0.28f)
                                            else -> slateMint.copy(alpha = 0.16f + t * 0.36f)
                                        }
                                        drawPath(
                                            path = path,
                                            color = strokeColor,
                                            style = Stroke(
                                                width = (0.9f + t * 0.75f).dp.toPx(),
                                                cap = StrokeCap.Round,
                                                join = StrokeJoin.Round
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        if (state.isMuted) {
                            Surface(
                                color = Color(0xFF0E131B).copy(alpha = 0.76f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                shape = CircleShape,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.MicOff,
                                        contentDescription = "Microphone Muted",
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Live Audio Waveform Bars
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.height(22.dp)
                    ) {
                        val barCount = 9
                        for (b in 0 until barCount) {
                            val centerWeight = 1f - (kotlin.math.abs(b - (barCount - 1) / 2f) / ((barCount - 1) / 2f + 0.4f))
                            val waveFactor = when {
                                state.isMuted -> 0.16f
                                state.phase == VoiceCallPhase.SPEAKING || state.phase == VoiceCallPhase.LISTENING ->
                                    (0.28f + (0.45f + animatedAmp * 0.55f) * centerWeight *
                                        (0.55f + 0.45f * sin(phase * 2.3f + b * 0.9f))).coerceIn(0.18f, 1f)
                                state.phase == VoiceCallPhase.THINKING || state.phase == VoiceCallPhase.CONNECTING ->
                                    (0.24f + 0.40f * centerWeight * (0.5f + 0.5f * sin(phase * 2.0f + b * 0.7f))).coerceIn(0.18f, 0.8f)
                                else -> 0.22f + 0.22f * centerWeight
                            }
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height((20.dp * waveFactor).coerceAtLeast(4.dp))
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(phaseAccent.copy(alpha = if (state.isMuted) 0.35f else 0.85f))
                            )
                        }
                    }

                    val phaseStatus = when {
                        state.phase == VoiceCallPhase.ERROR && !state.errorMessage.isNullOrBlank() -> state.errorMessage
                        state.isMuted -> "Microphone muted · Tap mic to resume"
                        state.phase == VoiceCallPhase.IDLE -> "Ready · ${state.activeTtsEngineDisplay}"
                        state.phase == VoiceCallPhase.CONNECTING -> "Connecting live stream..."
                        state.phase == VoiceCallPhase.LISTENING -> if (state.isFallbackCaptureActive) "Recording your turn..." else "Listening..."
                        state.phase == VoiceCallPhase.THINKING -> "Thinking..."
                        state.phase == VoiceCallPhase.SPEAKING -> "Speaking · Tap orb to interrupt"
                        else -> state.activeTtsEngineDisplay
                    }
                    Text(
                        text = phaseStatus,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = if (state.phase == VoiceCallPhase.ERROR) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.66f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = surfaceLow.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                orbVisualStyle = (orbVisualStyle + 1) % 3
                            }
                            .testTag("vc_orb_style_toggle")
                    ) {
                        Text(
                            text = when (orbVisualStyle) {
                                0 -> "Orb: Luminous Fluid"
                                1 -> "Orb: Dot Matrix"
                                else -> "Orb: Contour 3D"
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.76f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Editorial Progressive-Fade Live Transcript
            val editorialFadeTranscript: @Composable (Modifier, String) -> Unit = { mod, captionText ->
                Box(
                    modifier = mod
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showTranscriptDrawer = true
                        }
                        .padding(horizontal = 28.dp, vertical = 8.dp)
                        .testTag("vc_live_caption_pill")
                ) {
                    Text(
                        text = captionText,
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 23.sp,
                        lineHeight = 31.sp,
                        letterSpacing = (-0.3).sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.94f),
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.0f to Color.Black,
                                        0.38f to Color.Black,
                                        0.72f to Color(0x88000000),
                                        1.0f to Color(0x18000000)
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                    )
                }
            }

            val transcriptPanel: @Composable (Modifier) -> Unit = { mod ->
                Surface(
                    color = surfaceLow.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, borderColor),
                    modifier = mod.testTag("vc_transcript_drawer")
                ) {
                    val transcriptScroll = rememberLazyListState()
                    LaunchedEffect(state.transcriptTurns.size, state.liveUserPartial, state.currentReplyPartial) {
                        val total = state.transcriptTurns.size
                        if (total > 0) transcriptScroll.animateScrollToItem(total - 1)
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LIVE TRANSCRIPT",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = tokens.highlightRim
                            )
                            Text(
                                text = "${state.transcriptTurns.size} turns",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.56f)
                            )
                        }

                        if (state.transcriptTurns.isEmpty() && state.liveUserPartial.isBlank() && state.currentReplyPartial.isBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Speech turns appear here in real time.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.65f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            LazyColumn(
                                state = transcriptScroll,
                                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.transcriptTurns, key = { it.id }) { turn ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = if (turn.isUser) "YOU" else state.modelName.uppercase(),
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                color = if (turn.isUser) Color(0xFF94A3B8) else tokens.highlightRim
                                            )
                                            Text(
                                                text = turn.text,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.92f)
                                            )
                                        }
                                        IconButton(
                                            onClick = { clipboard.setText(AnnotatedString(turn.text)) },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("vc_copy_turn_${turn.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ContentCopy,
                                                contentDescription = "Copy transcript turn",
                                                tint = Color.White.copy(alpha = 0.65f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                                if (state.liveUserPartial.isNotBlank()) {
                                    item(key = "partial_user") {
                                        Text(
                                            text = "YOU: ${state.liveUserPartial}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.highlightRim
                                        )
                                    }
                                }
                                if (state.currentReplyPartial.isNotBlank()) {
                                    item(key = "partial_reply") {
                                        Text(
                                            text = "${state.modelName}: ${state.currentReplyPartial}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.82f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Minimal Ref-2 Bottom Dock: Transcript · Luminous Mic/Mute · End Call
            val bottomDock: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.phase == VoiceCallPhase.IDLE || state.phase == VoiceCallPhase.ERROR) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStartOrRetry()
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 420.dp)
                                .height(54.dp)
                                .testTag("start_live_voice_confirm")
                        ) {
                            Icon(Icons.Outlined.Mic, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (state.phase == VoiceCallPhase.ERROR) "Retry Voice Call" else "Start Voice Call",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showVoiceOptionsSheet = true },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, borderColor),
                                modifier = Modifier.testTag("vc_setup_voice_upfront_btn")
                            ) {
                                Text("Voice Setup", color = Color.White)
                            }
                            if (state.phase == VoiceCallPhase.ERROR && state.mode == VoiceCallMode.GEMINI_LIVE) {
                                OutlinedButton(
                                    onClick = onSwitchToUniversal,
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, borderColor)
                                ) {
                                    Text("Continuous Mic", color = Color.White)
                                }
                            }
                            TextButton(
                                onClick = onEndCall,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Close", color = Color.White.copy(alpha = 0.78f))
                            }
                        }
                    } else {
                        val showActionPill = state.phase == VoiceCallPhase.SPEAKING ||
                            state.phase == VoiceCallPhase.THINKING ||
                            state.pipelineMode == VoicePipelineMode.MANUAL_HOLD
                        if (showActionPill) {
                            Surface(
                                color = Color(0xFF141923).copy(alpha = 0.88f),
                                border = BorderStroke(1.dp, tokens.highlightRim.copy(alpha = 0.36f)),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (state.pipelineMode == VoicePipelineMode.MANUAL_HOLD) {
                                            onToggleFallbackRecording(state.isFallbackCaptureActive)
                                        } else {
                                            onInterruptOrSpeakTap()
                                        }
                                    }
                                    .testTag("vc_interrupt_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Icon(
                                        imageVector = if (state.phase == VoiceCallPhase.SPEAKING) Icons.Outlined.Stop else Icons.Outlined.GraphicEq,
                                        contentDescription = "Interrupt or Speak",
                                        tint = tokens.highlightRim,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = when {
                                            state.phase == VoiceCallPhase.SPEAKING -> "Tap to Interrupt"
                                            state.isFallbackCaptureActive -> "Tap to Send Turn"
                                            state.pipelineMode == VoicePipelineMode.MANUAL_HOLD -> "Tap to Speak"
                                            else -> "Interrupt"
                                        },
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = Color.White.copy(alpha = 0.88f)
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (showTranscriptDrawer) tokens.glowPrimary.copy(alpha = 0.28f) else surfaceLow,
                                border = BorderStroke(
                                    1.dp,
                                    if (showTranscriptDrawer) tokens.highlightRim else Color.White.copy(alpha = 0.14f)
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showTranscriptDrawer = !showTranscriptDrawer
                                    }
                                    .testTag("vc_transcript_toggle_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.ChatBubbleOutline,
                                        contentDescription = "Toggle Live Transcript",
                                        tint = Color.White.copy(alpha = 0.90f),
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }

                            Surface(
                                color = if (state.isMuted) Color(0xFF1E293B) else Color(0xFF333B48).copy(alpha = 0.92f),
                                border = BorderStroke(
                                    1.6.dp,
                                    if (state.isMuted) Color(0xFFF87171).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.42f)
                                ),
                                shape = CircleShape,
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleMute()
                                    }
                                    .testTag("vc_mute_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (state.isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                                        contentDescription = if (state.isMuted) "Unmute Microphone" else "Mute Microphone",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }

                            Surface(
                                color = Color(0xFF1D1114),
                                border = BorderStroke(1.2.dp, Color(0xFFEF4444).copy(alpha = 0.65f)),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onEndCall()
                                    }
                                    .testTag("stop_live_voice_confirm")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.CallEnd,
                                        contentDescription = "End Call",
                                        tint = Color(0xFFF87171),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val liveCaptionText = when {
                state.liveUserPartial.isNotBlank() -> state.liveUserPartial
                state.currentReplyPartial.isNotBlank() -> state.currentReplyPartial
                state.transcriptTurns.isNotEmpty() -> state.transcriptTurns.last().text
                state.isCallRunning -> "Speak naturally whenever you are ready — your words appear here."
                else -> "Start a natural voice conversation with ${state.modelName}."
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        headerBar()
                        orbSection(Modifier.weight(1f).padding(vertical = 8.dp))
                        bottomDock(Modifier)
                    }
                    transcriptPanel(
                        Modifier
                            .weight(0.95f)
                            .fillMaxHeight()
                            .padding(top = 16.dp, end = 18.dp, bottom = 18.dp)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    headerBar()

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            orbSection(Modifier)

                            AnimatedVisibility(
                                visible = !showTranscriptDrawer,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                editorialFadeTranscript(Modifier, liveCaptionText)
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showTranscriptDrawer,
                            enter = fadeIn() + expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                            exit = fadeOut() + shrinkVertically(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            transcriptPanel(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 140.dp, max = 260.dp)
                            )
                        }
                    }

                    bottomDock(Modifier)
                }
            }
        }
    }

    if (showVoiceOptionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showVoiceOptionsSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Voice Setup & Audition", style = MaterialTheme.typography.headlineSmall, fontFamily = SpaceGroteskFamily)
                            Text(
                                text = "Choose free neural cloud voices or HD device speech and preview immediately.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = onAuditionVoice,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("vc_play_sample_btn")
                        ) {
                            AioStudioIcon(
                                kind = StudioIconKind.AUDITION_SPEAKER,
                                tint = MaterialTheme.colorScheme.primary,
                                accent = tokens.highlightRim,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Play Sample")
                        }
                    }
                }

                // Voice Output Engine
                if (state.mode != VoiceCallMode.GEMINI_LIVE) {
                    item {
                        StudioCard(highlighted = true) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Voice Engine", style = MaterialTheme.typography.titleSmall)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    VoiceNaturalnessMode.entries.forEach { engineMode ->
                                        FilterChip(
                                            selected = state.voiceNaturalnessMode == engineMode,
                                            onClick = { onSelectVoiceMode(engineMode) },
                                            label = { Text(engineMode.label, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("vc_tts_engine_${engineMode.name.lowercase()}")
                                        )
                                    }
                                }

                                if (state.voiceNaturalnessMode == VoiceNaturalnessMode.PUTER_NEURAL) {
                                    Text("Optional Cloud Neural Voices (Puter)", style = MaterialTheme.typography.labelMedium, color = tokens.highlightRim)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(
                                            "openai:nova" to "Nova (Warm)",
                                            "openai:alloy" to "Alloy (Balanced)",
                                            "openai:coral" to "Coral (Crisp)",
                                            "openai:onyx" to "Onyx (Deep)",
                                            "aws-polly:Joanna" to "Polly Joanna",
                                            "aws-polly:Matthew" to "Polly Matthew"
                                        ).forEach { (presetKey, label) ->
                                            FilterChip(
                                                selected = state.puterVoicePreset == presetKey,
                                                onClick = { onSelectPuterVoice(presetKey) },
                                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                                modifier = Modifier.testTag("vc_puter_voice_${presetKey.replace(':', '_')}")
                                            )
                                        }
                                    }
                                }

                                if (state.voiceNaturalnessMode == VoiceNaturalnessMode.AUTO_NEURAL_DEVICE) {
                                    if (availableDeviceVoices.isNotEmpty()) {
                                        Text("Ranked HD System Voices", style = MaterialTheme.typography.labelMedium, color = tokens.highlightRim)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            availableDeviceVoices.forEach { opt ->
                                                FilterChip(
                                                    selected = state.activeVoiceLabel.contains(opt.label, ignoreCase = true),
                                                    onClick = { onSelectDeviceVoice(opt.name) },
                                                    label = { Text(opt.label, style = MaterialTheme.typography.labelSmall) }
                                                )
                                            }
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onInstallSystemVoices,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.testTag("vc_install_hd_voices_btn")
                                    ) {
                                        Text("Install Free HD System Voices")
                                    }
                                }

                                // Speed & Pitch Tuning
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Speed ${"%.2fx".format(state.voiceSpeechRate)} · Pitch ${"%.2fx".format(state.voicePitch)}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = state.voiceSpeechRate,
                                        onValueChange = { r -> onSetVoiceTuning(r, state.voicePitch) },
                                        valueRange = 0.75f..1.35f
                                    )
                                    Slider(
                                        value = state.voicePitch,
                                        onValueChange = { p -> onSetVoiceTuning(state.voiceSpeechRate, p) },
                                        valueRange = 0.85f..1.20f
                                    )
                                }
                            }
                        }
                    }
                }

                // Call Pipeline Mode
                item {
                    Text("Call Pipeline", style = MaterialTheme.typography.titleSmall)
                }
                items(VoicePipelineMode.entries.toList()) { pipeline ->
                    val selected = state.pipelineMode == pipeline
                    StudioCard(
                        highlighted = selected,
                        onClick = {
                            onSelectPipeline(pipeline)
                            showVoiceOptionsSheet = false
                        },
                        modifier = Modifier.testTag("vc_pipeline_${pipeline.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(pipeline.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    pipeline.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(Icons.Outlined.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }

                if (!canDrawSystemOverlay) {
                    item {
                        StudioCard(onClick = onRequestSystemOverlay) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AioStudioIcon(
                                    kind = StudioIconKind.OVERLAY_ORB,
                                    tint = MaterialTheme.colorScheme.primary,
                                    accent = tokens.highlightRim,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Enable System Floating Orb", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Allow AIO Mobile to keep the interactive call orb above other apps.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
fun MultiComparePickerDialog(
    catalog: List<CatalogModel>,
    initialSelected: List<CatalogModel>,
    onConfirmRun: (List<CatalogModel>) -> Unit,
    onDismiss: () -> Unit
) {
    var chosenIds by remember { mutableStateOf(initialSelected.map { "${it.providerId.id}:${it.id}" }.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick up to 3 Models to Compare") },
        text = {
            LazyColumn(
                modifier = Modifier.height(300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(catalog, key = { "${it.providerId.id}:${it.id}" }) { model ->
                    val key = "${model.providerId.id}:${model.id}"
                    val selected = key in chosenIds
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(14.dp),
                        border = if (selected) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                chosenIds = if (selected) {
                                    chosenIds - key
                                } else if (chosenIds.size < 3) {
                                    chosenIds + key
                                } else chosenIds
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(model.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${model.providerId.displayName} · ${model.pricingSummary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val models = catalog.filter { "${it.providerId.id}:${it.id}" in chosenIds }
                    onConfirmRun(models)
                },
                enabled = chosenIds.isNotEmpty(),
                modifier = Modifier.testTag("confirm_multi_compare_models")
            ) {
                Text("Select (${chosenIds.size}/3)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private const val FLUID_ORB_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uAmplitude;
uniform half4 uPrimary;
uniform half4 uSecondary;
uniform half4 uHighlight;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash(i + vec2(0.0, 0.0)), hash(i + vec2(1.0, 0.0)), u.x),
        mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * 2.04 + vec2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

half4 main(float2 fragCoord) {
    vec2 uv = (fragCoord - 0.5 * uResolution) / min(uResolution.x, uResolution.y) * 2.0;
    float dist = length(uv);

    const float sphereR = 0.84;

    // Soft outer volumetric water ripple halo
    float outerHalo = exp(-pow(max(dist - sphereR * 0.75, 0.0) * 2.8, 2.0)) * (0.60 + uAmplitude * 0.45);
    if (dist > sphereR) {
        float ang = atan(uv.y, uv.x);
        half3 haloCol = mix(uPrimary.rgb, uSecondary.rgb, 0.5 + 0.5 * sin(ang + uTime * 1.2));
        return half4(haloCol * outerHalo, outerHalo * 0.82);
    }

    // Perfect 3D spherical normal + flowing water wave coordinates
    float z = sqrt(max(0.0, 1.0 - pow(dist / sphereR, 2.0)));
    vec2 q = uv * (1.30 + uAmplitude * 0.35);
    
    // Blue animated water flowing wave math (smooth sine/cosine advection)
    float waterWave = sin(q.x * 3.5 + uTime * 1.8) * cos(q.y * 3.5 - uTime * 1.4);
    float f1 = fbm(q + vec2(uTime * 0.40 + waterWave * 0.25, -uTime * 0.30));
    float f2 = fbm(q * 1.60 - vec2(uTime * 0.30, uTime * 0.45) + f1 * 1.20 + waterWave * 0.18);

    // Deep water obsidian core with electric blue and cyan water caustics
    half3 baseDark = half3(0.015, 0.03, 0.08);
    half3 col = baseDark;
    col += uPrimary.rgb * half(smoothstep(0.20, 0.90, f1 + waterWave * 0.15) * (0.85 + uAmplitude * 0.70));
    col += uSecondary.rgb * half(smoothstep(0.30, 0.95, f2) * 0.75);
    col += half3(0.20, 0.65, 1.0) * half(pow(max(0.0, f1 * f2 * 2.5), 2.0) * 0.55);

    // Fresnel rim lighting + upper-left specular water reflection
    float fresnel = pow(1.0 - z, 2.5);
    col += mix(uHighlight.rgb, uPrimary.rgb, 0.45) * half(fresnel * (1.1 + uAmplitude * 0.60));
    float spec = pow(max(0.0, dot(normalize(vec3(uv, z)), normalize(vec3(-0.40, -0.45, 0.80)))), 18.0);
    col += half3(0.85, 0.95, 1.0) * half(spec * 0.75);

    float alpha = smoothstep(sphereR, sphereR - 0.025, dist);
    return half4(col * alpha, alpha);
}
"""

@Composable
private fun LuminousFluidVoiceOrb(
    phase: Float,
    amplitude: Float,
    breathe: Float,
    rippleProgress: Float,
    isMuted: Boolean,
    isError: Boolean,
    isActiveSpeech: Boolean,
    isThinking: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    highlightColor: Color,
    phaseAccent: Color,
    extendedVisuals: Boolean,
    modifier: Modifier = Modifier
) {
    val activePrimary = when {
        isError -> Color(0xFFEF4444)
        isMuted -> Color(0xFF475569)
        else -> primaryColor
    }
    val activeSecondary = when {
        isError -> Color(0xFFF97316)
        isMuted -> Color(0xFF334155)
        else -> secondaryColor
    }
    val activeHighlight = when {
        isError -> Color(0xFFFCA5A5)
        isMuted -> Color(0xFF94A3B8)
        else -> highlightColor
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && extendedVisuals) {
            LuminousFluidShaderCanvas(
                phase = phase,
                amplitude = if (isMuted) 0.04f else amplitude,
                primaryColor = activePrimary,
                secondaryColor = activeSecondary,
                highlightColor = activeHighlight,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Smooth multi-layered volumetric smoked-glass fluid fallback for API 24-32
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val center = Offset(cx, cy)
                val baseR = size.minDimension * 0.41f * ((if (isMuted) 0.92f else breathe) + amplitude * 0.08f)

                if (extendedVisuals && !isMuted) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                phaseAccent.copy(alpha = 0.34f),
                                activeSecondary.copy(alpha = 0.16f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = baseR * 1.32f
                        ),
                        radius = baseR * 1.32f,
                        center = center
                    )
                }

                // Smoked-glass obsidian sphere core
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            lerp(Color(0xFF17223B), activePrimary, 0.25f).copy(alpha = 0.92f),
                            Color(0xFF070B15).copy(alpha = 0.96f),
                            Color(0xFF020409)
                        ),
                        center = Offset(cx - baseR * 0.22f, cy - baseR * 0.22f),
                        radius = baseR * 1.15f
                    ),
                    radius = baseR,
                    center = center
                )

                // Drifting internal volumetric plasma lobes
                val energy = if (isMuted) 0.12f else if (isActiveSpeech) 0.55f + amplitude * 0.45f else if (isThinking) 0.45f else 0.28f
                val lobe1Center = Offset(
                    cx + cos(phase * 0.95f) * baseR * 0.26f,
                    cy + sin(phase * 0.85f) * baseR * 0.24f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activePrimary.copy(alpha = (0.48f * energy).coerceIn(0.10f, 0.72f)),
                            Color.Transparent
                        ),
                        center = lobe1Center,
                        radius = baseR * 0.85f
                    ),
                    radius = baseR * 0.85f,
                    center = lobe1Center,
                    blendMode = BlendMode.Screen
                )

                val lobe2Center = Offset(
                    cx - sin(phase * 0.75f) * baseR * 0.28f,
                    cy + cos(phase * 1.10f) * baseR * 0.22f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeSecondary.copy(alpha = (0.44f * energy).coerceIn(0.08f, 0.65f)),
                            Color.Transparent
                        ),
                        center = lobe2Center,
                        radius = baseR * 0.80f
                    ),
                    radius = baseR * 0.80f,
                    center = lobe2Center,
                    blendMode = BlendMode.Screen
                )

                // Luminous top-left glass caustic highlight + Fresnel rim
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeHighlight.copy(alpha = if (isMuted) 0.18f else 0.54f),
                            Color.Transparent
                        ),
                        center = Offset(cx - baseR * 0.34f, cy - baseR * 0.36f),
                        radius = baseR * 0.58f
                    ),
                    radius = baseR * 0.58f,
                    center = Offset(cx - baseR * 0.34f, cy - baseR * 0.36f)
                )

                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            activeHighlight.copy(alpha = 0.75f),
                            activePrimary.copy(alpha = 0.45f),
                            activeSecondary.copy(alpha = 0.62f),
                            activeHighlight.copy(alpha = 0.75f)
                        ),
                        center = center
                    ),
                    radius = baseR,
                    center = center,
                    style = Stroke(width = 1.8.dp.toPx())
                )
            }
        }

        if (!isMuted && isActiveSpeech) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxR = size.minDimension * 0.43f * (0.96f + rippleProgress * 0.24f)
                drawCircle(
                    color = phaseAccent.copy(alpha = (1f - rippleProgress) * 0.34f),
                    radius = maxR,
                    center = center,
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LuminousFluidShaderCanvas(
    phase: Float,
    amplitude: Float,
    primaryColor: Color,
    secondaryColor: Color,
    highlightColor: Color,
    modifier: Modifier = Modifier
) {
    val shader = remember { RuntimeShader(FLUID_ORB_AGSL) }
    Canvas(modifier = modifier) {
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uTime", phase)
        shader.setFloatUniform("uAmplitude", amplitude)
        shader.setFloatUniform("uPrimary", primaryColor.red, primaryColor.green, primaryColor.blue, 1f)
        shader.setFloatUniform("uSecondary", secondaryColor.red, secondaryColor.green, secondaryColor.blue, 1f)
        shader.setFloatUniform("uHighlight", highlightColor.red, highlightColor.green, highlightColor.blue, 1f)
        drawRect(brush = ShaderBrush(shader))
    }
}
