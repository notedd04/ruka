package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AiProviderKeyEntity
import com.example.data.local.BotProfileEntity
import com.example.data.local.ModRuleEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.SlashCommandEntity
import com.example.data.network.AuditSeverity
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.AutoModRuleEvaluator
import com.example.domain.model.BotRole
import com.example.domain.model.BuiltInSlashPresets
import com.example.domain.model.DiscordBanInfo
import com.example.domain.model.DiscordChannelInfo
import com.example.domain.model.DiscordChannelMessage
import com.example.domain.model.DiscordGuildInfo
import com.example.domain.model.DiscordMemberInfo
import com.example.domain.model.GatewayTelemetry
import com.example.domain.model.ModActionType
import com.example.domain.model.ModTriggerType
import com.example.domain.model.PresenceType
import com.example.domain.model.SlashCommandPreset
import com.example.domain.model.SlashResponseMode
import com.example.ui.BotInspectorState
import com.example.ui.components.ModelSelectorSheet
import com.example.ui.components.RukaField
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDiscordMarkdown
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCanvas
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordDivider
import com.example.ui.theme.DiscordObsidian
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordSurfaceElevated
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary
import com.example.ui.theme.EmbedPresetColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotInspectorScreen(
    bot: BotProfileEntity,
    isLive: Boolean,
    inspectorState: BotInspectorState,
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    modRules: List<ModRuleEntity>,
    slashCommands: List<SlashCommandEntity>,
    inviteAdminUrl: String,
    inviteStandardUrl: String,
    onBack: () -> Unit,
    onVerify: () -> Unit,
    onToggleLive: () -> Unit,
    onSelectGuild: (DiscordGuildInfo) -> Unit,
    onUpdateBot: (BotProfileEntity) -> Unit,
    onRotateToken: (String) -> Unit,
    onRefreshServer: () -> Unit,
    onQuickCreateChannel: (String, Int, String?) -> Unit,
    onQuickDeleteChannel: (String) -> Unit,
    onQuickCreateRole: (String, Int) -> Unit,
    onDeleteBot: () -> Unit,
    onAddModRule: (String, ModTriggerType, String, ModActionType, String) -> Unit,
    onAddStarterModPack: () -> Unit,
    onToggleModRule: (ModRuleEntity) -> Unit,
    onDeleteModRule: (Long) -> Unit,
    onAddSlashCommand: (String, String, SlashResponseMode, String, Boolean) -> Unit,
    onSyncSlashCommand: (SlashCommandEntity) -> Unit,
    onSyncAllSlashCommands: () -> Unit,
    onDeleteSlashCommand: (Long) -> Unit,
    onFetchModelsForKey: (Long, (List<AiModelOption>, String?) -> Unit) -> Unit,
    liveModelsByProvider: Map<String, List<AiModelOption>> = emptyMap(),
    onSendSandbox: (String) -> Unit,
    onClearSandbox: () -> Unit,
    onUpdateChannelDetails: (String, String, String, Int) -> Unit = { _, _, _, _ -> },
    onSetChannelLock: (String, Boolean) -> Unit = { _, _ -> },
    onCloneChannel: (DiscordChannelInfo) -> Unit = {},
    onSendQuickChannelMessage: (String, String) -> Unit = { _, _ -> },
    onSearchMembers: (String) -> Unit = {},
    onToggleMemberRole: (DiscordMemberInfo, String) -> Unit = { _, _ -> },
    onTimeoutMember: (DiscordMemberInfo, Int) -> Unit = { _, _ -> },
    telemetry: GatewayTelemetry? = null,
    onFetchChannelFeed: (String) -> Unit = {},
    onPurgeChannelRecent: (String, Int) -> Unit = { _, _ -> },
    onCreateOrImportChannelWebhook: (String, String, Boolean) -> Unit = { _, _, _ -> },
    onKickMember: (DiscordMemberInfo) -> Unit = {},
    onBanMember: (DiscordMemberInfo) -> Unit = {},
    onSetMemberNickname: (DiscordMemberInfo, String) -> Unit = { _, _ -> },
    onFetchGuildBans: () -> Unit = {},
    onUnbanMember: (String) -> Unit = {},
    onHideChannelFromEveryone: (String) -> Unit = {},
    onFetchAuditLogs: () -> Unit = {},
    onFetchScheduledEvents: () -> Unit = {},
    onCancelScheduledEvent: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var subTab by remember { mutableIntStateOf(0) }
    val subTabs = listOf("Setup", "Map", "Mod", "Slash", "Test")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DiscordCanvas)
    ) {
        Surface(color = DiscordObsidian, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DiscordSurface)
                        .testTag("bot_inspector_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Bot Fleet",
                        tint = DiscordTextPrimary
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bot.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = DiscordTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val statusLine = when {
                        isLive && telemetry != null -> {
                            val pingPart = telemetry.pingMs?.let { "${it}ms" } ?: "WS"
                            "Live • $pingPart • ${telemetry.eventsHandled} evt • ${telemetry.lastEvent}"
                        }
                        isLive -> "Live Gateway Active (Auto-Resume)"
                        else -> "Gateway Offline"
                    }
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isLive) DiscordOnline else DiscordTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onToggleLive,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLive) DiscordDanger else DiscordOnline
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("inspector_toggle_live_button")
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isLive) "Stop" else "Go Live")
                }
            }
        }

        PrimaryTabRow(
            selectedTabIndex = subTab,
            containerColor = DiscordObsidian,
            contentColor = DiscordTextPrimary,
            indicator = {
                TabRowDefaults.PrimaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(subTab, matchContentSize = true),
                    color = DiscordBlurple
                )
            }
        ) {
            subTabs.forEachIndexed { idx, label ->
                Tab(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    selectedContentColor = DiscordTextPrimary,
                    unselectedContentColor = DiscordTextMuted,
                    text = { Text(label, maxLines = 1) },
                    modifier = Modifier.testTag("bot_subtab_${label.lowercase()}")
                )
            }
        }

        when (subTab) {
            0 -> BotSetupSection(
                bot = bot,
                inspectorState = inspectorState,
                providerKeys = providerKeys,
                personas = personas,
                inviteAdminUrl = inviteAdminUrl,
                inviteStandardUrl = inviteStandardUrl,
                onVerify = onVerify,
                onSelectGuild = onSelectGuild,
                onUpdateBot = onUpdateBot,
                onRotateToken = onRotateToken,
                onFetchModelsForKey = onFetchModelsForKey,
                liveModelsByProvider = liveModelsByProvider,
                onDeleteBot = onDeleteBot
            )
            1 -> ServerMapSection(
                bot = bot,
                inspectorState = inspectorState,
                onRefreshServer = onRefreshServer,
                onQuickCreateChannel = onQuickCreateChannel,
                onQuickDeleteChannel = onQuickDeleteChannel,
                onQuickCreateRole = onQuickCreateRole,
                onUpdateChannelDetails = onUpdateChannelDetails,
                onSetChannelLock = onSetChannelLock,
                onCloneChannel = onCloneChannel,
                onSendQuickChannelMessage = onSendQuickChannelMessage,
                onFetchChannelFeed = onFetchChannelFeed,
                onPurgeChannelRecent = onPurgeChannelRecent,
                onCreateOrImportChannelWebhook = onCreateOrImportChannelWebhook,
                onSearchMembers = onSearchMembers,
                onToggleMemberRole = onToggleMemberRole,
                onTimeoutMember = onTimeoutMember,
                onKickMember = onKickMember,
                onBanMember = onBanMember,
                onSetMemberNickname = onSetMemberNickname,
                onFetchGuildBans = onFetchGuildBans,
                onUnbanMember = onUnbanMember,
                onHideChannelFromEveryone = onHideChannelFromEveryone,
                onFetchAuditLogs = onFetchAuditLogs,
                onFetchScheduledEvents = onFetchScheduledEvents,
                onCancelScheduledEvent = onCancelScheduledEvent
            )
            2 -> AutoModSection(
                bot = bot,
                channels = inspectorState.channels,
                modRules = modRules,
                onToggleAutoMod = { onUpdateBot(bot.copy(autoModEnabled = it)) },
                onSelectModLogChannel = { chId -> onUpdateBot(bot.copy(modLogChannelId = chId)) },
                onAddRule = onAddModRule,
                onAddStarterPack = onAddStarterModPack,
                onToggleRule = onToggleModRule,
                onDeleteRule = onDeleteModRule
            )
            3 -> SlashCommandSection(
                commands = slashCommands,
                onAddCommand = onAddSlashCommand,
                onSyncCommand = onSyncSlashCommand,
                onSyncAllCommands = onSyncAllSlashCommands,
                onDeleteCommand = onDeleteSlashCommand
            )
            4 -> SandboxChatSection(
                bot = bot,
                inspectorState = inspectorState,
                onSend = onSendSandbox,
                onClear = onClearSandbox
            )
        }
    }
}

