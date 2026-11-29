package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.AiProviderKeyEntity
import com.example.data.local.BotProfileEntity
import com.example.data.local.PersonaEntity
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.BotRole
import com.example.domain.model.GatewayTelemetry
import com.example.domain.model.PresenceType
import com.example.ui.components.ModelSelectorSheet
import com.example.ui.components.ProviderBadgeChip
import com.example.ui.components.RukaField
import com.example.ui.components.StatusPill
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotsScreen(
    bots: List<BotProfileEntity>,
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    activeGatewayIds: Set<Long>,
    onOpenBot: (Long) -> Unit,
    onToggleGateway: (BotProfileEntity) -> Unit,
    onCreateBot: (
        name: String,
        token: String,
        role: String,
        presenceType: String,
        presenceText: String,
        providerKeyId: Long?,
        modelId: String,
        personaId: Long,
        verifyFirst: Boolean
    ) -> Unit,
    onGoToVault: () -> Unit,
    liveModelsByProvider: Map<String, List<AiModelOption>> = emptyMap(),
    onFetchModelsForKey: (Long, (List<AiModelOption>, String?) -> Unit) -> Unit = { _, _ -> },
    onDuplicateBot: (BotProfileEntity) -> Unit = {},
    onBuildInviteUrl: (BotProfileEntity) -> String = { "" },
    gatewayTelemetry: Map<Long, GatewayTelemetry> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var showCreateSheet by remember { mutableStateOf(false) }
    var pendingStartBot by remember { mutableStateOf<BotProfileEntity?>(null) }
    var fleetFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingStartBot?.let { onToggleGateway(it) }
        pendingStartBot = null
    }

    val filteredBots = remember(bots, activeGatewayIds, fleetFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        bots.filter { b ->
            val live = activeGatewayIds.contains(b.id) || b.isOnline
            val tabOk = when (fleetFilter) {
                "LIVE" -> live
                "OFFLINE" -> !live
                else -> true
            }
            val searchOk = q.isBlank() ||
                b.name.lowercase().contains(q) ||
                b.watchedGuildName.lowercase().contains(q) ||
                b.assignedModelId.lowercase().contains(q) ||
                b.role.lowercase().contains(q)
            tabOk && searchOk
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (bots.isNotEmpty()) {
                item {
                    val liveCount = bots.count { activeGatewayIds.contains(it.id) || it.isOnline }
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FleetStatItem(label = "Fleet", value = "${bots.size}", accent = DiscordBlurple)
                            FleetStatItem(label = "Live", value = "$liveCount", accent = DiscordOnline)
                            FleetStatItem(label = "AI Keys", value = "${providerKeys.size}", accent = DiscordCyan)
                            FleetStatItem(label = "Personas", value = "${personas.size}", accent = DiscordTextPrimary)
                        }
                    }
                }

                item {
                    RukaField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "",
                        placeholder = "Search bots by name, server, role, or model...",
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiscordTextMuted) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear search", tint = DiscordTextMuted)
                                }
                            }
                        },
                        modifier = Modifier.testTag("bots_search_input")
                    )
                }

                item {
                    val liveCount = bots.count { activeGatewayIds.contains(it.id) || it.isOnline }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            "ALL" to "All (${bots.size})",
                            "LIVE" to "Live ($liveCount)",
                            "OFFLINE" to "Offline (${bots.size - liveCount})"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = fleetFilter == key,
                                onClick = { fleetFilter = key },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DiscordBlurple,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }

            if (bots.isEmpty()) {
                item {
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(DiscordBlurple.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SmartToy,
                                    contentDescription = null,
                                    tint = DiscordBlurple,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "No Discord Bots Yet",
                                style = MaterialTheme.typography.titleLarge,
                                color = DiscordTextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Add your Discord Bot Token to talk to Ruka right inside your Discord server, automate moderation, and register slash commands.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DiscordTextSecondary
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Button(
                                onClick = { showCreateSheet = true },
                                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("empty_create_bot_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connect Discord Bot")
                            }
                        }
                    }
                }
            } else {
                items(filteredBots, key = { it.id }) { bot ->
                    val isLive = activeGatewayIds.contains(bot.id) || bot.isOnline
                    val boundKey = providerKeys.firstOrNull { it.id == bot.assignedProviderKeyId }
                    val boundPersona = personas.firstOrNull { it.id == bot.personaId }
                    val inviteUrl = remember(bot.id, bot.applicationId, bot.discordUserId) { onBuildInviteUrl(bot) }
                    BotRosterCard(
                        bot = bot,
                        isLive = isLive,
                        telemetry = gatewayTelemetry[bot.id],
                        boundKey = boundKey,
                        boundPersona = boundPersona,
                        inviteUrl = inviteUrl,
                        onClick = { onOpenBot(bot.id) },
                        onDuplicate = { onDuplicateBot(bot) },
                        onCopyInvite = {
                            if (inviteUrl.isNotBlank()) clipboard.setText(AnnotatedString(inviteUrl))
                        },
                        onToggleLive = {
                            if (!isLive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                pendingStartBot = bot
                                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onToggleGateway(bot)
                            }
                        }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateSheet = true },
            containerColor = DiscordBlurple,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_bot_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add Discord Bot")
        }
    }

    if (showCreateSheet) {
        CreateBotSheet(
            providerKeys = providerKeys,
            personas = personas,
            liveModelsByProvider = liveModelsByProvider,
            onDismiss = { showCreateSheet = false },
            onGoToVault = {
                showCreateSheet = false
                onGoToVault()
            },
            onFetchModelsForKey = onFetchModelsForKey,
            onSave = { name, token, role, presenceType, presenceText, keyId, modelId, personaId, verify ->
                onCreateBot(name, token, role, presenceType, presenceText, keyId, modelId, personaId, verify)
                showCreateSheet = false
            }
        )
    }
}

