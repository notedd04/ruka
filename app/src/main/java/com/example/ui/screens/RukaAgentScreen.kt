package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.AiProviderKeyEntity
import com.example.data.local.BotProfileEntity
import com.example.data.local.DiscordContextEventEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.RukaMemoryEntity
import com.example.data.local.ServerSnapshotEntity
import com.example.data.network.ChannelCoverageStatus
import com.example.data.network.DiscordAwarenessDiagnosticsPolicy
import com.example.data.network.MessageContentIntentStatus
import com.example.domain.model.ActionExecutionStep
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.BuiltInRukaBlueprints
import com.example.domain.model.BuiltInRukaQuickPrompts
import com.example.domain.model.DiscordChannelInfo
import com.example.domain.model.DiscordRoleInfo
import com.example.domain.model.ModelPriceTier
import com.example.domain.model.ReasoningEffort
import com.example.domain.model.RukaAgentMessage
import com.example.ui.AwarenessDiagnosticsState
import com.example.ui.RukaAgentUiState
import com.example.ui.components.ModelSelectorSheet
import com.example.ui.components.RukaField
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDiscordMarkdown
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordSurfaceElevated
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RukaAgentScreen(
    agentState: RukaAgentUiState,
    messages: List<RukaAgentMessage>,
    awarenessEvents: List<DiscordContextEventEntity>,
    bots: List<BotProfileEntity>,
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    memories: List<RukaMemoryEntity>,
    snapshots: List<ServerSnapshotEntity>,
    liveChannels: List<DiscordChannelInfo>,
    liveRoles: List<DiscordRoleInfo>,
    liveModelsByProvider: Map<String, List<AiModelOption>>,
    onSelectBot: (Long) -> Unit,
    onSelectKey: (Long) -> Unit,
    onSelectModel: (String) -> Unit,
    onFetchModelsForKey: (Long, (List<AiModelOption>, String?) -> Unit) -> Unit,
    onSelectPersona: (Long) -> Unit,
    onToggleAutoExecute: (Boolean) -> Unit,
    onSetReasoningEffort: (ReasoningEffort) -> Unit,
    onSendCommand: (String) -> Unit,
    onExecutePlannedActions: (Long) -> Unit = {},
    onClearChat: () -> Unit,
    onSaveMemory: (String, String, String) -> Unit,
    onToggleMemoryPin: (RukaMemoryEntity) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onRefreshServerMap: () -> Unit,
    onCaptureSnapshot: () -> Unit,
    onRestoreSnapshot: (ServerSnapshotEntity) -> Unit,
    onDeleteSnapshot: (Long) -> Unit,
    onGoToBots: () -> Unit,
    onGoToVault: () -> Unit,
    onStopGeneration: () -> Unit = {},
    onRegenerateLast: () -> Unit = {},
    onContinueInterrupted: (Long) -> Unit = {},
    onUseImageInStudio: (String) -> Unit = {},
    awarenessDiagnostics: AwarenessDiagnosticsState = AwarenessDiagnosticsState(),
    isGatewayOnline: Boolean = false,
    onRunAwarenessCheck: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var inputText by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }
    var chatSearch by remember { mutableStateOf("") }
    var showConfigSheet by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var showAwarenessSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }

    val activeBot = bots.firstOrNull { it.id == agentState.selectedBotId } ?: bots.firstOrNull()
    val activeKey = providerKeys.firstOrNull { it.id == (agentState.selectedKeyId ?: activeBot?.assignedProviderKeyId) }
        ?: providerKeys.firstOrNull()
    val activeProvider = activeKey?.let { runCatching { AiProviderType.valueOf(it.providerType) }.getOrNull() }
        ?: AiProviderType.OPENROUTER
    val activeModelId = agentState.selectedModelOverride.ifBlank {
        if (agentState.selectedKeyId == null || agentState.selectedKeyId == activeBot?.assignedProviderKeyId) {
            activeBot?.assignedModelId?.ifBlank { activeKey?.defaultModel.orEmpty() }.orEmpty()
        } else {
            activeKey?.defaultModel.orEmpty()
        }
    }
    val activePersona = personas.firstOrNull { it.id == agentState.selectedPersonaId } ?: personas.firstOrNull()

    val activeModelMeta = liveModelsByProvider[activeProvider.name]
        .orEmpty()
        .firstOrNull { it.id.equals(activeModelId, ignoreCase = true) }

    val listState = rememberLazyListState()
    val hasUserChat = messages.any { it.isUser }
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)

    LaunchedEffect(messages.size, agentState.liveSteps.size, agentState.liveReasoningText.length, agentState.liveAnswerPreview.length, imeBottomPx > 0) {
        val total = messages.size + if (agentState.isWorking) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        // Slim context pill + Blueprints/Memory + Tune
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .weight(1f)
                    .clickable { showConfigSheet = true }
                    .testTag("agent_context_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (activeBot != null && activeKey != null) DiscordOnline else DiscordBlurple
                            )
                    )
                    Text(
                        text = buildString {
                            append(activeBot?.name ?: "No Bot")
                            if (!activeBot?.watchedGuildName.isNullOrBlank()) {
                                append(" • ${activeBot?.watchedGuildName}")
                            }
                            append(" • ")
                            append(activeKey?.label ?: "No AI Key")
                            if (activeModelId.isNotBlank()) {
                                append(" • ${activeModelId.substringAfterLast('/')}")
                            }
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = DiscordTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                color = if (agentState.reasoningEffort == ReasoningEffort.OFF) DiscordSurface else DiscordCyan.copy(alpha = 0.16f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .clickable {
                        val entries = ReasoningEffort.entries
                        val next = entries[(entries.indexOf(agentState.reasoningEffort) + 1) % entries.size]
                        onSetReasoningEffort(next)
                    }
                    .testTag("agent_reasoning_cycle_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = "Cycle reasoning effort",
                        tint = if (agentState.reasoningEffort == ReasoningEffort.OFF) DiscordTextMuted else DiscordCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = agentState.reasoningEffort.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (agentState.reasoningEffort == ReasoningEffort.OFF) DiscordTextMuted else DiscordCyan
                    )
                }
            }

            IconButton(
                onClick = {
                    if (activeBot != null && activeBot.watchedGuildId.isNotBlank() && liveChannels.isEmpty()) {
                        onRefreshServerMap()
                    }
                    showToolsSheet = true
                },
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(DiscordSurface)
                    .testTag("agent_tools_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = "Blueprints, Memory & Server Map",
                    tint = DiscordCyan,
                    modifier = Modifier.size(19.dp)
                )
            }

            if (messages.isNotEmpty()) {
                IconButton(
                    onClick = {
                        showSearchBar = !showSearchBar
                        if (!showSearchBar) chatSearch = ""
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (showSearchBar) DiscordBlurple.copy(alpha = 0.25f) else DiscordSurface)
                        .testTag("agent_search_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search chat",
                        tint = if (showSearchBar) DiscordCyan else DiscordTextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = {
                        val transcript = messages.joinToString("\n\n") { m ->
                            val who = if (m.isUser) "You" else "Ruka"
                            "[$who] ${m.text}"
                        }
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Ruka Chat Export")
                            putExtra(Intent.EXTRA_TEXT, transcript)
                        }
                        context.startActivity(Intent.createChooser(share, "Export Ruka Chat"))
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DiscordSurface)
                        .testTag("agent_export_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Export chat",
                        tint = DiscordTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            IconButton(
                onClick = { showConfigSheet = true },
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(DiscordSurface)
                    .testTag("agent_tune_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Configure Ruka target & mode",
                    tint = DiscordTextSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        if (activeBot?.watchedGuildId?.isNotBlank() == true) {
            val report = awarenessDiagnostics.coverageReport
            val hasWarning = report?.intentStatus == MessageContentIntentStatus.LIKELY_DISABLED ||
                (report?.unreadableChannelCount ?: 0) > 0
            val pillAccent = if (hasWarning) DiscordDanger else DiscordCyan
            val visibleChannels = remember(awarenessEvents, liveChannels) {
                awarenessEvents.mapNotNull { event ->
                    liveChannels.firstOrNull { it.id == event.channelId }?.name
                        ?: event.channelName.takeIf { it.isNotBlank() }
                }.distinct().take(3)
            }
            Surface(
                color = DiscordSurface.copy(alpha = 0.78f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
                    .clickable { showAwarenessSheet = true }
                    .testTag("agent_awareness_open")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = "Server awareness summary",
                        tint = pillAccent,
                        modifier = Modifier.size(17.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "RUKA'S SERVER AWARENESS",
                                style = MaterialTheme.typography.labelSmall,
                                color = pillAccent
                            )
                            if (report != null) {
                                StatusPill(
                                    label = if (report.intentStatus == MessageContentIntentStatus.LIKELY_DISABLED) {
                                        "INTENT OFF?"
                                    } else {
                                        "${report.coveragePercent}% COV"
                                    },
                                    color = pillAccent
                                )
                            }
                        }
                        Text(
                            text = when {
                                report != null && report.intentStatus == MessageContentIntentStatus.LIKELY_DISABLED ->
                                    "Message Content Intent may be disabled · tap to diagnose"
                                report != null && report.unreadableChannelCount > 0 ->
                                    "${report.unreadableChannelCount} blocked channel(s) · ${awarenessEvents.size} events"
                                awarenessEvents.isEmpty() ->
                                    if (isGatewayOnline) "Gateway live · tap to run channel coverage check" else "Gateway offline · tap for coverage & setup checks"
                                else -> buildString {
                                    append("${awarenessEvents.size} recent events")
                                    if (visibleChannels.isNotEmpty()) append(" · ${visibleChannels.joinToString { "#$it" }}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscordTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = "Inspect awareness",
                        tint = DiscordTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (showSearchBar) {
            RukaField(
                value = chatSearch,
                onValueChange = { chatSearch = it },
                label = "",
                placeholder = "Filter chat messages...",
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiscordTextMuted, modifier = Modifier.size(18.dp)) },
                trailingIcon = if (chatSearch.isNotBlank()) {
                    {
                        IconButton(onClick = { chatSearch = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = DiscordTextMuted)
                        }
                    }
                } else null,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        val displayedMessages = remember(messages, chatSearch, agentState.isWorking, agentState.activeDraftId) {
            val q = chatSearch.trim()
            messages.filter { msg ->
                val hiddenActiveDraft = agentState.isWorking && agentState.activeDraftId != null && msg.id == agentState.activeDraftId
                !hiddenActiveDraft && (
                    q.isBlank() ||
                        msg.text.contains(q, ignoreCase = true) ||
                        msg.steps.any { s -> s.summary.contains(q, ignoreCase = true) }
                    )
            }
        }

        val lastAssistantId = remember(displayedMessages) {
            displayedMessages.lastOrNull { !it.isUser }?.id
        }

        // Chat Canvas
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!hasUserChat && chatSearch.isBlank()) {
                item {
                    RukaWelcomeHero(
                        activeBot = activeBot,
                        activeKey = activeKey,
                        personaName = activePersona?.name ?: "Ruka Core",
                        onGoToBots = onGoToBots,
                        onGoToVault = onGoToVault,
                        onOpenBlueprints = { showToolsSheet = true },
                        onPickPrompt = { onSendCommand(it) }
                    )
                }
            }

            items(displayedMessages, key = { it.id }) { msg ->
                AgentMessageBubble(
                    msg = msg,
                    isWorking = agentState.isWorking,
                    isLastAssistant = !msg.isUser && msg.id == lastAssistantId,
                    onRerunPrompt = { promptText -> onSendCommand(promptText) },
                    onRegenerate = onRegenerateLast,
                    onContinue = { onContinueInterrupted(msg.id) },
                    onUseImageInStudio = onUseImageInStudio,
                    onExecutePlan = { onExecutePlannedActions(msg.id) }
                )
            }

            if (agentState.isWorking) {
                item {
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = DiscordBlurple,
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = when {
                                        agentState.liveSteps.isNotEmpty() -> "Running on Discord (${agentState.liveSteps.size} done)..."
                                        agentState.liveReasoningText.isNotBlank() -> "Reasoning in real time..."
                                        else -> agentState.liveProgressLabel.ifBlank { "Ruka is thinking..." }
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = DiscordTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onStopGeneration,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("agent_stop_button")
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, tint = DiscordDanger, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stop", color = DiscordDanger)
                                }
                            }
                            if (agentState.liveAnswerPreview.isNotBlank()) {
                                LiveStreamText(
                                    text = agentState.liveAnswerPreview,
                                    color = DiscordTextPrimary,
                                    textStyle = MaterialTheme.typography.bodyMedium,
                                    maxHeight = 210.dp
                                )
                            }
                            if (agentState.liveReasoningText.isNotBlank()) {
                                Surface(
                                    color = DiscordRail,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    LiveStreamText(
                                        text = agentState.liveReasoningText,
                                        color = DiscordCyan,
                                        textStyle = MaterialTheme.typography.bodySmall,
                                        maxHeight = 170.dp,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            agentState.liveSteps.takeLast(5).forEach { step ->
                                StepRow(step)
                            }
                        }
                    }
                }
            }
        }

        // Quick-Action Command Ribbon + #channel / @role chips above composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BuiltInRukaQuickPrompts.forEach { preset ->
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.clickable {
                        inputText = preset.prompt
                    }
                ) {
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = DiscordCyan,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }
            }
            liveChannels.filter { it.type == 0 || it.type == 5 }.take(6).forEach { ch ->
                Surface(
                    color = DiscordBlurple.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.clickable {
                        inputText = "${inputText.trimEnd()} #${ch.name}".trimStart() + " "
                    }
                ) {
                    Text(
                        text = "#${ch.name}",
                        style = MaterialTheme.typography.labelMedium,
                        color = DiscordTextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            liveRoles.filter { it.name != "@everyone" }.take(5).forEach { role ->
                Surface(
                    color = DiscordRail,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.clickable {
                        inputText = "${inputText.trimEnd()} @${role.name}".trimStart() + " "
                    }
                ) {
                    Text(
                        text = "@${role.name}",
                        style = MaterialTheme.typography.labelMedium,
                        color = DiscordTextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Discord-style floating pill composer
        Surface(
            color = DiscordRail,
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = "Ask Ruka anything...",
                            color = DiscordTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    maxLines = 4,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = DiscordTextPrimary,
                        unfocusedTextColor = DiscordTextPrimary,
                        cursorColor = DiscordBlurple
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("agent_prompt_input")
                )
                Spacer(Modifier.width(6.dp))
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank()) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSendCommand(inputText)
                            inputText = ""
                        }
                    },
                    enabled = !agentState.isWorking && inputText.isNotBlank(),
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (inputText.isNotBlank()) DiscordBlurple else DiscordSurface)
                        .testTag("agent_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send to Ruka",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    if (showConfigSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showConfigSheet = false },
            sheetState = sheetState,
            containerColor = DiscordSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Ruka Session Setup", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)

                Text("Target Discord Bot", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                if (bots.isEmpty()) {
                    OutlinedButton(onClick = {
                        showConfigSheet = false
                        onGoToBots()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add a Discord Bot First")
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        bots.forEach { b ->
                            val selected = activeBot?.id == b.id
                            Surface(
                                color = if (selected) DiscordBlurple.copy(alpha = 0.22f) else DiscordRail,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectBot(b.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(b.name, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                                        Text(
                                            b.watchedGuildName.ifBlank { "No server selected yet" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DiscordTextMuted
                                        )
                                    }
                                    if (selected) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DiscordBlurple)
                                    }
                                }
                            }
                        }
                    }
                }

                Text("AI Provider Key", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                if (providerKeys.isEmpty()) {
                    OutlinedButton(onClick = {
                        showConfigSheet = false
                        onGoToVault()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text("Add API Key in Vault")
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        providerKeys.forEach { k ->
                            FilterChip(
                                selected = activeKey?.id == k.id,
                                onClick = { onSelectKey(k.id) },
                                label = { Text("${k.label} (${k.providerType})", maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DiscordBlurple,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    if (activeKey != null) {
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showModelSheet = true }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Active Model", style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted)
                                    Text(
                                        text = activeModelId.ifBlank { "Tap to pick from live API" },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = DiscordTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                activeModelMeta?.let { meta ->
                                    when (meta.priceTier) {
                                        ModelPriceTier.FREE -> StatusPill(label = meta.priceLabel.ifBlank { "FREE" }, color = DiscordOnline)
                                        ModelPriceTier.PAID -> StatusPill(label = meta.priceLabel.ifBlank { "PAID" }, color = DiscordBlurple)
                                        ModelPriceTier.UNKNOWN -> Unit
                                    }
                                    if (meta.supportsReasoning) {
                                        Spacer(Modifier.width(6.dp))
                                        StatusPill(label = "Reasoning", color = DiscordCyan)
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Text("Change", style = MaterialTheme.typography.labelLarge, color = DiscordCyan)
                            }
                        }
                    }
                }

                Text("Real-Time Reasoning Effort", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReasoningEffort.entries.forEach { effort ->
                        FilterChip(
                            selected = agentState.reasoningEffort == effort,
                            onClick = { onSetReasoningEffort(effort) },
                            label = { Text(effort.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordCyan,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Text("Personality", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    personas.forEach { p ->
                        FilterChip(
                            selected = activePersona?.id == p.id,
                            onClick = { onSelectPersona(p.id) },
                            label = { Text(p.name, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Surface(
                    color = DiscordRail,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Automatic server changes", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                            Text(
                                "When enabled, Ruka can apply planned channel and role edits without a separate approval tap. Off is the safer default.",
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextMuted
                            )
                        }
                        Switch(
                            checked = agentState.autoExecute,
                            onCheckedChange = onToggleAutoExecute,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = DiscordOnline
                            )
                        )
                    }
                }

                TextButton(
                    onClick = {
                        onClearChat()
                        showConfigSheet = false
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Chat History")
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showAwarenessSheet) {
        RukaAwarenessSheet(
            bot = activeBot,
            events = awarenessEvents,
            channels = liveChannels,
            diagnostics = awarenessDiagnostics,
            isGatewayOnline = isGatewayOnline,
            onRunLiveCheck = onRunAwarenessCheck,
            onDismiss = { showAwarenessSheet = false }
        )
    }

    if (showToolsSheet) {
        RukaArchitectToolsSheet(
            activeBot = activeBot,
            memories = memories,
            snapshots = snapshots,
            liveChannels = liveChannels,
            liveRoles = liveRoles,
            onDismiss = { showToolsSheet = false },
            onRunBlueprint = { prompt ->
                showToolsSheet = false
                onSendCommand(prompt)
            },
            onSaveMemory = onSaveMemory,
            onToggleMemoryPin = onToggleMemoryPin,
            onDeleteMemory = onDeleteMemory,
            onRefreshServerMap = onRefreshServerMap,
            onCaptureSnapshot = onCaptureSnapshot,
            onRestoreSnapshot = onRestoreSnapshot,
            onDeleteSnapshot = onDeleteSnapshot
        )
    }

    if (showModelSheet && activeKey != null) {
        ModelSelectorSheet(
            title = "${activeKey.label} Models",
            provider = activeProvider,
            initialModels = liveModelsByProvider[activeProvider.name].orEmpty(),
            selectedModelId = activeModelId,
            onSelectModel = { modelId -> onSelectModel(modelId) },
            onFetchLive = { cb -> onFetchModelsForKey(activeKey.id, cb) },
            onDismiss = { showModelSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RukaAwarenessSheet(
    bot: BotProfileEntity?,
    events: List<DiscordContextEventEntity>,
    channels: List<DiscordChannelInfo>,
    diagnostics: AwarenessDiagnosticsState,
    isGatewayOnline: Boolean,
    onRunLiveCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("MMM d · HH:mm:ss", Locale.getDefault()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val channelNameById = remember(channels) { channels.associate { it.id to it.name } }
    val distinctChannels = events.mapNotNull { event ->
        channelNameById[event.channelId] ?: event.channelName.takeIf { it.isNotBlank() }
    }.distinct()
    val report = diagnostics.coverageReport

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DiscordSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = DiscordCyan.copy(alpha = 0.14f), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Rounded.Visibility, contentDescription = null, tint = DiscordCyan, modifier = Modifier.padding(10.dp).size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ruka's server awareness", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                    Text(bot?.watchedGuildName?.ifBlank { "Selected Discord server" } ?: "No server selected", style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close awareness diagnostics", tint = DiscordTextMuted)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AwarenessMetric(label = "EVENTS", value = events.size.toString(), modifier = Modifier.weight(1f))
                AwarenessMetric(
                    label = "COVERAGE",
                    value = report?.let { "${it.coveragePercent}%" } ?: "${distinctChannels.size} ch",
                    modifier = Modifier.weight(1f)
                )
                AwarenessMetric(
                    label = if ((report?.unreadableChannelCount ?: 0) > 0) "BLOCKED" else "LATEST",
                    value = if ((report?.unreadableChannelCount ?: 0) > 0) {
                        report!!.unreadableChannelCount.toString()
                    } else {
                        events.firstOrNull()?.let { dateFmt.format(Date(it.createdAt)).substringAfter("· ") } ?: "—"
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Gateway & Message Content Intent Diagnostics Card
            Surface(color = DiscordRail, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Intent & Gateway Health", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                            val intentColor = when (report?.intentStatus) {
                                MessageContentIntentStatus.VERIFIED_CONTENT -> DiscordOnline
                                MessageContentIntentStatus.LIKELY_DISABLED -> DiscordDanger
                                MessageContentIntentStatus.GATEWAY_OFFLINE -> DiscordDanger
                                else -> DiscordCyan
                            }
                            StatusPill(
                                label = report?.intentStatus?.label ?: if (isGatewayOnline) "Gateway Online" else "Gateway Offline",
                                color = intentColor
                            )
                        }
                        Button(
                            onClick = onRunLiveCheck,
                            enabled = !diagnostics.isChecking && bot?.watchedGuildId?.isNotBlank() == true,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("awareness_run_live_check_button")
                        ) {
                            if (diagnostics.isChecking) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Probing...")
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Run Live Check")
                            }
                        }
                    }

                    Text(
                        text = report?.intentSummary
                            ?: "This is the saved Gateway context Ruka can use across channels. Tap Run Live Check to probe REST read permissions and Message Content Intent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordTextSecondary
                    )
                    diagnostics.lastCheckedAtMs?.let { checkedAt ->
                        Text(
                            text = "Last REST probe: ${DiscordAwarenessDiagnosticsPolicy.formatRelativeTime(checkedAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = DiscordTextMuted
                        )
                    }
                    if (report != null && report.blindSpots.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Blind Spots", style = MaterialTheme.typography.labelLarge, color = DiscordTextPrimary)
                            report.blindSpots.take(5).forEach { spot ->
                                Text("• $spot", style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                            }
                        }
                    }
                }
            }

            if (report != null && report.items.isNotEmpty()) {
                Text("Channel Coverage (${report.items.size})", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    report.items.take(16).forEach { item ->
                        val statusColor = when (item.status) {
                            ChannelCoverageStatus.OBSERVED -> DiscordOnline
                            ChannelCoverageStatus.UNREADABLE -> DiscordDanger
                            ChannelCoverageStatus.STALE -> DiscordBlurple
                            ChannelCoverageStatus.QUIET -> DiscordCyan
                            ChannelCoverageStatus.OUT_OF_SCOPE -> DiscordTextMuted
                        }
                        Surface(color = DiscordRail, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "#${item.channelName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = DiscordTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusPill(label = item.status.label, color = statusColor)
                                }
                                Text(
                                    text = "${item.statusDetail} · Last: ${DiscordAwarenessDiagnosticsPolicy.formatRelativeTime(item.lastObservedAtMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DiscordTextSecondary
                                )
                            }
                        }
                    }
                }
            }

            Text("Recent Captured Events (${events.size})", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
            if (events.isEmpty()) {
                Surface(color = DiscordRail, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("No server events captured yet", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                        Text(
                            "Connect this bot to the selected server and check the Discord Developer Portal's Gateway Intents. Ruka cannot recall events this device never received.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscordTextSecondary
                        )
                    }
                }
            } else {
                events.take(50).forEach { event ->
                    val channelName = channelNameById[event.channelId]
                        ?: event.channelName.takeIf { it.isNotBlank() }
                        ?: event.targetName.takeIf { it.isNotBlank() }
                        ?: if (event.channelId.isNotBlank()) "channel ${event.channelId.takeLast(5)}" else "server"
                    Surface(color = DiscordRail, shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = awarenessEventLabel(event.eventType),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = DiscordTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(dateFmt.format(Date(event.createdAt)), style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted)
                            }
                            Text(
                                text = "#$channelName · ${event.actorName.ifBlank { "Discord" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = DiscordCyan
                            )
                            val detail = event.content.ifBlank { event.targetName }
                            if (detail.isNotBlank()) {
                                Text(detail.take(420), style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AwarenessMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(color = DiscordRail, shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted)
            Text(value, style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
        }
    }
}

private fun awarenessEventLabel(eventType: String): String = when (eventType) {
    "MESSAGE_CREATE" -> "New message"
    "MESSAGE_UPDATE" -> "Message edited"
    "MESSAGE_DELETE" -> "Message deleted"
    "MESSAGE_DELETE_BULK" -> "Messages deleted"
    "MESSAGE_REACTION_ADD" -> "Reaction added"
    "MESSAGE_REACTION_REMOVE" -> "Reaction removed"
    "GUILD_MEMBER_ADD" -> "Member joined"
    "GUILD_MEMBER_REMOVE" -> "Member left"
    "GUILD_MEMBER_UPDATE" -> "Member updated"
    "CHANNEL_CREATE" -> "Channel created"
    "CHANNEL_UPDATE" -> "Channel updated"
    "CHANNEL_DELETE" -> "Channel deleted"
    "THREAD_CREATE" -> "Thread created"
    "THREAD_UPDATE" -> "Thread updated"
    "THREAD_DELETE" -> "Thread deleted"
    "VOICE_STATE_UPDATE" -> "Voice activity changed"
    "GUILD_SCHEDULED_EVENT_CREATE" -> "Server event created"
    "GUILD_SCHEDULED_EVENT_UPDATE" -> "Server event updated"
    "GUILD_SCHEDULED_EVENT_DELETE" -> "Server event deleted"
    else -> eventType.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RukaArchitectToolsSheet(
    activeBot: BotProfileEntity?,
    memories: List<RukaMemoryEntity>,
    snapshots: List<ServerSnapshotEntity>,
    liveChannels: List<DiscordChannelInfo>,
    liveRoles: List<DiscordRoleInfo>,
    onDismiss: () -> Unit,
    onRunBlueprint: (String) -> Unit,
    onSaveMemory: (String, String, String) -> Unit,
    onToggleMemoryPin: (RukaMemoryEntity) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onRefreshServerMap: () -> Unit,
    onCaptureSnapshot: () -> Unit,
    onRestoreSnapshot: (ServerSnapshotEntity) -> Unit,
    onDeleteSnapshot: (Long) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var memTitle by remember { mutableStateOf("") }
    var memFact by remember { mutableStateOf("") }
    var snapshotToPreview by remember { mutableStateOf<ServerSnapshotEntity?>(null) }
    val previewTargetsCurrentServer = snapshotToPreview != null && activeBot?.watchedGuildId == snapshotToPreview?.guildId
    val restorePreview = remember(snapshotToPreview, liveChannels, previewTargetsCurrentServer) {
        val snapshot = snapshotToPreview
        if (snapshot == null || !previewTargetsCurrentServer) {
            emptyList()
        } else {
            val existingKeys = liveChannels.map { "${it.type}:${it.name.lowercase()}" }.toSet()
            val channelArray = runCatching { org.json.JSONObject(snapshot.snapshotJson).optJSONArray("channels") }.getOrNull()
            buildList {
                if (channelArray != null) {
                    for (index in 0 until channelArray.length()) {
                        val channel = channelArray.optJSONObject(index) ?: continue
                        val type = channel.optInt("type")
                        val name = channel.optString("name").trim()
                        if (name.isBlank()) continue
                        val key = "$type:${name.lowercase()}"
                        if (!existingKeys.contains(key)) {
                            val kind = when (type) {
                                4 -> "Category"
                                2 -> "Voice"
                                5 -> "Announcement"
                                else -> "Text"
                            }
                            add("$kind • $name")
                        }
                    }
                }
            }
        }
    }
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DiscordSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Ruka Command Deck", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                    label = { Text("Blueprints") }
                )
                SegmentedButton(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                    label = { Text("Memory (${memories.size})") }
                )
                SegmentedButton(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                    label = { Text("Server") }
                )
            }

            when (tab) {
                0 -> {
                    Text(
                        "One-tap full server builds. Ruka creates categories, channels, roles, and starter posts automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordTextSecondary
                    )
                    BuiltInRukaBlueprints.forEach { bp ->
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRunBlueprint(bp.prompt) }
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(bp.title, style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                                    StatusPill(label = bp.badge, color = DiscordBlurple)
                                }
                                Text(bp.subtitle, style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
                            }
                        }
                    }
                }

                1 -> {
                    Text(
                        "Pinned rules & server preferences Ruka remembers both in-app and in Discord chat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordTextSecondary
                    )
                    RukaField(value = memTitle, onValueChange = { memTitle = it }, label = "Rule / Preference Title", placeholder = "Channel Naming Style")
                    RukaField(
                        value = memFact,
                        onValueChange = { memFact = it },
                        label = "What should Ruka remember?",
                        placeholder = "Always prefix channels with aesthetic emojis and keep tone chill.",
                        singleLine = false,
                        minLines = 2
                    )
                    Button(
                        onClick = {
                            onSaveMemory(activeBot?.watchedGuildId.orEmpty(), memTitle, memFact)
                            memTitle = ""
                            memFact = ""
                        },
                        enabled = memFact.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Pin to Memory")
                    }

                    memories.forEach { m ->
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.title, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                                    Text(m.fact, style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                                }
                                Switch(checked = m.isPinned, onCheckedChange = { onToggleMemoryPin(m) })
                                IconButton(onClick = { onDeleteMemory(m.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete memory", tint = DiscordDanger)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onRefreshServerMap,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync Map")
                        }
                        Button(
                            onClick = onCaptureSnapshot,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Snapshot")
                        }
                    }

                    if (snapshots.isNotEmpty()) {
                        Text("Saved Snapshots (${snapshots.size})", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                        snapshots.forEach { snap ->
                            Surface(color = DiscordRail, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(snap.guildName, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                                        Text(
                                            "${snap.summary} • ${dateFmt.format(Date(snap.createdAt))}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DiscordTextMuted
                                        )
                                    }
                                    IconButton(onClick = { snapshotToPreview = snap }) {
                                        Icon(Icons.Rounded.Restore, contentDescription = "Preview snapshot restore", tint = DiscordOnline)
                                    }
                                    IconButton(onClick = { onDeleteSnapshot(snap.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete snapshot", tint = DiscordDanger)
                                    }
                                }
                            }
                        }
                    }

                    if (liveChannels.isNotEmpty()) {
                        val cats = liveChannels.filter { it.type == 4 }
                        val channels = liveChannels.filter { it.type != 4 }
                        Text("Live Channels (${channels.size}) & Roles (${liveRoles.size})", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                        Surface(color = DiscordRail, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                cats.forEach { c ->
                                    Text("▾ ${c.name.uppercase()}", style = MaterialTheme.typography.labelMedium, color = DiscordCyan)
                                    channels.filter { it.parentId == c.id }.forEach { ch ->
                                        val prefix = if (ch.type == 2) "🔊" else "#"
                                        Text("   $prefix ${ch.name}", style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                                    }
                                }
                                val uncat = channels.filter { it.parentId == null }
                                uncat.forEach { ch ->
                                    Text("# ${ch.name}", style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }

    val previewSnapshot = snapshotToPreview
    if (previewSnapshot != null) {
        AlertDialog(
            onDismissRequest = { snapshotToPreview = null },
            title = { Text("Review server restore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!previewTargetsCurrentServer) {
                        Text(
                            "The selected Ruka bot is not currently pointed at ${previewSnapshot.guildName}. Select a bot linked to this server, refresh its server map, and open this preview again.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DiscordDanger
                        )
                    } else {
                        Text(
                            "${restorePreview.size} missing channel(s) or category(s) will be added to ${previewSnapshot.guildName}.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (previewTargetsCurrentServer && restorePreview.isEmpty()) {
                        Text("This snapshot has no missing items compared with the current server map.", style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
                    } else {
                        Column(
                            modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            restorePreview.take(12).forEach { item ->
                                Text("• $item", style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                            }
                            if (restorePreview.size > 12) {
                                Text("+${restorePreview.size - 12} more", style = MaterialTheme.typography.labelMedium, color = DiscordCyan)
                            }
                        }
                    }
                    Text(
                        "This restore only adds missing channels and categories. It does not delete or overwrite existing channels or roles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordTextMuted
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = previewSnapshot
                        snapshotToPreview = null
                        if (selected != null && restorePreview.isNotEmpty()) onRestoreSnapshot(selected)
                    },
                    enabled = previewTargetsCurrentServer && restorePreview.isNotEmpty()
                ) {
                    Text("Add missing items")
                }
            },
            dismissButton = {
                TextButton(onClick = { snapshotToPreview = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun RukaWelcomeHero(
    activeBot: BotProfileEntity?,
    activeKey: AiProviderKeyEntity?,
    personaName: String,
    onGoToBots: () -> Unit,
    onGoToVault: () -> Unit,
    onOpenBlueprints: () -> Unit,
    onPickPrompt: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            color = DiscordSurface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(DiscordBlurple.copy(alpha = 0.24f), DiscordSurface)
                        )
                    )
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_ruka_avatar),
                    contentDescription = "Ruka companion",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .border(2.dp, DiscordBlurple, CircleShape)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Ruka is ready ($personaName)",
                    style = MaterialTheme.typography.titleLarge,
                    color = DiscordTextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Build 20+ channels, run polls, purge spam, summarize chats, or @mention her directly inside Discord.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DiscordTextSecondary
                )

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (activeKey == null) {
                        OutlinedButton(onClick = onGoToVault) { Text("Add AI Key") }
                    }
                    if (activeBot == null) {
                        OutlinedButton(onClick = onGoToBots) { Text("Add Discord Bot") }
                    }
                    OutlinedButton(onClick = onOpenBlueprints) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Blueprints & Memory")
                    }
                }
            }
        }

        val starters = listOf(
            "Make a #memes channel and post 3 hilarious memes there",
            "Restyle all my channels with clean aesthetic names & categories",
            "Build 20 channels across 4 organized categories",
            "Create a poll in #general asking what game we play tonight"
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            starters.forEach { prompt ->
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPickPrompt(prompt) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = DiscordBlurple,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DiscordTextPrimary
                        )
                    }
                }
            }
        }
    }
}

private val pollinationsUrlRegex = Regex("""https://image\.pollinations\.ai/[^\s)\]]+""")

@Composable
private fun LiveStreamText(
    text: String,
    color: Color,
    textStyle: androidx.compose.ui.text.TextStyle,
    maxHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(text) {
        // Keep the newest tokens visible while preserving the complete accumulated stream.
        scrollState.animateScrollTo(scrollState.maxValue)
    }
    Text(
        text = text,
        style = textStyle,
        color = color,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(scrollState)
    )
}

@Composable
private fun AgentMessageBubble(
    msg: RukaAgentMessage,
    isWorking: Boolean,
    isLastAssistant: Boolean,
    onRerunPrompt: (String) -> Unit,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
    onUseImageInStudio: (String) -> Unit,
    onExecutePlan: () -> Unit
) {
    val clipboard = LocalClipboardManager.current

    if (msg.isUser) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                color = DiscordBlurple,
                shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
                modifier = Modifier.clickable { onRerunPrompt(msg.text) }
            ) {
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                )
            }
        }
    } else {
        var expanded by remember(msg.id) { mutableStateOf(msg.steps.size <= 5) }
        var showReasoning by remember(msg.id) { mutableStateOf(false) }
        val formattedText = remember(msg.text) { formatDiscordMarkdown(msg.text) }
        val imageUrls = remember(msg.text) {
            pollinationsUrlRegex.findAll(msg.text).map { it.value.trimEnd('.', ',') }.distinct().take(3).toList()
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_ruka_avatar),
                contentDescription = "Ruka",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(4.dp, 20.dp, 20.dp, 20.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (msg.generationStatus == "INTERRUPTED" || msg.generationStatus == "FAILED") {
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (msg.generationStatus == "INTERRUPTED") "This response was interrupted. The saved draft is still here." else "This generation failed. Its conversation record was preserved.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DiscordTextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onContinue, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                                    Text("Continue", color = DiscordCyan)
                                }
                            }
                        }
                    }
                    if (msg.reasoningText.isNotBlank()) {
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showReasoning = !showReasoning }
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Rounded.Psychology, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(16.dp))
                                        Text("Reasoning Trace", style = MaterialTheme.typography.labelLarge, color = DiscordCyan)
                                    }
                                    Icon(
                                        imageVector = if (showReasoning) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = "Toggle reasoning",
                                        tint = DiscordTextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (showReasoning) {
                                    LiveStreamText(
                                        text = msg.reasoningText,
                                        color = DiscordTextSecondary,
                                        textStyle = MaterialTheme.typography.bodySmall,
                                        maxHeight = 260.dp
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = formattedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DiscordTextPrimary
                    )

                    imageUrls.forEach { imgUrl ->
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                AsyncImage(
                                    model = imgUrl,
                                    contentDescription = "Pollinations AI generated visual",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(170.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(DiscordSurface)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { clipboard.setText(AnnotatedString(imgUrl)) },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy URL", maxLines = 1)
                                    }
                                    Button(
                                        onClick = { onUseImageInStudio(imgUrl) },
                                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Use in Studio", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    if (msg.steps.isNotEmpty()) {
                        val okCount = msg.steps.count { it.success }
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expanded = !expanded }
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (msg.plannedActionsJson.isNotBlank()) {
                                            "${msg.steps.size} planned actions ready"
                                        } else {
                                            "$okCount/${msg.steps.size} server actions done"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (msg.plannedActionsJson.isNotBlank()) DiscordCyan else if (okCount == msg.steps.size) DiscordOnline else DiscordCyan
                                    )
                                    Icon(
                                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = "Toggle action details",
                                        tint = DiscordTextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (expanded) {
                                    msg.steps.forEach { step ->
                                        StepRow(step)
                                    }
                                }
                            }
                        }
                    }

                    if (msg.plannedActionsJson.isNotBlank()) {
                        Button(
                            onClick = onExecutePlan,
                            enabled = !isWorking,
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordOnline),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_planned_actions_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Run Planned Actions Now")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (msg.modelLabel != null) {
                            Text(
                                text = "${msg.modelLabel} • ${msg.latencyMs ?: 0}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = DiscordTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (isLastAssistant && !isWorking) {
                            IconButton(
                                onClick = onRegenerate,
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("agent_regenerate_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Regenerate reply",
                                    tint = DiscordCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(msg.text)) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy reply",
                                tint = DiscordTextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(step: ActionExecutionStep) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = if (step.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (step.success) DiscordOnline else DiscordDanger,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = if (step.detail.isNotBlank()) "${step.summary} (${step.detail})" else step.summary,
            style = MaterialTheme.typography.bodySmall,
            color = if (step.success) DiscordTextSecondary else DiscordDanger,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
