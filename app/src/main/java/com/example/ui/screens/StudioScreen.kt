package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AiProviderKeyEntity
import com.example.data.local.BotProfileEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.WebhookEntity
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.BuiltInStudioPresets
import com.example.domain.model.DiscordChannelInfo
import com.example.domain.model.DiscordEmbedDraft
import com.example.domain.model.DiscordRoleInfo
import com.example.domain.model.StudioAiImageMode
import com.example.ui.StudioDestinationMode
import com.example.ui.StudioState
import com.example.ui.components.DiscordEmbedPreviewCard
import com.example.ui.components.ModelSelectorSheet
import com.example.ui.components.RukaField
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordDivider
import com.example.ui.theme.DiscordIdle
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordSurfaceElevated
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary
import com.example.ui.theme.EmbedPresetColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    studioState: StudioState,
    webhooks: List<WebhookEntity>,
    bots: List<BotProfileEntity>,
    channels: List<DiscordChannelInfo>,
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    onDestinationModeChange: (StudioDestinationMode) -> Unit,
    onSelectWebhook: (Long) -> Unit,
    onSaveWebhook: (String, String, String, String) -> Unit,
    onDeleteWebhook: (Long) -> Unit,
    onSelectBot: (BotProfileEntity) -> Unit,
    onSelectChannel: (DiscordChannelInfo) -> Unit,
    onUpdateDraft: ((DiscordEmbedDraft) -> DiscordEmbedDraft) -> Unit,
    onAddField: () -> Unit,
    onUpdateField: (Long, String, String, Boolean) -> Unit,
    onRemoveField: (Long) -> Unit,
    onAiGenerate: (Long, Long, String, String, String, String, StudioAiImageMode, Boolean) -> Unit,
    onGeneratePollinationsImage: (String, Boolean) -> Unit = { _, _ -> },
    onSaveTemplate: (String, String) -> Unit,
    onImportJson: (String) -> Boolean,
    onExportJson: () -> String,
    onClearDraft: () -> Unit,
    onMultiBroadcast: (Set<Long>) -> Unit,
    onSchedulePost: (Int) -> Unit,
    onOpenQueue: () -> Unit,
    onDispatch: () -> Unit,
    roles: List<DiscordRoleInfo> = emptyList(),
    liveModelsByProvider: Map<String, List<AiModelOption>> = emptyMap(),
    onTogglePinAfterSend: (Boolean) -> Unit = {},
    onFetchModelsForKey: (Long, (List<AiModelOption>, String?) -> Unit) -> Unit = { _, _ -> },
    onUpdateWebhook: (WebhookEntity) -> Unit = {},
    onTestWebhook: (WebhookEntity) -> Unit = {},
    onGenerateAvatar: (String, (String) -> Unit) -> Unit = { _, _ -> },
    onCreateChannelWebhook: (BotProfileEntity, DiscordChannelInfo) -> Unit = { _, _ -> },
    onMoveField: (Long, Int) -> Unit = { _, _ -> },
    onDuplicateDraft: () -> Unit = {},
    onGoToVault: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current

    var showAddWebhook by remember { mutableStateOf(false) }
    var editingWebhook by remember { mutableStateOf<WebhookEntity?>(null) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showSaveTemplate by remember { mutableStateOf(false) }
    var showJsonSheet by remember { mutableStateOf(false) }
    var showScheduleSheet by remember { mutableStateOf(false) }
    var showMultiBroadcastSheet by remember { mutableStateOf(false) }
    var compactSubTab by remember { mutableIntStateOf(0) }

    val activeHook = webhooks.firstOrNull { it.id == studioState.selectedWebhookId } ?: webhooks.firstOrNull()
    val activeBot = bots.firstOrNull { it.id == studioState.selectedBotId }

    val previewBotName = when (studioState.destinationMode) {
        StudioDestinationMode.WEBHOOK -> activeHook?.defaultUsername?.ifBlank { activeHook.name } ?: "Ruka Webhook"
        StudioDestinationMode.BOT_CHANNEL -> activeBot?.name ?: "Ruka Bot"
    }
    val previewBotAvatar = when (studioState.destinationMode) {
        StudioDestinationMode.WEBHOOK -> activeHook?.defaultAvatarUrl
        StudioDestinationMode.BOT_CHANNEL -> activeBot?.avatarUrl
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 840.dp

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isWide) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                        SegmentedButton(
                            selected = compactSubTab == 0,
                            onClick = { compactSubTab = 0 },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            label = { Text("Write", maxLines = 1) },
                            modifier = Modifier.testTag("studio_compose_tab")
                        )
                        SegmentedButton(
                            selected = compactSubTab == 1,
                            onClick = { compactSubTab = 1 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            label = { Text("Preview", maxLines = 1) },
                            modifier = Modifier.testTag("studio_preview_tab")
                        )
                    }
                } else {
                    Text(
                        "Embed Studio & Live Preview",
                        style = MaterialTheme.typography.titleMedium,
                        color = DiscordTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    color = DiscordBlurple.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .clickable { showAiSheet = true }
                        .testTag("studio_ai_copilot_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = DiscordBlurple, modifier = Modifier.size(16.dp))
                        Text("Ruka AI", style = MaterialTheme.typography.labelLarge, color = DiscordTextPrimary)
                    }
                }

                IconButton(
                    onClick = { showScheduleSheet = true },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(DiscordSurface)
                        .testTag("studio_schedule_button")
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = "Schedule post", tint = DiscordCyan, modifier = Modifier.size(18.dp))
                }

                IconButton(
                    onClick = { showJsonSheet = true },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(DiscordSurface)
                        .testTag("studio_json_button")
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = "Import or Export JSON", tint = DiscordTextSecondary, modifier = Modifier.size(18.dp))
                }

                IconButton(
                    onClick = { showSaveTemplate = true },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(DiscordSurface)
                        .testTag("studio_save_template_button")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save template", tint = DiscordTextSecondary, modifier = Modifier.size(18.dp))
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    StudioEditorColumn(
                        studioState = studioState,
                        webhooks = webhooks,
                        bots = bots,
                        channels = channels,
                        roles = roles,
                        providerKeys = providerKeys,
                        personas = personas,
                        activeHook = activeHook,
                        activeBot = activeBot,
                        onDestinationModeChange = onDestinationModeChange,
                        onSelectWebhook = onSelectWebhook,
                        onShowAddWebhook = { showAddWebhook = true },
                        onShowEditWebhook = { editingWebhook = it },
                        onTestWebhook = onTestWebhook,
                        onCreateChannelWebhook = onCreateChannelWebhook,
                        onShowMultiBroadcast = { showMultiBroadcastSheet = true },
                        onDeleteWebhook = onDeleteWebhook,
                        onSelectBot = onSelectBot,
                        onSelectChannel = onSelectChannel,
                        onTogglePinAfterSend = onTogglePinAfterSend,
                        onUpdateDraft = onUpdateDraft,
                        onAddField = onAddField,
                        onUpdateField = onUpdateField,
                        onMoveField = onMoveField,
                        onRemoveField = onRemoveField,
                        onAiGenerate = onAiGenerate,
                        onOpenFullAiSheet = { showAiSheet = true },
                        onGoToVault = onGoToVault,
                        onSwitchToPreview = { compactSubTab = 1 },
                        onGeneratePollinationsImage = onGeneratePollinationsImage,
                        onDispatch = onDispatch,
                        modifier = Modifier.weight(1.1f)
                    )
                    Column(
                        modifier = Modifier
                            .weight(0.9f)
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Visibility, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Live Discord Render", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                        }
                        DiscordEmbedPreviewCard(
                            draft = studioState.draft,
                            botDisplayName = previewBotName,
                            botAvatarUrl = previewBotAvatar
                        )
                        DiscordPayloadMeterCard(draft = studioState.draft)
                    }
                }
            } else {
                if (compactSubTab == 0) {
                    StudioEditorColumn(
                        studioState = studioState,
                        webhooks = webhooks,
                        bots = bots,
                        channels = channels,
                        roles = roles,
                        providerKeys = providerKeys,
                        personas = personas,
                        activeHook = activeHook,
                        activeBot = activeBot,
                        onDestinationModeChange = onDestinationModeChange,
                        onSelectWebhook = onSelectWebhook,
                        onShowAddWebhook = { showAddWebhook = true },
                        onShowEditWebhook = { editingWebhook = it },
                        onTestWebhook = onTestWebhook,
                        onCreateChannelWebhook = onCreateChannelWebhook,
                        onShowMultiBroadcast = { showMultiBroadcastSheet = true },
                        onDeleteWebhook = onDeleteWebhook,
                        onSelectBot = onSelectBot,
                        onSelectChannel = onSelectChannel,
                        onTogglePinAfterSend = onTogglePinAfterSend,
                        onUpdateDraft = onUpdateDraft,
                        onAddField = onAddField,
                        onUpdateField = onUpdateField,
                        onMoveField = onMoveField,
                        onRemoveField = onRemoveField,
                        onAiGenerate = onAiGenerate,
                        onOpenFullAiSheet = { showAiSheet = true },
                        onGoToVault = onGoToVault,
                        onSwitchToPreview = { compactSubTab = 1 },
                        onGeneratePollinationsImage = onGeneratePollinationsImage,
                        onDispatch = onDispatch,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item {
                            DiscordEmbedPreviewCard(
                                draft = studioState.draft,
                                botDisplayName = previewBotName,
                                botAvatarUrl = previewBotAvatar
                            )
                        }
                        item {
                            DiscordPayloadMeterCard(draft = studioState.draft)
                        }
                        item {
                            Button(
                                onClick = onDispatch,
                                enabled = !studioState.isSending,
                                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("preview_dispatch_button")
                            ) {
                                if (studioState.isSending) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Send to Discord")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddWebhook) {
        WebhookEditorSheet(
            existing = null,
            bots = bots,
            isGeneratingAvatar = studioState.isGeneratingImage,
            onGenerateAvatar = onGenerateAvatar,
            onDismiss = { showAddWebhook = false },
            onSave = { name, url, user, avatar ->
                onSaveWebhook(name, url, user, avatar)
                showAddWebhook = false
            }
        )
    }

    editingWebhook?.let { hook ->
        WebhookEditorSheet(
            existing = hook,
            bots = bots,
            isGeneratingAvatar = studioState.isGeneratingImage,
            onGenerateAvatar = onGenerateAvatar,
            onDismiss = { editingWebhook = null },
            onSave = { name, url, user, avatar ->
                onUpdateWebhook(
                    hook.copy(
                        name = name.trim(),
                        url = url.trim(),
                        defaultUsername = user.trim(),
                        defaultAvatarUrl = avatar.trim()
                    )
                )
                editingWebhook = null
            }
        )
    }

    if (showAiSheet) {
        RukaAiCopilotSheet(
            providerKeys = providerKeys,
            personas = personas,
            liveModelsByProvider = liveModelsByProvider,
            isGenerating = studioState.isAiGenerating,
            lastAiSummary = studioState.lastAiSummary,
            onFetchModelsForKey = onFetchModelsForKey,
            onGoToVault = {
                showAiSheet = false
                onGoToVault()
            },
            onDismiss = { showAiSheet = false },
            onGenerate = { keyId, personaId, prompt, modelOverride, tone, rules, imageMode, sendNow ->
                onAiGenerate(keyId, personaId, prompt, modelOverride, tone, rules, imageMode, sendNow)
                if (sendNow) showAiSheet = false
            },
            onSendDraftNow = {
                showAiSheet = false
                onDispatch()
            }
        )
    }

    if (showSaveTemplate) {
        var title by remember { mutableStateOf(studioState.draft.title.ifBlank { "My Template" }) }
        var category by remember { mutableStateOf("Announcements") }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSaveTemplate = false },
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
                Text("Save as Template", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                RukaField(value = title, onValueChange = { title = it }, label = "Template Title")
                RukaField(value = category, onValueChange = { category = it }, label = "Category")
                Button(
                    onClick = {
                        onSaveTemplate(title, category)
                        showSaveTemplate = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text("Save Template")
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showJsonSheet) {
        var jsonInput by remember { mutableStateOf(onExportJson()) }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showJsonSheet = false },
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
                Text("Discord / Discohook JSON", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                RukaField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    label = "Payload JSON",
                    singleLine = false,
                    minLines = 6
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(onExportJson())) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy JSON")
                    }
                    Button(
                        onClick = {
                            if (onImportJson(jsonInput)) showJsonSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Import JSON")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onDuplicateDraft()
                            showJsonSheet = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Clone Draft")
                    }
                    OutlinedButton(
                        onClick = {
                            onClearDraft()
                            showJsonSheet = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Clear Draft", color = DiscordDanger)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showScheduleSheet) {
        var customMins by remember { mutableStateOf("45") }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showScheduleSheet = false },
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
                Text("Schedule Post", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                Text(
                    "Ruka checks the queue automatically and dispatches while running.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DiscordTextSecondary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 hour", 180 to "3 hours").forEach { (mins, label) ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onSchedulePost(mins)
                                showScheduleSheet = false
                            },
                            label = { Text(label) }
                        )
                    }
                }
                RukaField(value = customMins, onValueChange = { customMins = it.filter(Char::isDigit) }, label = "Custom Delay (minutes)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            showScheduleSheet = false
                            onOpenQueue()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("View Queue") }
                    Button(
                        onClick = {
                            val mins = customMins.toIntOrNull()?.coerceAtLeast(1) ?: 15
                            onSchedulePost(mins)
                            showScheduleSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Schedule") }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showMultiBroadcastSheet) {
        var selectedIds by remember { mutableStateOf(webhooks.map { it.id }.toSet()) }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMultiBroadcastSheet = false },
            sheetState = sheetState,
            containerColor = DiscordSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Multi-Webhook Broadcast", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
                webhooks.forEach { hook ->
                    val checked = selectedIds.contains(hook.id)
                    Surface(
                        color = DiscordRail,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedIds = if (checked) selectedIds - hook.id else selectedIds + hook.id
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedIds = if (checked) selectedIds - hook.id else selectedIds + hook.id
                                }
                            )
                            Text(hook.name, style = MaterialTheme.typography.bodyMedium, color = DiscordTextPrimary)
                        }
                    }
                }
                Button(
                    onClick = {
                        onMultiBroadcast(selectedIds)
                        showMultiBroadcastSheet = false
                    },
                    enabled = selectedIds.isNotEmpty() && !studioState.isSending,
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Broadcast to ${selectedIds.size} Webhooks")
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun DiscordPayloadMeterCard(draft: DiscordEmbedDraft) {
    val contentLen = draft.content.length
    val titleLen = draft.title.length
    val descLen = draft.description.length
    val fieldsLen = draft.fields.sumOf { it.name.length + it.value.length }
    val totalEmbedChars = titleLen + descLen + draft.authorName.length + draft.footerText.length + fieldsLen
    val progress = (totalEmbedChars / 6000f).coerceIn(0f, 1f)
    val meterColor = when {
        totalEmbedChars > 6000 || contentLen > 2000 || titleLen > 256 || descLen > 4096 -> DiscordDanger
        totalEmbedChars > 4800 -> DiscordIdle
        else -> DiscordOnline
    }

    Surface(
        color = DiscordSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Discord Payload Budget", style = MaterialTheme.typography.labelLarge, color = DiscordTextPrimary)
                Text("$totalEmbedChars / 6000 embed chars", style = MaterialTheme.typography.labelSmall, color = meterColor)
            }
            LinearProgressIndicator(
                progress = { progress },
                color = meterColor,
                trackColor = DiscordRail,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
            Text(
                text = "Content $contentLen/2000 • Title $titleLen/256 • Desc $descLen/4096 • Fields ${draft.fields.size}/25",
                style = MaterialTheme.typography.labelSmall,
                color = DiscordTextMuted
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioEditorColumn(
    studioState: StudioState,
    webhooks: List<WebhookEntity>,
    bots: List<BotProfileEntity>,
    channels: List<DiscordChannelInfo>,
    roles: List<DiscordRoleInfo>,
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    activeHook: WebhookEntity?,
    activeBot: BotProfileEntity?,
    onDestinationModeChange: (StudioDestinationMode) -> Unit,
    onSelectWebhook: (Long) -> Unit,
    onShowAddWebhook: () -> Unit,
    onShowEditWebhook: (WebhookEntity) -> Unit,
    onTestWebhook: (WebhookEntity) -> Unit,
    onCreateChannelWebhook: (BotProfileEntity, DiscordChannelInfo) -> Unit,
    onShowMultiBroadcast: () -> Unit,
    onDeleteWebhook: (Long) -> Unit,
    onSelectBot: (BotProfileEntity) -> Unit,
    onSelectChannel: (DiscordChannelInfo) -> Unit,
    onTogglePinAfterSend: (Boolean) -> Unit,
    onUpdateDraft: ((DiscordEmbedDraft) -> DiscordEmbedDraft) -> Unit,
    onAddField: () -> Unit,
    onUpdateField: (Long, String, String, Boolean) -> Unit,
    onMoveField: (Long, Int) -> Unit,
    onRemoveField: (Long) -> Unit,
    onAiGenerate: (Long, Long, String, String, String, String, StudioAiImageMode, Boolean) -> Unit,
    onOpenFullAiSheet: () -> Unit,
    onGoToVault: () -> Unit,
    onSwitchToPreview: () -> Unit,
    onGeneratePollinationsImage: (String, Boolean) -> Unit = { _, _ -> },
    onDispatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val draft = studioState.draft
    var showHookMenu by remember { mutableStateOf(false) }
    var showBotMenu by remember { mutableStateOf(false) }
    var showChMenu by remember { mutableStateOf(false) }
    var visualPrompt by remember { mutableStateOf("") }
    var hexColorInput by remember(draft.colorInt) {
        mutableStateOf(String.format("%06X", draft.colorInt and 0xFFFFFF))
    }
    var aiDirectorExpanded by remember { mutableStateOf(true) }
    var inlineAiPrompt by remember { mutableStateOf("") }
    var inlineAiRules by remember { mutableStateOf("") }
    var inlineAiTone by remember { mutableStateOf("") }
    var inlineImageMode by remember { mutableStateOf(StudioAiImageMode.AUTO) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = DiscordSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, DiscordBlurple.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .testTag("studio_ruka_director_card")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { aiDirectorExpanded = !aiDirectorExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = DiscordBlurple)
                            Column {
                                Text("Generate Details with Ruka", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                                Text(
                                    "Add a prompt & rules — Ruka chooses image or text, fills details, then tap Send",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DiscordTextSecondary
                                )
                            }
                        }
                        IconButton(onClick = onOpenFullAiSheet) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Model & Voice options", tint = DiscordCyan)
                        }
                        Icon(
                            imageVector = if (aiDirectorExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle AI Director",
                            tint = DiscordTextSecondary
                        )
                    }

                    if (aiDirectorExpanded) {
                        if (providerKeys.isEmpty()) {
                            Surface(
                                color = DiscordSurfaceElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "⚡ Free Generator & Pollinations AI active (Key optional)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DiscordTextSecondary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "Vault",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DiscordCyan,
                                        modifier = Modifier.clickable { onGoToVault() }
                                    )
                                }
                            }
                        }

                        Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "Announcement" to "Big community announcement for tonight's drop",
                                    "Server Rules" to "Clean, friendly server rules & etiquette card",
                                    "Event Night" to "Weekend gaming tournament & Nitro giveaway",
                                    "Patch Notes" to "Release notes with new features and fixes",
                                    "Meme Drop" to "Funny meme post with punchy caption"
                                ).forEach { (chipLabel, samplePrompt) ->
                                    FilterChip(
                                        selected = inlineAiPrompt == samplePrompt,
                                        onClick = { inlineAiPrompt = samplePrompt },
                                        label = { Text(chipLabel) }
                                    )
                                }
                            }

                            RukaField(
                                value = inlineAiPrompt,
                                onValueChange = { inlineAiPrompt = it },
                                label = "What should Ruka do / write?",
                                placeholder = "e.g. Announce our Friday Minecraft tournament at 8PM",
                                singleLine = false,
                                minLines = 2,
                                modifier = Modifier.testTag("studio_ai_prompt_input")
                            )

                            RukaField(
                                value = inlineAiRules,
                                onValueChange = { inlineAiRules = it },
                                label = "Rules & style (optional)",
                                placeholder = "e.g. Ping @here, keep under 4 lines, dark neon vibe",
                                singleLine = false,
                                modifier = Modifier.testTag("studio_ai_rules_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StudioAiImageMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = inlineImageMode == mode,
                                        onClick = { inlineImageMode = mode },
                                        label = { Text(mode.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = DiscordCyan.copy(alpha = 0.25f),
                                            selectedLabelColor = DiscordCyan
                                        )
                                    )
                                }
                                listOf("Hype", "Chill", "Official", "Funny").forEach { tone ->
                                    FilterChip(
                                        selected = inlineAiTone == tone,
                                        onClick = { inlineAiTone = if (inlineAiTone == tone) "" else tone },
                                        label = { Text(tone) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = DiscordBlurple,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }

                            val primaryKey = providerKeys.firstOrNull { !it.isFallback } ?: providerKeys.firstOrNull()
                            val primaryKeyId = primaryKey?.id ?: 0L
                            val primaryModel = primaryKey?.defaultModel.orEmpty()
                            val defaultPersonaId = personas.firstOrNull()?.id ?: 1L

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val promptToSend = inlineAiPrompt.ifBlank { "Community announcement and server highlights" }
                                        onAiGenerate(
                                            primaryKeyId,
                                            defaultPersonaId,
                                            promptToSend,
                                            primaryModel,
                                            inlineAiTone,
                                            inlineAiRules,
                                            inlineImageMode,
                                            false
                                        )
                                    },
                                    enabled = !studioState.isAiGenerating,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("studio_ai_generate_draft_btn")
                                ) {
                                    if (studioState.isAiGenerating) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = DiscordCyan, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Drafting...")
                                    } else {
                                        Text("Generate Details", maxLines = 1)
                                    }
                                }
                                Button(
                                    onClick = {
                                        val promptToSend = inlineAiPrompt.ifBlank { "Community announcement and server highlights" }
                                        onAiGenerate(
                                            primaryKeyId,
                                            defaultPersonaId,
                                            promptToSend,
                                            primaryModel,
                                            inlineAiTone,
                                            inlineAiRules,
                                            inlineImageMode,
                                            true
                                        )
                                    },
                                    enabled = !studioState.isAiGenerating && !studioState.isSending,
                                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("studio_ai_generate_send_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Generate & Send", maxLines = 1)
                                }
                            }

                            if (studioState.lastAiSummary.isNotBlank()) {
                                Surface(
                                    color = DiscordOnline.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DiscordOnline, modifier = Modifier.size(16.dp))
                                            Text(studioState.lastAiSummary, style = MaterialTheme.typography.labelMedium, color = DiscordOnline)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = onSwitchToPreview,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Preview", maxLines = 1)
                                            }
                                            Button(
                                                onClick = onDispatch,
                                                enabled = !studioState.isSending,
                                                colors = ButtonDefaults.buttonColors(containerColor = DiscordOnline),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("studio_ai_send_after_review_btn")
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Tap to Send", color = Color.Black, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("1-Tap Embed Presets", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(BuiltInStudioPresets) { preset ->
                        FilterChip(
                            selected = draft.title == preset.draft.title,
                            onClick = { onUpdateDraft { preset.draft } },
                            label = { Text(preset.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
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
                    Text("Send Via", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = studioState.destinationMode == StudioDestinationMode.WEBHOOK,
                            onClick = { onDestinationModeChange(StudioDestinationMode.WEBHOOK) },
                            label = { Text("Webhook") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
                        FilterChip(
                            selected = studioState.destinationMode == StudioDestinationMode.BOT_CHANNEL,
                            onClick = { onDestinationModeChange(StudioDestinationMode.BOT_CHANNEL) },
                            label = { Text("Bot + Channel") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }

                    if (studioState.destinationMode == StudioDestinationMode.WEBHOOK) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                OutlinedButton(
                                    onClick = { showHookMenu = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        activeHook?.name ?: "Select Webhook (${webhooks.size})",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                DropdownMenu(expanded = showHookMenu, onDismissRequest = { showHookMenu = false }) {
                                    webhooks.forEach { h ->
                                        DropdownMenuItem(
                                            text = { Text("${h.name}${if (h.defaultUsername.isNotBlank()) " (${h.defaultUsername})" else ""}") },
                                            onClick = {
                                                onSelectWebhook(h.id)
                                                showHookMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = onShowAddWebhook,
                                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("add_webhook_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add Webhook")
                            }
                            if (activeHook != null) {
                                IconButton(
                                    onClick = { onTestWebhook(activeHook) },
                                    modifier = Modifier.testTag("test_webhook_button")
                                ) {
                                    Icon(Icons.Rounded.NetworkCheck, contentDescription = "Test webhook ping", tint = DiscordOnline)
                                }
                                IconButton(onClick = { onShowEditWebhook(activeHook) }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit webhook", tint = DiscordTextSecondary)
                                }
                                IconButton(onClick = { clipboard.setText(AnnotatedString(activeHook.url)) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy webhook URL", tint = DiscordCyan)
                                }
                                IconButton(onClick = { onDeleteWebhook(activeHook.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete webhook", tint = DiscordDanger)
                                }
                            }
                        }
                        if (activeHook != null) {
                            Text(
                                text = "Sender profile: ${activeHook.defaultUsername.ifBlank { "Channel default" }} • Tap green pulse icon to test ping",
                                style = MaterialTheme.typography.labelSmall,
                                color = DiscordTextMuted
                            )
                        }
                        if (webhooks.size >= 2) {
                            OutlinedButton(
                                onClick = onShowMultiBroadcast,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Campaign, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Broadcast to Multiple Webhooks")
                            }
                        }
                    } else {
                        Box {
                            OutlinedButton(
                                onClick = { showBotMenu = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(activeBot?.name ?: "Select Bot (${bots.size})")
                            }
                            DropdownMenu(expanded = showBotMenu, onDismissRequest = { showBotMenu = false }) {
                                bots.forEach { b ->
                                    DropdownMenuItem(
                                        text = { Text("${b.name} (${b.watchedGuildName.ifBlank { "No server" }})") },
                                        onClick = {
                                            onSelectBot(b)
                                            showBotMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        Box {
                            OutlinedButton(
                                onClick = { showChMenu = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (studioState.selectedChannelName.isNotBlank()) "#${studioState.selectedChannelName}"
                                    else "Select Channel (${channels.size})"
                                )
                            }
                            DropdownMenu(expanded = showChMenu, onDismissRequest = { showChMenu = false }) {
                                channels.forEach { ch ->
                                    DropdownMenuItem(
                                        text = { Text("#${ch.name}") },
                                        onClick = {
                                            onSelectChannel(ch)
                                            showChMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.PushPin, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(16.dp))
                                    Text("Pin message after sending", style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                                }
                                Switch(
                                    checked = studioState.pinAfterSend,
                                    onCheckedChange = onTogglePinAfterSend
                                )
                            }
                        }
                        val selectedChObj = channels.firstOrNull { it.id == studioState.selectedChannelId }
                        if (activeBot != null && selectedChObj != null) {
                            OutlinedButton(
                                onClick = { onCreateChannelWebhook(activeBot, selectedChObj) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Link, contentDescription = null, tint = DiscordCyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create & Import #${selectedChObj.name} Webhook", color = DiscordCyan)
                            }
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RukaField(
                        value = draft.content,
                        onValueChange = { v -> onUpdateDraft { it.copy(content = v) } },
                        label = "Message Content",
                        placeholder = "Optional chat message above the embed",
                        singleLine = false,
                        minLines = 2,
                        modifier = Modifier.testTag("studio_content_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val nowEpoch = System.currentTimeMillis() / 1000L
                        val chips = listOf(
                            "**Bold**" to "**text**",
                            "*Italic*" to "*text*",
                            "__Underline__" to "__text__",
                            "`Code`" to "`code`",
                            "||Spoiler||" to "||secret||",
                            "> Quote" to "\n> quote",
                            "@everyone" to "@everyone",
                            "@here" to "@here",
                            "In 15m" to "<t:${nowEpoch + 900L}:R>",
                            "In 1h" to "<t:${nowEpoch + 3600L}:R>",
                            "In 1d" to "<t:${nowEpoch + 86400L}:R>"
                        )
                        chips.forEach { (label, snippet) ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onUpdateDraft {
                                        if (it.hasEmbed && !snippet.startsWith("@")) {
                                            it.copy(description = "${it.description} $snippet".trim())
                                        } else {
                                            it.copy(content = "${it.content} $snippet".trim())
                                        }
                                    }
                                },
                                label = { Text(label) }
                            )
                        }
                        roles.filter { it.name != "@everyone" }.take(6).forEach { role ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onUpdateDraft { it.copy(content = "${it.content} <@&${role.id}>".trim()) }
                                },
                                label = { Text("@${role.name}") }
                            )
                        }
                        channels.take(6).forEach { ch ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onUpdateDraft {
                                        if (it.hasEmbed) it.copy(description = "${it.description} <#${ch.id}>".trim())
                                        else it.copy(content = "${it.content} <#${ch.id}>".trim())
                                    }
                                },
                                label = { Text("#${ch.name}") }
                            )
                        }
                    }

                    if (studioState.destinationMode == StudioDestinationMode.WEBHOOK) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RukaField(
                                value = draft.usernameOverride,
                                onValueChange = { v -> onUpdateDraft { it.copy(usernameOverride = v) } },
                                label = "Name Override",
                                modifier = Modifier.weight(1f)
                            )
                            RukaField(
                                value = draft.avatarUrlOverride,
                                onValueChange = { v -> onUpdateDraft { it.copy(avatarUrlOverride = v) } },
                                label = "Avatar URL",
                                modifier = Modifier.weight(1f)
                            )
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Rich Embed", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                        Switch(
                            checked = draft.hasEmbed,
                            onCheckedChange = { enabled -> onUpdateDraft { it.copy(hasEmbed = enabled) } }
                        )
                    }

                    if (draft.hasEmbed) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmbedPresetColors.forEach { hex ->
                                val selected = (draft.colorInt and 0xFFFFFF) == hex
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF000000 or hex.toLong()))
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) Color.White else DiscordDivider,
                                            shape = CircleShape
                                        )
                                        .clickable { onUpdateDraft { it.copy(colorInt = hex) } }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF000000 or (draft.colorInt.toLong() and 0xFFFFFF)))
                                    .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                            )
                            RukaField(
                                value = hexColorInput,
                                onValueChange = { raw ->
                                    val cleaned = raw.removePrefix("#").uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                                    hexColorInput = cleaned
                                    if (cleaned.length == 6) {
                                        cleaned.toIntOrNull(16)?.let { parsed ->
                                            onUpdateDraft { it.copy(colorInt = parsed) }
                                        }
                                    }
                                },
                                label = "",
                                placeholder = "Hex #RRGGBB (e.g. 5865F2)",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        RukaField(
                            value = draft.title,
                            onValueChange = { v -> onUpdateDraft { it.copy(title = v) } },
                            label = "Embed Title",
                            modifier = Modifier.testTag("studio_embed_title_input")
                        )
                        RukaField(
                            value = draft.description,
                            onValueChange = { v -> onUpdateDraft { it.copy(description = v) } },
                            label = "Embed Description",
                            singleLine = false,
                            minLines = 3,
                            modifier = Modifier.testTag("studio_embed_desc_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RukaField(
                                value = draft.authorName,
                                onValueChange = { v -> onUpdateDraft { it.copy(authorName = v) } },
                                label = "Author",
                                modifier = Modifier.weight(1f)
                            )
                            RukaField(
                                value = draft.url,
                                onValueChange = { v -> onUpdateDraft { it.copy(url = v) } },
                                label = "Title URL",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RukaField(
                                value = draft.thumbnailUrl,
                                onValueChange = { v -> onUpdateDraft { it.copy(thumbnailUrl = v) } },
                                label = "Thumbnail URL",
                                modifier = Modifier.weight(1f)
                            )
                            RukaField(
                                value = draft.imageUrl,
                                onValueChange = { v -> onUpdateDraft { it.copy(imageUrl = v) } },
                                label = "Image URL",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Surface(
                            color = DiscordRail,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "Pollinations Free AI Visuals",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = DiscordCyan
                                    )
                                    if (studioState.isGeneratingImage) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = DiscordCyan,
                                            strokeWidth = 2.dp
                                        )
                                    }
                                }
                                RukaField(
                                    value = visualPrompt,
                                    onValueChange = { visualPrompt = it },
                                    label = "",
                                    placeholder = "Art prompt (blank = uses embed title)"
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onGeneratePollinationsImage(visualPrompt, true) },
                                        enabled = !studioState.isGeneratingImage,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("studio_gen_thumbnail_btn")
                                    ) {
                                        Text("Gen Thumbnail", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { onGeneratePollinationsImage(visualPrompt, false) },
                                        enabled = !studioState.isGeneratingImage,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("studio_gen_banner_btn")
                                    ) {
                                        Text("Gen Banner", maxLines = 1)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Fields (${draft.fields.size}/25)", style = MaterialTheme.typography.titleSmall, color = DiscordTextSecondary)
                            OutlinedButton(onClick = onAddField, shape = RoundedCornerShape(10.dp)) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Field")
                            }
                        }

                        draft.fields.forEachIndexed { idx, field ->
                            Surface(
                                color = DiscordRail,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        RukaField(
                                            value = field.name,
                                            onValueChange = { onUpdateField(field.id, it, field.value, field.inline) },
                                            label = "",
                                            placeholder = "Field Name",
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { onMoveField(field.id, -1) },
                                            enabled = idx > 0
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move field up", tint = if (idx > 0) DiscordCyan else DiscordTextMuted)
                                        }
                                        IconButton(
                                            onClick = { onMoveField(field.id, 1) },
                                            enabled = idx < draft.fields.lastIndex
                                        ) {
                                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move field down", tint = if (idx < draft.fields.lastIndex) DiscordCyan else DiscordTextMuted)
                                        }
                                        IconButton(onClick = { onRemoveField(field.id) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Remove field", tint = DiscordDanger)
                                        }
                                    }
                                    RukaField(
                                        value = field.value,
                                        onValueChange = { onUpdateField(field.id, field.name, it, field.inline) },
                                        label = "",
                                        placeholder = "Field Value",
                                        singleLine = false
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = field.inline,
                                            onCheckedChange = { onUpdateField(field.id, field.name, field.value, it) }
                                        )
                                        Text("Inline", style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary)
                                    }
                                }
                            }
                        }

                        RukaField(
                            value = draft.footerText,
                            onValueChange = { v -> onUpdateDraft { it.copy(footerText = v) } },
                            label = "Footer Text"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Include Timestamp", style = MaterialTheme.typography.bodyMedium, color = DiscordTextSecondary)
                            Switch(
                                checked = draft.includeTimestamp,
                                onCheckedChange = { inc -> onUpdateDraft { it.copy(includeTimestamp = inc) } }
                            )
                        }
                    }
                }
            }
        }

        item {
            DiscordPayloadMeterCard(draft = draft)
        }

        item {
            Button(
                onClick = onDispatch,
                enabled = !studioState.isSending,
                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("studio_dispatch_button")
            ) {
                if (studioState.isSending) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Sending...")
                } else {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Send to Discord")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WebhookEditorSheet(
    existing: WebhookEntity?,
    bots: List<BotProfileEntity>,
    isGeneratingAvatar: Boolean,
    onGenerateAvatar: (String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var url by remember(existing?.id) { mutableStateOf(existing?.url.orEmpty()) }
    var user by remember(existing?.id) { mutableStateOf(existing?.defaultUsername.orEmpty()) }
    var avatar by remember(existing?.id) { mutableStateOf(existing?.defaultAvatarUrl.orEmpty()) }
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
            Text(
                text = if (existing == null) "Add Discord Webhook" else "Edit Webhook",
                style = MaterialTheme.typography.titleLarge,
                color = DiscordTextPrimary
            )
            if (bots.isNotEmpty()) {
                Text("1-Tap Bot Profile Identity", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    bots.forEach { b ->
                        FilterChip(
                            selected = user == b.name,
                            onClick = {
                                user = b.name
                                if (b.avatarUrl.isNotBlank()) avatar = b.avatarUrl
                                if (name.isBlank()) name = b.name
                            },
                            leadingIcon = { Icon(Icons.Rounded.SmartToy, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text(b.name) }
                        )
                    }
                }
            }
            RukaField(value = name, onValueChange = { name = it }, label = "Channel / Label", placeholder = "#announcements • Ruka Webhook")
            RukaField(value = url, onValueChange = { url = it }, label = "Webhook URL", placeholder = "https://discord.com/api/webhooks/...")
            RukaField(value = user, onValueChange = { user = it }, label = "Default Sender Name (optional)", placeholder = "Ruka Webhook")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RukaField(
                    value = avatar,
                    onValueChange = { avatar = it },
                    label = "Default Avatar URL (optional)",
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        onGenerateAvatar("${user.ifBlank { name.ifBlank { "Ruka" } }} discord mascot portrait icon") { generated ->
                            avatar = generated
                        }
                    },
                    enabled = !isGeneratingAvatar,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (isGeneratingAvatar) "..." else "AI Avatar", maxLines = 1)
                }
            }
            Button(
                onClick = { onSave(name, url, user, avatar) },
                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(if (existing == null) "Save Webhook" else "Update Webhook")
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RukaAiCopilotSheet(
    providerKeys: List<AiProviderKeyEntity>,
    personas: List<PersonaEntity>,
    liveModelsByProvider: Map<String, List<AiModelOption>>,
    isGenerating: Boolean,
    lastAiSummary: String,
    onFetchModelsForKey: (Long, (List<AiModelOption>, String?) -> Unit) -> Unit,
    onGoToVault: () -> Unit,
    onDismiss: () -> Unit,
    onGenerate: (Long, Long, String, String, String, String, StudioAiImageMode, Boolean) -> Unit,
    onSendDraftNow: () -> Unit
) {
    var selectedKeyId by remember { mutableStateOf(providerKeys.firstOrNull()?.id) }
    var modelOverride by remember(selectedKeyId) {
        mutableStateOf(providerKeys.firstOrNull { it.id == selectedKeyId }?.defaultModel.orEmpty())
    }
    var selectedPersonaId by remember { mutableStateOf(personas.firstOrNull()?.id ?: 1L) }
    var selectedTone by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var rules by remember { mutableStateOf("") }
    var imageMode by remember { mutableStateOf(StudioAiImageMode.AUTO) }
    var showKeyDrop by remember { mutableStateOf(false) }
    var showPersonaDrop by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(providerKeys) {
        if (selectedKeyId == null || providerKeys.none { it.id == selectedKeyId }) {
            selectedKeyId = (providerKeys.firstOrNull { !it.isFallback } ?: providerKeys.firstOrNull())?.id
        }
    }
    LaunchedEffect(personas) {
        if (personas.none { it.id == selectedPersonaId }) {
            selectedPersonaId = personas.firstOrNull()?.id ?: 1L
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
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Ruka AI Embed Co-Pilot", style = MaterialTheme.typography.titleLarge, color = DiscordTextPrimary)
            if (providerKeys.isEmpty()) {
                Text(
                    "Add at least one AI Provider Key in the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DiscordDanger
                )
                Button(
                    onClick = onGoToVault,
                    colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open AI Vault")
                }
            } else {
                Box {
                    val key = providerKeys.firstOrNull { it.id == selectedKeyId }
                    OutlinedButton(onClick = { showKeyDrop = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(key?.let { "${it.label} (${it.providerType})" } ?: "Select AI Provider Key")
                    }
                    DropdownMenu(expanded = showKeyDrop, onDismissRequest = { showKeyDrop = false }) {
                        providerKeys.forEach { k ->
                            DropdownMenuItem(
                                text = { Text("${k.label} • ${k.providerType}") },
                                onClick = {
                                    selectedKeyId = k.id
                                    modelOverride = k.defaultModel
                                    showKeyDrop = false
                                }
                            )
                        }
                    }
                }

                if (selectedKeyId != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Model: ${modelOverride.ifBlank { "Default" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscordCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { showModelPicker = true },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Browse")
                        }
                    }
                }

                Box {
                    val p = personas.firstOrNull { it.id == selectedPersonaId }
                    OutlinedButton(onClick = { showPersonaDrop = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Voice: ${p?.name ?: "Ruka Core"}")
                    }
                    DropdownMenu(expanded = showPersonaDrop, onDismissRequest = { showPersonaDrop = false }) {
                        personas.forEach { persona ->
                            DropdownMenuItem(
                                text = { Text(persona.name) },
                                onClick = {
                                    selectedPersonaId = persona.id
                                    showPersonaDrop = false
                                }
                            )
                        }
                    }
                }

                Text("Embed Tone", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Hype", "Chill", "Official", "Funny", "Minimal").forEach { tone ->
                        FilterChip(
                            selected = selectedTone == tone,
                            onClick = { selectedTone = if (selectedTone == tone) "" else tone },
                            label = { Text(tone) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordBlurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                RukaField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = "What should Ruka write?",
                    placeholder = "Weekend tournament rules + prize pool embed",
                    singleLine = false,
                    minLines = 3
                )

                RukaField(
                    value = rules,
                    onValueChange = { rules = it },
                    label = "Rules & Formatting Instructions (optional)",
                    placeholder = "Ping @everyone, include 3 inline fields, keep crisp",
                    singleLine = false
                )

                Text("Visuals (Pollinations Free AI)", style = MaterialTheme.typography.labelLarge, color = DiscordTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioAiImageMode.entries.forEach { mode ->
                        FilterChip(
                            selected = imageMode == mode,
                            onClick = { imageMode = mode },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DiscordCyan.copy(alpha = 0.25f),
                                selectedLabelColor = DiscordCyan
                            )
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val kid = selectedKeyId ?: return@OutlinedButton
                            onGenerate(kid, selectedPersonaId, prompt, modelOverride, selectedTone, rules, imageMode, false)
                        },
                        enabled = selectedKeyId != null && prompt.isNotBlank() && !isGenerating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Text(if (isGenerating) "Writing..." else "Generate Details", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            val kid = selectedKeyId ?: return@Button
                            onGenerate(kid, selectedPersonaId, prompt, modelOverride, selectedTone, rules, imageMode, true)
                        },
                        enabled = selectedKeyId != null && prompt.isNotBlank() && !isGenerating,
                        colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Text("Generate & Send", maxLines = 1)
                    }
                }

                if (lastAiSummary.isNotBlank()) {
                    Surface(
                        color = DiscordOnline.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(lastAiSummary, style = MaterialTheme.typography.labelMedium, color = DiscordOnline)
                            Button(
                                onClick = onSendDraftNow,
                                colors = ButtonDefaults.buttonColors(containerColor = DiscordOnline),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Tap to Send to Discord", color = Color.Black)
                            }
                        }
                    }
                }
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
            selectedModelId = modelOverride.ifBlank { pickedKey.defaultModel },
            onSelectModel = { modelOverride = it },
            onFetchLive = { cb -> onFetchModelsForKey(pickedKey.id, cb) },
            onDismiss = { showModelPicker = false }
        )
    }
}