@Composable
private fun FleetStatItem(label: String, value: String, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = accent)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted)
    }
}

@Composable
private fun BotRosterCard(
    bot: BotProfileEntity,
    isLive: Boolean,
    telemetry: GatewayTelemetry?,
    boundKey: AiProviderKeyEntity?,
    boundPersona: PersonaEntity?,
    inviteUrl: String,
    onClick: () -> Unit,
    onDuplicate: () -> Unit,
    onCopyInvite: () -> Unit,
    onToggleLive: () -> Unit
) {
    val roleEnum = runCatching { BotRole.valueOf(bot.role) }.getOrDefault(BotRole.CHATBOT)
    val providerEnum = boundKey?.let {
        runCatching { AiProviderType.valueOf(it.providerType) }.getOrNull()
    }

    Surface(
        color = DiscordSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isLive) Modifier.border(1.5.dp, DiscordOnline.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .testTag("bot_card_${bot.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    if (bot.avatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = bot.avatarUrl,
                            contentDescription = "${bot.name} avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(DiscordRail)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(DiscordBlurple.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SmartToy,
                                contentDescription = "Bot icon",
                                tint = DiscordBlurple,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(if (isLive) DiscordOnline else DiscordTextMuted)
                            .border(2.5.dp, DiscordSurface, CircleShape)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = bot.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = DiscordTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (bot.discordUserId.isNotBlank()) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = "Verified Discord Bot",
                                tint = DiscordCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = bot.watchedGuildName.ifBlank { "Tap to configure server & rules" },
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Switch(
                    checked = isLive,
                    onCheckedChange = { onToggleLive() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = DiscordOnline,
                        uncheckedThumbColor = DiscordTextMuted,
                        uncheckedTrackColor = DiscordRail
                    ),
                    modifier = Modifier.testTag("bot_live_switch_${bot.id}")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(label = roleEnum.label, color = Color(roleEnum.badgeHex))
                if (providerEnum != null && boundKey != null) {
                    ProviderBadgeChip(provider = providerEnum)
                    Text(
                        text = bot.assignedModelId.ifBlank { boundKey.defaultModel },
                        style = MaterialTheme.typography.labelMedium,
                        color = DiscordTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text(
                        text = "No AI key bound",
                        style = MaterialTheme.typography.labelMedium,
                        color = DiscordTextMuted,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (boundPersona != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = DiscordBlurple, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(boundPersona.name, style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                    }
                }
                if (bot.allowDiscordAdminAgent) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Forum, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Discord Chat Control", style = MaterialTheme.typography.bodySmall, color = DiscordCyan)
                    }
                }
                if (bot.autoModEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = DiscordOnline, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Auto-Mod", style = MaterialTheme.typography.bodySmall, color = DiscordOnline)
                    }
                }
            }

            if (isLive && telemetry != null) {
                Surface(
                    color = DiscordRail,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            label = telemetry.pingMs?.let { "${it}ms ping" } ?: "WS Live",
                            color = DiscordOnline
                        )
                        Text(
                            text = "${telemetry.eventsHandled} events • ${telemetry.lastEvent}",
                            style = MaterialTheme.typography.labelSmall,
                            color = DiscordTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDuplicate,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("duplicate_bot_${bot.id}")
                ) {
                    Icon(Icons.Rounded.FileCopy, contentDescription = null, tint = DiscordTextSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Duplicate", style = MaterialTheme.typography.labelMedium, color = DiscordTextSecondary)
                }
                if (inviteUrl.isNotBlank()) {
                    TextButton(
                        onClick = onCopyInvite,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("copy_invite_${bot.id}")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy Invite", style = MaterialTheme.typography.labelMedium, color = DiscordCyan)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateBotSheet(
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    liveModelsByProvider: Map<String, List<AiModelOption>> = emptyMap(),
    onDismiss: () -> Unit,
    onGoToVault: () -> Unit,
    onFetchModelsForKey: (Long, (List<AiModelOption>, String?) -> Unit) -> Unit = { _, _ -> },
    onSave: (
        name: String,
        token: String,
        role: String,
        presenceType: String,
        presenceText: String,
        providerKeyId: Long?,
        modelId: String,
        personaId: Long,
        verifyFirst: Boolean
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(BotRole.CHATBOT) }
    var presenceText by remember { mutableStateOf("with Ruka") }
    var selectedKeyId by remember { mutableStateOf(providerKeys.firstOrNull()?.id) }
    var modelId by remember { mutableStateOf(providerKeys.firstOrNull()?.defaultModel.orEmpty()) }
    var selectedPersonaId by remember { mutableStateOf(personas.firstOrNull()?.id ?: 1L) }
    var verifyToken by remember { mutableStateOf(true) }
    var showKeyDropdown by remember { mutableStateOf(false) }
    var showPersonaDropdown by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }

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
            Text("Connect Discord Bot", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)

            RukaField(
                value = token,
                onValueChange = { token = it },
                label = "Discord Bot Token",
                placeholder = "Paste bot token from Discord Developer Portal",
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.testTag("create_bot_token_input")
            )

            RukaField(
                value = name,
                onValueChange = { name = it },
                label = "Display Name (optional — auto-fills on verify)",
                placeholder = "Ruka",
                modifier = Modifier.testTag("create_bot_name_input")
            )

            Surface(
                color = DiscordRail,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Verify token & fetch servers on save",
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordTextSecondary
                    )
                    Switch(checked = verifyToken, onCheckedChange = { verifyToken = it })
                }
            }

            Text("Role", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotRole.entries.forEach { role ->
                    FilterChip(
                        selected = selectedRole == role,
                        onClick = { selectedRole = role },
                        label = { Text(role.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DiscordBlurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            Text("AI Brain", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
            if (providerKeys.isEmpty()) {
                OutlinedButton(onClick = onGoToVault, modifier = Modifier.fillMaxWidth()) {
                    Text("No API keys yet — Add one in Vault")
                }
            } else {
                Box {
                    val activeKey = providerKeys.firstOrNull { it.id == selectedKeyId }
                    OutlinedButton(
                        onClick = { showKeyDropdown = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(activeKey?.let { "${it.label} (${it.providerType})" } ?: "Select AI Key")
                    }
                    DropdownMenu(expanded = showKeyDropdown, onDismissRequest = { showKeyDropdown = false }) {
                        providerKeys.forEach { k ->
                            DropdownMenuItem(
                                text = { Text("${k.label} • ${k.providerType}") },
                                onClick = {
                                    selectedKeyId = k.id
                                    modelId = k.defaultModel
                                    showKeyDropdown = false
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
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = "Model ID",
                        modifier = Modifier.weight(1f)
                    )
                    if (selectedKeyId != null) {
                        OutlinedButton(
                            onClick = { showModelPicker = true },
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Browse") }
                    }
                }
            }

            Box {
                val activePersona = personas.firstOrNull { it.id == selectedPersonaId }
                OutlinedButton(
                    onClick = { showPersonaDropdown = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Personality: ${activePersona?.name ?: "Ruka Core"}")
                }
                DropdownMenu(expanded = showPersonaDropdown, onDismissRequest = { showPersonaDropdown = false }) {
                    personas.forEach { p ->
                        DropdownMenuItem(
                            text = { Text(p.name) },
                            onClick = {
                                selectedPersonaId = p.id
                                showPersonaDropdown = false
                            }
                        )
                    }
                }
            }

            RukaField(
                value = presenceText,
                onValueChange = { presenceText = it },
                label = "Discord Status (Playing ...)"
            )

            Button(
                onClick = {
                    onSave(
                        name,
                        token,
                        selectedRole.name,
                        PresenceType.PLAYING.name,
                        presenceText,
                        selectedKeyId,
                        modelId,
                        selectedPersonaId,
                        verifyToken && token.isNotBlank()
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("confirm_create_bot_button")
            ) {
                Text(if (verifyToken && token.isNotBlank()) "Verify & Save Bot" else "Save Bot")
            }

            Spacer(Modifier.height(14.dp))
        }
    }

    val pickedKey = providerKeys.firstOrNull { it.id == selectedKeyId }
    if (showModelPicker && pickedKey != null) {
        val providerEnum = runCatching { AiProviderType.valueOf(pickedKey.providerType) }
            .getOrDefault(AiProviderType.OPENROUTER)
        ModelSelectorSheet(
            title = "${pickedKey.label} Models",
            provider = providerEnum,
            initialModels = liveModelsByProvider[providerEnum.name].orEmpty(),
            selectedModelId = modelId.ifBlank { pickedKey.defaultModel },
            onSelectModel = { modelId = it },
            onFetchLive = { cb -> onFetchModelsForKey(pickedKey.id, cb) },
            onDismiss = { showModelPicker = false }
        )
    }
}