@Composable
private fun InspectorSelectorRow(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        color = DiscordRail,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = DiscordTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = DiscordTextMuted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BotSetupSection(
    bot: BotProfileEntity,
    inspectorState: BotInspectorState,
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    inviteAdminUrl: String,
    inviteStandardUrl: String,
    onVerify: () -> Unit,
    onSelectGuild: (DiscordGuildInfo) -> Unit,
    onUpdateBot: (BotProfileEntity) -> Unit,
    onRotateToken: (String) -> Unit,
    onFetchModelsForKey: (Long, (List<AiModelOption>, String?) -> Unit) -> Unit,
    liveModelsByProvider: Map<String, List<AiModelOption>> = emptyMap(),
    onDeleteBot: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var showGuildMenu by remember { mutableStateOf(false) }
    var showChannelMenu by remember { mutableStateOf(false) }
    var showKeyMenu by remember { mutableStateOf(false) }
    var showPersonaMenu by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var inviteAsAdmin by remember { mutableStateOf(true) }
    var showRotateToken by remember { mutableStateOf(false) }
    var rotatedTokenInput by remember { mutableStateOf("") }

    var welcomeMsg by remember(bot.id) { mutableStateOf(bot.welcomeMessage) }
    var modelOverride by remember(bot.id) { mutableStateOf(bot.assignedModelId) }
    var presenceText by remember(bot.id) { mutableStateOf(bot.presenceText) }
    var adminIds by remember(bot.id) { mutableStateOf(bot.adminUserIds) }

    val selectedWatchedIds = remember(bot.watchedChannelIds) {
        bot.watchedChannelIds.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Discord Identity & Servers", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                            Text(
                                text = if (bot.discordUserId.isNotBlank()) "App ID: ${bot.applicationId}" else "Verify token to load servers & channels",
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextMuted
                            )
                        }
                        Surface(
                            color = DiscordSurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.clickable(enabled = !inspectorState.isLoadingDiscord, onClick = onVerify)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = DiscordTextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (inspectorState.isLoadingDiscord) "..." else "Verify",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = DiscordTextPrimary
                                )
                            }
                        }
                    }

                    Box {
                        InspectorSelectorRow(
                            label = bot.watchedGuildName.ifBlank { "Select Target Server (${inspectorState.guilds.size} found)" },
                            onClick = { showGuildMenu = true }
                        )
                        DropdownMenu(expanded = showGuildMenu, onDismissRequest = { showGuildMenu = false }) {
                            inspectorState.guilds.forEach { g ->
                                DropdownMenuItem(
                                    text = { Text(g.name) },
                                    onClick = {
                                        onSelectGuild(g)
                                        showGuildMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Text("Bot Role", style = MaterialTheme.typography.titleSmall, color = DiscordTextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotRole.entries.forEach { role ->
                            FilterChip(
                                selected = bot.role == role.name,
                                onClick = { onUpdateBot(bot.copy(role = role.name)) },
                                label = { Text(role.label) },
                                shape = RoundedCornerShape(12.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DiscordBlurple,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }
        }

        // OAuth2 Bot Invite & Token Rotation
        item {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("OAuth2 Invite & Token Security", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                    val activeInviteUrl = if (inviteAsAdmin) inviteAdminUrl else inviteStandardUrl
                    if (activeInviteUrl.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = inviteAsAdmin,
                                onClick = { inviteAsAdmin = true },
                                label = { Text("Admin Invite") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DiscordBlurple,
                                    selectedLabelColor = Color.White
                                )
                            )
                            FilterChip(
                                selected = !inviteAsAdmin,
                                onClick = { inviteAsAdmin = false },
                                label = { Text("Mod + Channels") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DiscordBlurple,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(activeInviteUrl)) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Link")
                            }
                            Button(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeInviteUrl)))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Invite Bot")
                            }
                        }
                    } else {
                        Text(
                            "Verify bot token above to generate one-tap Discord server invite links.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscordTextMuted
                        )
                    }

                    OutlinedButton(
                        onClick = { showRotateToken = !showRotateToken },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showRotateToken) "Hide Token Rotation" else "Rotate Discord Bot Token")
                    }

                    if (showRotateToken) {
                        RukaField(
                            value = rotatedTokenInput,
                            onValueChange = { rotatedTokenInput = it },
                            label = "New Bot Token",
                            placeholder = "Paste refreshed Discord bot token",
                            visualTransformation = PasswordVisualTransformation()
                        )
                        Button(
                            onClick = {
                                onRotateToken(rotatedTokenInput)
                                rotatedTokenInput = ""
                                showRotateToken = false
                            },
                            enabled = rotatedTokenInput.isNotBlank() && !inspectorState.isLoadingDiscord,
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordOnline),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Verify & Save New Token")
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("AI Brain & Live Presence", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)

                    Box {
                        val key = providerKeys.firstOrNull { it.id == bot.assignedProviderKeyId }
                        InspectorSelectorRow(
                            label = key?.let { "${it.label} (${it.providerType})" } ?: "Bind AI Provider Key",
                            onClick = { showKeyMenu = true }
                        )
                        DropdownMenu(expanded = showKeyMenu, onDismissRequest = { showKeyMenu = false }) {
                            providerKeys.forEach { k ->
                                DropdownMenuItem(
                                    text = { Text("${k.label} • ${k.providerType}") },
                                    onClick = {
                                        modelOverride = k.defaultModel
                                        onUpdateBot(bot.copy(assignedProviderKeyId = k.id, assignedModelId = k.defaultModel))
                                        showKeyMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        val persona = personas.firstOrNull { it.id == bot.personaId }
                        InspectorSelectorRow(
                            label = "Personality: ${persona?.name ?: "Ruka Core"}",
                            onClick = { showPersonaMenu = true }
                        )
                        DropdownMenu(expanded = showPersonaMenu, onDismissRequest = { showPersonaMenu = false }) {
                            personas.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(p.name) },
                                    onClick = {
                                        onUpdateBot(bot.copy(personaId = p.id))
                                        showPersonaMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RukaField(
                            value = modelOverride,
                            onValueChange = { modelOverride = it },
                            label = "Model ID",
                            placeholder = "e.g. openai/gpt-4o-mini",
                            modifier = Modifier.weight(1f)
                        )
                        val boundKey = providerKeys.firstOrNull { it.id == bot.assignedProviderKeyId }
                        if (boundKey != null) {
                            OutlinedButton(
                                onClick = { showModelPicker = true },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Browse")
                            }
                        }
                    }

                    Text("Presence Activity Type", style = MaterialTheme.typography.titleSmall, color = DiscordTextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PresenceType.entries.forEach { pType ->
                            FilterChip(
                                selected = bot.presenceType == pType.name,
                                onClick = { onUpdateBot(bot.copy(presenceType = pType.name)) },
                                label = { Text(pType.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DiscordBlurple,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    RukaField(
                        value = presenceText,
                        onValueChange = { presenceText = it },
                        label = "Presence Status Text",
                        placeholder = "Watching over the server"
                    )
                    Button(
                        onClick = {
                            onUpdateBot(
                                bot.copy(
                                    assignedModelId = modelOverride.trim(),
                                    presenceText = presenceText.trim()
                                )
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Model & Live Presence")
                    }
                }
            }
        }

        item {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Live Chat, Channel Scope & Triggers", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                    ToggleRow("Reply when @mentioned", bot.respondToMentions) {
                        onUpdateBot(bot.copy(respondToMentions = it))
                    }
                    ToggleRow("Reply in Direct Messages", bot.respondToDms) {
                        onUpdateBot(bot.copy(respondToDms = it))
                    }
                    ToggleRow("Auto-reply in watched channels", bot.respondInWatchedChannels) {
                        onUpdateBot(bot.copy(respondInWatchedChannels = it))
                    }
                    if (bot.respondInWatchedChannels) {
                        ToggleRow("Only reply if @mentioned in watched channels", bot.requireMentionInWatched) {
                            onUpdateBot(bot.copy(requireMentionInWatched = it))
                        }
                        if (inspectorState.channels.isNotEmpty()) {
                            Text(
                                text = if (selectedWatchedIds.isEmpty()) "Scope: All text channels (tap to restrict)"
                                else "Scoped to ${selectedWatchedIds.size} channel(s)",
                                style = MaterialTheme.typography.labelMedium,
                                color = DiscordCyan
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                inspectorState.channels.forEach { ch ->
                                    val picked = selectedWatchedIds.contains(ch.id)
                                    FilterChip(
                                        selected = picked,
                                        onClick = {
                                            val updated = if (picked) selectedWatchedIds - ch.id else selectedWatchedIds + ch.id
                                            onUpdateBot(bot.copy(watchedChannelIds = updated.joinToString(",")))
                                        },
                                        label = { Text("#${ch.name}") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = DiscordBlurple,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }
                        }
                    }

                    ToggleRow(
                        "Discord Chat Server Architect (@mention or \"ruka ...\" edits channels & roles)",
                        bot.allowDiscordAdminAgent
                    ) {
                        onUpdateBot(bot.copy(allowDiscordAdminAgent = it))
                    }
                    if (bot.allowDiscordAdminAgent) {
                        RukaField(
                            value = adminIds,
                            onValueChange = { adminIds = it },
                            label = "Allowed Admin Discord User IDs (blank = any)",
                            placeholder = "123456789012345678"
                        )
                        Button(
                            onClick = { onUpdateBot(bot.copy(adminUserIds = adminIds.trim())) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordSurfaceElevated),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Admin IDs", color = DiscordTextPrimary)
                        }
                    }
                    ToggleRow("Send Welcome Card on Member Join", bot.welcomeEnabled) {
                        onUpdateBot(bot.copy(welcomeEnabled = it))
                    }
                    if (bot.welcomeEnabled) {
                        Box {
                            val chName = inspectorState.channels.firstOrNull { it.id == bot.welcomeChannelId }?.name
                            InspectorSelectorRow(
                                label = chName?.let { "Welcome Channel: #$it" } ?: "Select Welcome Channel",
                                onClick = { showChannelMenu = true }
                            )
                            DropdownMenu(expanded = showChannelMenu, onDismissRequest = { showChannelMenu = false }) {
                                inspectorState.channels.forEach { ch ->
                                    DropdownMenuItem(
                                        text = { Text("#${ch.name}") },
                                        onClick = {
                                            onUpdateBot(bot.copy(welcomeChannelId = ch.id))
                                            showChannelMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        RukaField(
                            value = welcomeMsg,
                            onValueChange = { welcomeMsg = it },
                            label = "Welcome Template ({user} mentions member)",
                            singleLine = false,
                            minLines = 2
                        )
                        Button(
                            onClick = { onUpdateBot(bot.copy(welcomeMessage = welcomeMsg)) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordSurfaceElevated),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Welcome Message", color = DiscordTextPrimary)
                        }
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onDeleteBot,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = DiscordDanger),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Delete Bot Profile")
            }
        }
    }

    val boundKey = providerKeys.firstOrNull { it.id == bot.assignedProviderKeyId }
    if (showModelPicker && boundKey != null) {
        val providerEnum = runCatching { AiProviderType.valueOf(boundKey.providerType) }
            .getOrDefault(AiProviderType.OPENROUTER)
        ModelSelectorSheet(
            title = "${boundKey.label} Models",
            provider = providerEnum,
            initialModels = liveModelsByProvider[providerEnum.name].orEmpty(),
            selectedModelId = modelOverride.ifBlank { boundKey.defaultModel },
            onSelectModel = { picked ->
                modelOverride = picked
                onUpdateBot(bot.copy(assignedModelId = picked))
            },
            onFetchLive = { cb -> onFetchModelsForKey(boundKey.id, cb) },
            onDismiss = { showModelPicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ServerMapSection(
    bot: BotProfileEntity,
    inspectorState: BotInspectorState,
    onRefreshServer: () -> Unit,
    onQuickCreateChannel: (String, Int, String?) -> Unit,
    onQuickDeleteChannel: (String) -> Unit,
    onQuickCreateRole: (String, Int) -> Unit,
    onUpdateChannelDetails: (String, String, String, Int) -> Unit,
    onSetChannelLock: (String, Boolean) -> Unit,
    onCloneChannel: (DiscordChannelInfo) -> Unit,
    onSendQuickChannelMessage: (String, String) -> Unit,
    onFetchChannelFeed: (String) -> Unit,
    onPurgeChannelRecent: (String, Int) -> Unit,
    onCreateOrImportChannelWebhook: (String, String, Boolean) -> Unit,
    onSearchMembers: (String) -> Unit,
    onToggleMemberRole: (DiscordMemberInfo, String) -> Unit,
    onTimeoutMember: (DiscordMemberInfo, Int) -> Unit,
    onKickMember: (DiscordMemberInfo) -> Unit,
    onBanMember: (DiscordMemberInfo) -> Unit,
    onSetMemberNickname: (DiscordMemberInfo, String) -> Unit,
    onFetchGuildBans: () -> Unit,
    onUnbanMember: (String) -> Unit,
    onHideChannelFromEveryone: (String) -> Unit,
    onFetchAuditLogs: () -> Unit,
    onFetchScheduledEvents: () -> Unit,
    onCancelScheduledEvent: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showCreateChannel by remember { mutableStateOf(false) }
    var showCreateRole by remember { mutableStateOf(false) }
    var editingChannel by remember { mutableStateOf<DiscordChannelInfo?>(null) }
    var channelSearch by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("ALL") } // ALL, TEXT, VOICE, FORUM
    var memberQuery by remember { mutableStateOf("") }
    var activeMemberRoleTarget by remember { mutableStateOf<DiscordMemberInfo?>(null) }
    var nickMemberTarget by remember { mutableStateOf<DiscordMemberInfo?>(null) }
    var confirmBanTarget by remember { mutableStateOf<DiscordMemberInfo?>(null) }
    var showBansPanel by remember { mutableStateOf(false) }
    var showPermissionAuditPanel by remember { mutableStateOf(false) }
    var showAuditAndEventsPanel by remember { mutableStateOf(false) }

    val allChannels = inspectorState.allChannels
    val categories = remember(allChannels) { allChannels.filter { it.type == 4 }.sortedBy { it.position } }
    val nonCategories = remember(allChannels, channelSearch, typeFilter) {
        val q = channelSearch.trim().lowercase()
        allChannels.filter { it.type != 4 }.filter { ch ->
            val typeOk = when (typeFilter) {
                "TEXT" -> ch.type == 0 || ch.type == 5
                "VOICE" -> ch.type == 2 || ch.type == 13
                "FORUM" -> ch.type == 15
                else -> true
            }
            val searchOk = q.isBlank() || ch.name.lowercase().contains(q) || (ch.topic?.lowercase()?.contains(q) == true)
            typeOk && searchOk
        }.sortedBy { it.position }
    }
    val uncategorized = remember(nonCategories) { nonCategories.filter { it.parentId.isNullOrBlank() } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bot.watchedGuildName.ifBlank { "No Target Server Selected" },
                                style = MaterialTheme.typography.titleMedium,
                                color = DiscordTextPrimary
                            )
                            Text(
                                text = "${categories.size} categories • ${allChannels.count { it.type != 4 }} channels • ${inspectorState.roles.size} roles",
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextMuted
                            )
                        }
                        IconButton(onClick = onRefreshServer) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh server", tint = DiscordCyan)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { showCreateChannel = true },
                            enabled = bot.watchedGuildId.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Channel")
                        }
                        OutlinedButton(
                            onClick = { showCreateRole = true },
                            enabled = bot.watchedGuildId.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Role")
                        }
                    }
                }
            }
        }

        if (bot.watchedGuildId.isBlank()) {
            item {
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = DiscordTextMuted, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Pick a Server in Setup Tab", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                        Text(
                            "Verify this bot and select a server in Setup to inspect and manage its live channels & roles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscordTextMuted
                        )
                    }
                }
            }
        } else {
            item {
                RukaField(
                    value = channelSearch,
                    onValueChange = { channelSearch = it },
                    label = "",
                    placeholder = "Filter channels by name or topic...",
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiscordTextMuted) },
                    trailingIcon = {
                        if (channelSearch.isNotEmpty()) {
                            IconButton(onClick = { channelSearch = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear channel filter", tint = DiscordTextMuted)
                            }
                        }
                    },
                    modifier = Modifier.testTag("server_map_search_input")
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ALL" to "All", "TEXT" to "Text", "VOICE" to "Voice", "FORUM" to "Forum").forEach { (key, label) ->
                        FilterChip(
                            selected = typeFilter == key,
                            onClick = { typeFilter = key },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            // Member Search & Quick Moderation
            item {
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.PersonSearch, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(18.dp))
                            Text("Member Search & Quick Mod", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RukaField(
                                value = memberQuery,
                                onValueChange = { memberQuery = it },
                                label = "",
                                placeholder = "Search username (e.g. alex)...",
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onSearchMembers(memberQuery) },
                                enabled = !inspectorState.isSearchingMembers,
                                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                if (inspectorState.isSearchingMembers) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                } else {
                                    Text("Find")
                                }
                            }
                        }

                        if (inspectorState.members.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                inspectorState.members.take(8).forEach { member ->
                                    Surface(
                                        color = DiscordRail,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = member.displayName.ifBlank { member.username },
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = DiscordTextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "@${member.username} • ${member.roleIds.size} roles",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = DiscordTextMuted
                                                    )
                                                }
                                                IconButton(onClick = { clipboard.setText(AnnotatedString(member.userId)) }) {
                                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy user ID", tint = DiscordTextMuted, modifier = Modifier.size(16.dp))
                                                }
                                                IconButton(onClick = { nickMemberTarget = member }) {
                                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit nickname", tint = DiscordTextSecondary, modifier = Modifier.size(16.dp))
                                                }
                                                TextButton(onClick = { activeMemberRoleTarget = member }) {
                                                    Text("Roles", color = DiscordCyan)
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = { onTimeoutMember(member, 5) },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(Icons.Rounded.Timer, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("5m", color = DiscordCyan)
                                                }
                                                OutlinedButton(
                                                    onClick = { onKickMember(member) },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(Icons.Rounded.PersonRemove, contentDescription = null, tint = DiscordTextSecondary, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Kick", color = DiscordTextSecondary)
                                                }
                                                OutlinedButton(
                                                    onClick = { confirmBanTarget = member },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(Icons.Rounded.Block, contentDescription = null, tint = DiscordDanger, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Ban", color = DiscordDanger)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Guild Bans & 1-Tap Unban
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showBansPanel = !showBansPanel
                                    if (showBansPanel && inspectorState.guildBans.isEmpty()) {
                                        onFetchGuildBans()
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.Block, contentDescription = null, tint = DiscordDanger, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = "Banned Users (${inspectorState.guildBans.size})",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = DiscordTextPrimary
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                showBansPanel = true
                                                onFetchGuildBans()
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh ban list", tint = DiscordCyan, modifier = Modifier.size(16.dp))
                                        }
                                        Icon(
                                            imageVector = if (showBansPanel) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = DiscordTextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (showBansPanel) {
                                    when {
                                        inspectorState.isLoadingBans -> {
                                            Text("Loading server ban list...", style = MaterialTheme.typography.bodySmall, color = DiscordCyan)
                                        }
                                        inspectorState.guildBans.isEmpty() -> {
                                            Text("No banned members found (or tap refresh).", style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
                                        }
                                        else -> {
                                            inspectorState.guildBans.take(15).forEach { ban ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("@${ban.username}", style = MaterialTheme.typography.bodySmall, color = DiscordTextPrimary)
                                                        if (ban.reason.isNotBlank()) {
                                                            Text(ban.reason, style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                    OutlinedButton(
                                                        onClick = { onUnbanMember(ban.userId) },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                        shape = RoundedCornerShape(8.dp)
                                                    ) {
                                                        Text("Unban", color = DiscordOnline)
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
            }

            // Access & Permission Risk Auditor
            item {
                val auditReport = inspectorState.permissionAuditReport
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPermissionAuditPanel = !showPermissionAuditPanel }
                        .testTag("inspector_permission_audit_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = "Access and permission audit",
                                    tint = if ((auditReport?.highRiskCount ?: 0) > 0) DiscordDanger else DiscordOnline,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text("Access & Permission Audit", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                                    Text(
                                        text = auditReport?.summaryLine ?: "Refresh server structure to audit roles & channel overwrites.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DiscordTextMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (auditReport != null) {
                                    StatusPill(
                                        label = if (auditReport.highRiskCount > 0) "${auditReport.highRiskCount} HIGH" else "CLEAR",
                                        color = if (auditReport.highRiskCount > 0) DiscordDanger else DiscordOnline
                                    )
                                }
                                Icon(
                                    imageVector = if (showPermissionAuditPanel) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showPermissionAuditPanel) "Collapse audit" else "Expand audit",
                                    tint = DiscordTextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (showPermissionAuditPanel && auditReport != null) {
                            if (auditReport.findings.isEmpty()) {
                                Surface(color = DiscordRail, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "No risky @everyone grants or exposed private channels detected.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DiscordOnline,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    auditReport.findings.take(10).forEach { finding ->
                                        val sevColor = when (finding.severity) {
                                            AuditSeverity.HIGH -> DiscordDanger
                                            AuditSeverity.MEDIUM -> DiscordBlurple
                                            AuditSeverity.INFO -> DiscordCyan
                                        }
                                        Surface(color = DiscordRail, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = finding.title,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = DiscordTextPrimary,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    StatusPill(label = finding.severity.label, color = sevColor)
                                                }
                                                Text(
                                                    text = finding.detail,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = DiscordTextSecondary
                                                )
                                                val targetChId = finding.targetChannelId
                                                if (finding.canHideFromEveryone && !targetChId.isNullOrBlank()) {
                                                    OutlinedButton(
                                                        onClick = { onHideChannelFromEveryone(targetChId) },
                                                        shape = RoundedCornerShape(10.dp),
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("audit_hide_everyone_$targetChId")
                                                    ) {
                                                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = DiscordDanger, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("Hide from @everyone", color = DiscordDanger)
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
            }

            // Live Discord Audit Log & Scheduled Events
            item {
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showAuditAndEventsPanel = !showAuditAndEventsPanel
                            if (showAuditAndEventsPanel) {
                                if (inspectorState.auditLogs.isEmpty()) onFetchAuditLogs()
                                if (inspectorState.scheduledEvents.isEmpty()) onFetchScheduledEvents()
                            }
                        }
                        .testTag("inspector_audit_and_events_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Timer, contentDescription = "Audit log and scheduled events", tint = DiscordCyan, modifier = Modifier.size(18.dp))
                                Column {
                                    Text("Audit Log & Scheduled Events", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                                    Text(
                                        text = "${inspectorState.auditLogs.size} audit entries • ${inspectorState.scheduledEvents.size} events",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DiscordTextMuted
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showAuditAndEventsPanel) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (showAuditAndEventsPanel) "Collapse audit logs and events" else "Expand audit logs and events",
                                tint = DiscordTextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (showAuditAndEventsPanel) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onFetchAuditLogs,
                                    enabled = !inspectorState.isLoadingAuditLogs,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("inspector_refresh_audit_log")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (inspectorState.isLoadingAuditLogs) "Loading..." else "Audit Log")
                                }
                                OutlinedButton(
                                    onClick = onFetchScheduledEvents,
                                    enabled = !inspectorState.isLoadingScheduledEvents,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("inspector_refresh_events")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (inspectorState.isLoadingScheduledEvents) "Loading..." else "Events")
                                }
                            }

                            if (inspectorState.scheduledEvents.isNotEmpty()) {
                                Text("Scheduled Events", style = MaterialTheme.typography.labelLarge, color = DiscordCyan)
                                inspectorState.scheduledEvents.take(8).forEach { ev ->
                                    Surface(color = DiscordRail, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(ev.name, style = MaterialTheme.typography.labelLarge, color = DiscordTextPrimary)
                                                Text(
                                                    text = "${ev.scheduledStartTime} • ${ev.location.ifBlank { ev.channelId.ifBlank { "Server" } }} • ${ev.userCount} going",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = DiscordTextMuted,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { onCancelScheduledEvent(ev.id) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("inspector_cancel_event_${ev.id}")
                                            ) {
                                                Text("Cancel", color = DiscordDanger)
                                            }
                                        }
                                    }
                                }
                            }

                            if (inspectorState.auditLogs.isNotEmpty()) {
                                Text("Recent Audit Entries", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                                inspectorState.auditLogs.take(10).forEach { entry ->
                                    Surface(color = DiscordRail, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(entry.actionLabel, style = MaterialTheme.typography.labelLarge, color = DiscordTextPrimary)
                                            Text(
                                                text = "Actor ${entry.userId.ifBlank { "unknown" }} -> Target ${entry.targetId.ifBlank { "n/a" }}${if (entry.reason.isNotBlank()) " • ${entry.reason}" else ""}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DiscordTextMuted,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            } else if (!inspectorState.isLoadingAuditLogs && !inspectorState.isLoadingScheduledEvents && inspectorState.scheduledEvents.isEmpty()) {
                                Text(
                                    text = "Tap Audit Log or Events above to inspect live Discord records.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DiscordTextMuted
                                )
                            }
                        }
                    }
                }
            }

            if (inspectorState.roles.isNotEmpty()) {
                item {
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Server Roles", style = MaterialTheme.typography.titleSmall, color = DiscordTextSecondary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                inspectorState.roles.take(24).forEach { role ->
                                    val dotColor = if (role.color != 0) Color(0xFF000000L or role.color.toLong()) else DiscordTextMuted
                                    Surface(
                                        color = DiscordRail,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor)
                                            )
                                            Text(role.name, style = MaterialTheme.typography.labelMedium, color = DiscordTextPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uncategorized.isNotEmpty()) {
                item {
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Top-Level Channels (tap to manage)", style = MaterialTheme.typography.labelLarge, color = DiscordTextMuted)
                            uncategorized.forEach { ch ->
                                ChannelMapRow(
                                    ch = ch,
                                    onClick = { editingChannel = ch },
                                    onDelete = { onQuickDeleteChannel(ch.id) }
                                )
                            }
                        }
                    }
                }
            }

            items(categories, key = { it.id }) { cat ->
                val children = nonCategories.filter { it.parentId == cat.id }
                if (channelSearch.isBlank() || children.isNotEmpty()) {
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(16.dp))
                                    Text(cat.name.uppercase(), style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                                }
                                IconButton(onClick = { onQuickDeleteChannel(cat.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete category", tint = DiscordDanger, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (children.isEmpty()) {
                                Text("Empty category", style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted, modifier = Modifier.padding(start = 8.dp))
                            } else {
                                children.forEach { ch ->
                                    ChannelMapRow(
                                        ch = ch,
                                        onClick = { editingChannel = ch },
                                        onDelete = { onQuickDeleteChannel(ch.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingChannel?.let { ch ->
        ChannelManageSheet(
            channel = ch,
            recentMessages = inspectorState.channelMessages,
            isLoadingFeed = inspectorState.isLoadingChannelFeed,
            onDismiss = { editingChannel = null },
            onSaveDetails = { name, topic, slowmode ->
                onUpdateChannelDetails(ch.id, name, topic, slowmode)
                editingChannel = null
            },
            onSetLock = { lock ->
                onSetChannelLock(ch.id, lock)
                editingChannel = null
            },
            onClone = {
                onCloneChannel(ch)
                editingChannel = null
            },
            onQuickSend = { msg ->
                onSendQuickChannelMessage(ch.id, msg)
            },
            onLoadFeed = { onFetchChannelFeed(ch.id) },
            onPurgeRecent = { onPurgeChannelRecent(ch.id, 10) },
            onCreateWebhook = {
                onCreateOrImportChannelWebhook(ch.id, ch.name, true)
                editingChannel = null
            },
            onCopyId = {
                clipboard.setText(AnnotatedString(ch.id))
            },
            onDelete = {
                onQuickDeleteChannel(ch.id)
                editingChannel = null
            }
        )
    }

    nickMemberTarget?.let { member ->
        var nickInput by remember(member.userId) { mutableStateOf(member.displayName) }
        AlertDialog(
            onDismissRequest = { nickMemberTarget = null },
            containerColor = DiscordSurface,
            title = { Text("Nickname • @${member.username}", color = DiscordTextPrimary) },
            text = {
                RukaField(
                    value = nickInput,
                    onValueChange = { nickInput = it },
                    label = "Server Nickname (blank resets)",
                    placeholder = member.username
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSetMemberNickname(member, nickInput)
                        nickMemberTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { nickMemberTarget = null }) { Text("Cancel") }
            }
        )
    }

    confirmBanTarget?.let { member ->
        AlertDialog(
            onDismissRequest = { confirmBanTarget = null },
            containerColor = DiscordSurface,
            title = { Text("Ban @${member.username}?", color = DiscordDanger) },
            text = { Text("This immediately bans ${member.displayName.ifBlank { member.username }} from the server.", color = DiscordTextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onBanMember(member)
                        confirmBanTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordDanger)
                ) { Text("Ban Member") }
            },
            dismissButton = {
                TextButton(onClick = { confirmBanTarget = null }) { Text("Cancel") }
            }
        )
    }

    activeMemberRoleTarget?.let { member ->
        val latestMember = inspectorState.members.firstOrNull { it.userId == member.userId } ?: member
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeMemberRoleTarget = null },
            sheetState = sheetState,
            containerColor = DiscordSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Manage Roles • @${latestMember.username}", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                Text("Tap any role below to assign or remove it live.", style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    inspectorState.roles.filter { it.name != "@everyone" }.forEach { role ->
                        val assigned = latestMember.roleIds.contains(role.id)
                        FilterChip(
                            selected = assigned,
                            onClick = { onToggleMemberRole(latestMember, role.id) },
                            label = { Text(role.name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showCreateChannel) {
        var name by remember { mutableStateOf("") }
        var chType by remember { mutableIntStateOf(0) }
        var parentId by remember { mutableStateOf<String?>(null) }
        var showParentMenu by remember { mutableStateOf(false) }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreateChannel = false },
            sheetState = sheetState,
            containerColor = DiscordSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Create Discord Channel", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                RukaField(value = name, onValueChange = { name = it }, label = "Channel / Category Name", placeholder = "memes")
                Text("Channel Type", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Text", 2 to "Voice", 4 to "Category", 5 to "News", 15 to "Forum").forEach { (code, label) ->
                        FilterChip(
                            selected = chType == code,
                            onClick = { chType = code },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                if (chType != 4 && categories.isNotEmpty()) {
                    Box {
                        val parentLabel = categories.firstOrNull { it.id == parentId }?.name ?: "None (Top Level)"
                        InspectorSelectorRow(label = "Category: $parentLabel", onClick = { showParentMenu = true })
                        DropdownMenu(expanded = showParentMenu, onDismissRequest = { showParentMenu = false }) {
                            DropdownMenuItem(text = { Text("None (Top Level)") }, onClick = { parentId = null; showParentMenu = false })
                            categories.forEach { cat ->
                                DropdownMenuItem(text = { Text(cat.name) }, onClick = { parentId = cat.id; showParentMenu = false })
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        onQuickCreateChannel(name, chType, if (chType == 4) null else parentId)
                        showCreateChannel = false
                    },
                    enabled = name.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Create Now") }
            }
        }
    }

    if (showCreateRole) {
        var roleName by remember { mutableStateOf("") }
        var colorInt by remember { mutableIntStateOf(0x5865F2) }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreateRole = false },
            sheetState = sheetState,
            containerColor = DiscordSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Create Discord Role", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                RukaField(value = roleName, onValueChange = { roleName = it }, label = "Role Name", placeholder = "VIP Member")
                Text("Role Color", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EmbedPresetColors.forEach { hex ->
                        val picked = colorInt == hex
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF000000L or hex.toLong()))
                                .border(if (picked) 2.5.dp else 1.dp, if (picked) Color.White else DiscordDivider, CircleShape)
                                .clickable { colorInt = hex }
                        )
                    }
                }
                Button(
                    onClick = {
                        onQuickCreateRole(roleName, colorInt)
                        showCreateRole = false
                    },
                    enabled = roleName.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Create Role") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ChannelManageSheet(
    channel: DiscordChannelInfo,
    recentMessages: List<DiscordChannelMessage>,
    isLoadingFeed: Boolean,
    onDismiss: () -> Unit,
    onSaveDetails: (String, String, Int) -> Unit,
    onSetLock: (Boolean) -> Unit,
    onClone: () -> Unit,
    onQuickSend: (String) -> Unit,
    onLoadFeed: () -> Unit,
    onPurgeRecent: () -> Unit,
    onCreateWebhook: () -> Unit,
    onCopyId: () -> Unit,
    onDelete: () -> Unit
) {
    var name by remember(channel.id) { mutableStateOf(channel.name) }
    var topic by remember(channel.id) { mutableStateOf(channel.topic.orEmpty()) }
    var slowmode by remember(channel.id) { mutableIntStateOf(0) }
    var quickMsg by remember(channel.id) { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(channel.id) {
        if (channel.type == 0 || channel.type == 5) {
            onLoadFeed()
        }
    }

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
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("#${channel.name}", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                IconButton(onClick = onCopyId) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy channel ID", tint = DiscordCyan)
                }
            }
            RukaField(value = name, onValueChange = { name = it }, label = "Channel Name")
            RukaField(value = topic, onValueChange = { topic = it }, label = "Channel Topic", singleLine = false, minLines = 2)
            Text("Slowmode Cooldown", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Off", 5 to "5s", 15 to "15s", 60 to "1m", 300 to "5m").forEach { (sec, label) ->
                    FilterChip(
                        selected = slowmode == sec,
                        onClick = { slowmode = sec },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DiscordBlurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
            Button(
                onClick = { onSaveDetails(name, topic, slowmode) },
                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Apply Channel Changes") }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onSetLock(true) }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Lock")
                }
                OutlinedButton(onClick = { onSetLock(false) }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Unlock")
                }
                OutlinedButton(onClick = onClone, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.FileCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clone")
                }
            }

            if (channel.type == 0 || channel.type == 5) {
                OutlinedButton(
                    onClick = onCreateWebhook,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create / Import Webhook to Studio", color = DiscordCyan)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RukaField(
                        value = quickMsg,
                        onValueChange = { quickMsg = it },
                        label = "",
                        placeholder = "Quick post into #${channel.name}...",
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onQuickSend(quickMsg)
                            quickMsg = ""
                        },
                        enabled = quickMsg.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordOnline),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send quick message")
                    }
                }

                // Live Recent Messages Feed + Purge
                Surface(
                    color = DiscordRail,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Recent Messages", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = onLoadFeed, enabled = !isLoadingFeed) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Load", color = DiscordCyan)
                                }
                                TextButton(onClick = onPurgeRecent) {
                                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = DiscordDanger, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Purge 10", color = DiscordDanger)
                                }
                            }
                        }
                        when {
                            isLoadingFeed -> Text("Fetching channel feed...", style = MaterialTheme.typography.bodySmall, color = DiscordCyan)
                            recentMessages.isEmpty() -> Text("No recent messages loaded.", style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
                            else -> {
                                recentMessages.take(8).forEach { m ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = if (m.isBot) "${m.authorName} [BOT]" else m.authorName,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (m.isBot) DiscordBlurple else DiscordCyan
                                        )
                                        Text(
                                            text = m.content.ifBlank { "[embed/attachment]" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DiscordTextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onDelete,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = DiscordDanger),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Delete Channel")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ChannelMapRow(
    ch: DiscordChannelInfo,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val icon = when (ch.type) {
        2, 13 -> Icons.Rounded.VolumeUp
        15 -> Icons.Rounded.Forum
        else -> Icons.Rounded.Tag
    }
    Surface(
        color = DiscordRail,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = DiscordTextMuted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ch.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DiscordTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!ch.topic.isNullOrBlank()) {
                    Text(
                        text = ch.topic,
                        style = MaterialTheme.typography.labelSmall,
                        color = DiscordTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete channel", tint = DiscordDanger, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = DiscordTextSecondary,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AutoModSection(
    bot: BotProfileEntity,
    channels: List<DiscordChannelInfo>,
    modRules: List<ModRuleEntity>,
    onToggleAutoMod: (Boolean) -> Unit,
    onSelectModLogChannel: (String) -> Unit,
    onAddRule: (String, ModTriggerType, String, ModActionType, String) -> Unit,
    onAddStarterPack: () -> Unit,
    onToggleRule: (ModRuleEntity) -> Unit,
    onDeleteRule: (Long) -> Unit
) {
    var showAddSheet by remember { mutableStateOf(false) }
    var showLogChannelMenu by remember { mutableStateOf(false) }
    var simSample by remember { mutableStateOf("") }
    val simResult = remember(simSample, modRules) {
        if (simSample.isBlank()) null else AutoModRuleEvaluator.findTriggeredRule(modRules, simSample, 1)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Live Auto-Moderation Shield", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                            Text(
                                text = "Evaluates keywords, invites, caps, spam, mass-mentions, scam links & regex",
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextMuted
                            )
                        }
                        Switch(checked = bot.autoModEnabled, onCheckedChange = onToggleAutoMod)
                    }
                    if (channels.isNotEmpty()) {
                        Box {
                            val selectedName = channels.firstOrNull { it.id == bot.modLogChannelId }?.name
                            InspectorSelectorRow(
                                label = selectedName?.let { "Post Mod Logs To: #$it" } ?: "Post Mod Logs To: Disabled",
                                onClick = { showLogChannelMenu = true }
                            )
                            DropdownMenu(expanded = showLogChannelMenu, onDismissRequest = { showLogChannelMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Disabled (App Logs Only)") },
                                    onClick = {
                                        onSelectModLogChannel("")
                                        showLogChannelMenu = false
                                    }
                                )
                                channels.forEach { ch ->
                                    DropdownMenuItem(
                                        text = { Text("#${ch.name}") },
                                        onClick = {
                                            onSelectModLogChannel(ch.id)
                                            showLogChannelMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Live Auto-Mod Simulator
        item {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Live Auto-Mod Simulator", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                    RukaField(
                        value = simSample,
                        onValueChange = { simSample = it },
                        label = "",
                        placeholder = "Type a test message (e.g. free nitro discord.gg/abc)...",
                        modifier = Modifier.testTag("automod_simulator_input")
                    )
                    if (simSample.isNotBlank()) {
                        Surface(
                            color = if (simResult != null) DiscordDanger.copy(alpha = 0.16f) else DiscordOnline.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (simResult != null) {
                                    "BLOCKED by \"${simResult.name}\" (${simResult.triggerType} -> ${simResult.actionType})"
                                } else {
                                    "ALLOWED — No enabled rules matched this message."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (simResult != null) DiscordDanger else DiscordOnline,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showAddSheet = true },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Rule")
                }
                OutlinedButton(
                    onClick = onAddStarterPack,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Starter Pack")
                }
            }
        }

        if (modRules.isEmpty()) {
            item {
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = DiscordTextMuted, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No moderation rules yet", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                        Text(
                            "Tap Starter Pack for instant invite, caps & spam protection, or craft custom Regex/Keyword rules.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscordTextMuted
                        )
                    }
                }
            }
        } else {
            items(modRules, key = { it.id }) { rule ->
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.name, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                            Text(
                                text = "${rule.triggerType} • Pattern: ${rule.pattern.ifBlank { "Auto" }} -> ${rule.actionType}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextMuted
                            )
                        }
                        Switch(checked = rule.isEnabled, onCheckedChange = { onToggleRule(rule) })
                        IconButton(onClick = { onDeleteRule(rule.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete rule", tint = DiscordDanger)
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        AddModRuleSheet(
            onDismiss = { showAddSheet = false },
            onSave = { name, trigger, pattern, action, reason ->
                onAddRule(name, trigger, pattern, action, reason)
                showAddSheet = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddModRuleSheet(
    onDismiss: () -> Unit,
    onSave: (String, ModTriggerType, String, ModActionType, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var trigger by remember { mutableStateOf(ModTriggerType.KEYWORD) }
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(ModActionType.WARN) }
    var reason by remember { mutableStateOf("Please follow server rules.") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DiscordSurface,
        contentColor = DiscordTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("New Moderation Rule", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
            RukaField(value = name, onValueChange = { name = it }, label = "Rule Name", placeholder = "No Discord Invites")
            Text("Trigger", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModTriggerType.entries.forEach { t ->
                    FilterChip(
                        selected = trigger == t,
                        onClick = { trigger = t },
                        label = { Text(t.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DiscordBlurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
            RukaField(
                value = pattern,
                onValueChange = { pattern = it },
                label = "Pattern / Threshold",
                placeholder = trigger.placeholder
            )
            Text("Action", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModActionType.entries.forEach { a ->
                    FilterChip(
                        selected = action == a,
                        onClick = { action = a },
                        label = { Text(a.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DiscordBlurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
            RukaField(
                value = reason,
                onValueChange = { reason = it },
                label = "Moderation Reason"
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("Cancel") }
                Button(
                    onClick = { onSave(name, trigger, pattern, action, reason) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                    modifier = Modifier.weight(1f)
                ) { Text("Add Rule") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlashCommandSection(
    commands: List<SlashCommandEntity>,
    onAddCommand: (String, String, SlashResponseMode, String, Boolean) -> Unit,
    onSyncCommand: (SlashCommandEntity) -> Unit,
    onSyncAllCommands: () -> Unit,
    onDeleteCommand: (Long) -> Unit
) {
    var showAdd by remember { mutableStateOf(false) }
    var selectedPreset by remember { mutableStateOf<SlashCommandPreset?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        selectedPreset = null
                        showAdd = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Command")
                }
                if (commands.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onSyncAllCommands,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sync All")
                    }
                }
            }
        }

        // 1-Tap Slash Command Presets
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("1-Tap Slash Presets", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(BuiltInSlashPresets) { preset ->
                        Surface(
                            color = DiscordSurface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.clickable {
                                selectedPreset = preset
                                showAdd = true
                            }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text("/${preset.commandName}", style = MaterialTheme.typography.titleSmall, color = DiscordCyan)
                                Text(preset.description, style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted)
                            }
                        }
                    }
                }
            }
        }

        if (commands.isEmpty()) {
            item {
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, tint = DiscordTextMuted, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No slash commands configured", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                        Text(
                            "Tap a preset above or craft /ask, /roast, /tldr with {user}, {server}, {channel}, {input} placeholders.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscordTextMuted
                        )
                    }
                }
            }
        } else {
            items(commands, key = { it.id }) { cmd ->
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("/${cmd.commandName}", style = MaterialTheme.typography.titleMedium, color = DiscordCyan)
                                StatusPill(
                                    label = if (cmd.isSyncedToDiscord) "SYNCED" else "LOCAL",
                                    color = if (cmd.isSyncedToDiscord) DiscordOnline else DiscordTextMuted
                                )
                            }
                            Text(cmd.description, style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                        }
                        IconButton(onClick = { onSyncCommand(cmd) }) {
                            Icon(Icons.Rounded.Sync, contentDescription = "Sync command to Discord", tint = DiscordBlurple)
                        }
                        IconButton(onClick = { onDeleteCommand(cmd.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete command", tint = DiscordDanger)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        val preset = selectedPreset
        var cmdName by remember(preset) { mutableStateOf(preset?.commandName ?: "ask") }
        var desc by remember(preset) { mutableStateOf(preset?.description ?: "Ask Ruka anything") }
        var mode by remember(preset) { mutableStateOf(preset?.mode ?: SlashResponseMode.AI_PROMPT) }
        var body by remember(preset) {
            mutableStateOf(
                preset?.promptOrBody
                    ?: "Answer {user}'s question in {server} using your signature personality: {input}"
            )
        }
        var syncNow by remember { mutableStateOf(true) }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { showAdd = false },
            sheetState = sheetState,
            containerColor = DiscordSurface,
            contentColor = DiscordTextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("New Slash Command", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                RukaField(value = cmdName, onValueChange = { cmdName = it }, label = "Command Name (no slash)")
                RukaField(value = desc, onValueChange = { desc = it }, label = "Description")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SlashResponseMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                RukaField(
                    value = body,
                    onValueChange = { body = it },
                    label = if (mode == SlashResponseMode.AI_PROMPT) "AI Instruction" else "Static Reply",
                    singleLine = false,
                    minLines = 2
                )
                Text(
                    "Variables: {user}, {server}, {channel}, {input}",
                    style = MaterialTheme.typography.labelSmall,
                    color = DiscordCyan
                )
                ToggleRow("Register on Discord immediately", syncNow) { syncNow = it }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showAdd = false },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Cancel") }
                    Button(
                        onClick = {
                            onAddCommand(cmdName, desc, mode, body, syncNow)
                            showAdd = false
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                        modifier = Modifier.weight(1f)
                    ) { Text("Save") }
                }
            }
        }
    }
}

@Composable
private fun SandboxChatSection(
    bot: BotProfileEntity,
    inspectorState: BotInspectorState,
    onSend: (String) -> Unit,
    onClear: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var simulateAsAdmin by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(inspectorState.sandboxMessages.size, inspectorState.isSandboxThinking) {
        if (inspectorState.sandboxMessages.isNotEmpty()) {
            listState.animateScrollToItem(inspectorState.sandboxMessages.lastIndex)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Surface(color = DiscordRail, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Test ${bot.name}'s live AI & personality",
                    style = MaterialTheme.typography.bodySmall,
                    color = DiscordTextSecondary,
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = simulateAsAdmin,
                    onClick = { simulateAsAdmin = !simulateAsAdmin },
                    label = { Text(if (simulateAsAdmin) "As Admin" else "As Member") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DiscordBlurple,
                        selectedLabelColor = Color.White
                    )
                )
                TextButton(onClick = onClear) {
                    Text("Clear", color = DiscordCyan)
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (inspectorState.sandboxMessages.isEmpty()) {
                item {
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Say hello to ${bot.name} below or tap a quick test prompt to preview its live AI response, tone, and latency.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DiscordTextMuted,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(inspectorState.sandboxMessages, key = { it.id }) { msg ->
                    var showReasoning by remember(msg.id) { mutableStateOf(false) }
                    val formatted = remember(msg.text, msg.isUser) {
                        if (msg.isUser) null else formatDiscordMarkdown(msg.text)
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
                    ) {
                        Surface(
                            color = if (msg.isUser) DiscordBlurple else DiscordSurface,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!msg.isUser && msg.reasoningText.isNotBlank()) {
                                    Surface(
                                        color = DiscordRail,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showReasoning = !showReasoning }
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Icon(Icons.Rounded.Psychology, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(14.dp))
                                                    Text("Reasoning Trace", style = MaterialTheme.typography.labelMedium, color = DiscordCyan)
                                                }
                                                Icon(
                                                    imageVector = if (showReasoning) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                    contentDescription = "Toggle reasoning",
                                                    tint = DiscordTextMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            if (showReasoning) {
                                                Text(msg.reasoningText, style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                                            }
                                        }
                                    }
                                }
                                if (formatted != null) {
                                    Text(
                                        text = formatted,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DiscordTextPrimary
                                    )
                                } else {
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White
                                    )
                                }
                                if (!msg.isUser && msg.providerLabel != null) {
                                    Text(
                                        text = "${msg.providerLabel} • ${msg.latencyMs ?: 0}ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DiscordTextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (inspectorState.isSandboxThinking) {
                item {
                    Text(
                        text = "${bot.name} is thinking...",
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordCyan
                    )
                }
            }
        }

        val quickStarters = remember {
            listOf("Hey! Introduce yourself", "Roast my Discord server setup", "Write a hype welcome line", "Summarize today's rules")
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(quickStarters) { starter ->
                FilterChip(
                    selected = false,
                    onClick = {
                        val payload = if (simulateAsAdmin) "[Server Admin]: $starter" else starter
                        onSend(payload)
                    },
                    label = { Text(starter) }
                )
            }
        }

        Surface(
            color = DiscordRail,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Message ${bot.name}...", color = DiscordTextMuted) },
                    singleLine = true,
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
                        .testTag("sandbox_input")
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (input.isNotBlank()) {
                            val payload = if (simulateAsAdmin) "[Server Admin]: $input" else input
                            onSend(payload)
                            input = ""
                        }
                    },
                    enabled = !inspectorState.isSandboxThinking,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (input.isNotBlank()) DiscordBlurple else DiscordSurfaceElevated)
                        .testTag("sandbox_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send sandbox message",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
