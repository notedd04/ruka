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
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import com.example.voice.VoiceAudioRoute
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import com.example.ui.components.SyncSheetSystemBars
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import android.app.Activity
import android.graphics.RuntimeShader
import android.os.Build
import android.widget.Toast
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ai.CatalogModel
import com.example.ai.ChatAttachment
import com.example.ai.GeminiFirebaseAdapter
import com.example.data.local.ConversationEntity
import com.example.data.local.LocalSourceArtifactEntity
import com.example.data.local.VoiceInputEngine
import com.example.data.local.VoiceNaturalnessMode
import kotlinx.coroutines.launch
import com.example.engine.NaturalVoiceOption
import com.example.engine.UniversalVoiceEngine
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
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
    onDismiss: () -> Unit,
    onSyncRemoteChats: (() -> Unit)? = null,
    onDeleteConversationWithRemote: ((String, Boolean) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val container = remember(context) { com.example.core.AioContainer.getInstance(context) }
    val scope = rememberCoroutineScope()
    val webAccounts by container.webSessionVault.accounts.collectAsState()
    val prefsState by container.preferencesStore.preferences.collectAsState(initial = com.example.data.local.AppPreferences())
    val activeWebAcct = webAccounts.firstOrNull { it.state == com.example.gemini.protocol.WebAccountState.ACTIVE } ?: webAccounts.firstOrNull()
    var remoteChats by remember { mutableStateOf<List<com.example.gemini.protocol.RemoteChatSummary>>(emptyList()) }
    var loadingRemote by remember { mutableStateOf(false) }
    var importingRemoteId by remember { mutableStateOf<String?>(null) }

    var sheetTab by remember(initialTab) { mutableIntStateOf(initialTab) } // 0: Threads, 1: From Gemini, 2: Compare
    var historyQuery by remember { mutableStateOf("") }
    var comparePrompt by remember { mutableStateOf("") }
    var showComparePicker by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var compareModels by remember(catalog) {
        mutableStateOf(catalog.filter { it.isFree }.take(2))
    }

    LaunchedEffect(sheetTab, activeWebAcct?.id) {
        if (sheetTab == 1 && activeWebAcct != null && remoteChats.isEmpty()) {
            loadingRemote = true
            try {
                remoteChats = container.geminiAccountSyncCoordinator.fetchRemoteChatList(
                    account = com.example.gemini.protocol.AccountRef(
                        id = activeWebAcct.id,
                        label = activeWebAcct.label
                    ),
                    geminiClient = container.webSessionClient
                ).getOrElse {
                    Toast.makeText(context, "Could not load Gemini chats right now.", Toast.LENGTH_SHORT).show()
                    emptyList()
                }
            } finally {
                loadingRemote = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        com.example.ui.components.SyncSheetSystemBars(isDark = com.example.ui.theme.LocalAioVisualTokens.current.isDark)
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(34.dp)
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
                        text = when (sheetTab) {
                            0 -> "Conversations"
                            1 -> "From Gemini"
                            else -> "Model Compare"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (sheetTab == 0 && onSyncRemoteChats != null) {
                        IconButton(
                            onClick = onSyncRemoteChats,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("sheet_sync_chats_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Sync Gemini chats",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onNewConversation()
                            onDismiss()
                        },
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sheet_new_thread_btn")
                    ) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "New Chat",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            SegmentedPillRow(
                items = listOf(
                    "threads" to "Threads (${conversations.size})",
                    "remote" to "From Gemini",
                    "compare" to "Compare"
                ),
                selectedIndex = sheetTab,
                onSelect = { sheetTab = it },
                testTagPrefix = "history_sheet_tab"
            )

            if (sheetTab == 1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 420.dp)
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeWebAcct == null) {
                        EmptyStudioState(
                            icon = Icons.Outlined.History,
                            title = "Connect Gemini First",
                            subtitle = "Sign in to Gemini Web in Settings or Profile to browse and import your real remote chats."
                        )
                    } else if (loadingRemote) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    } else if (remoteChats.isEmpty()) {
                        EmptyStudioState(
                            icon = Icons.Outlined.History,
                            title = "No Remote Chats Found",
                            subtitle = "Tap Refresh to check ${activeWebAcct.label} on gemini.google.com."
                        )
                        Button(
                            onClick = {
                                loadingRemote = true
                                scope.launch {
                                    try {
                                        remoteChats = container.geminiAccountSyncCoordinator.fetchRemoteChatList(
                                            account = com.example.gemini.protocol.AccountRef(
                                                id = activeWebAcct.id,
                                                label = activeWebAcct.label
                                            ),
                                            geminiClient = container.webSessionClient
                                        ).getOrElse {
                                            Toast.makeText(context, "Could not reach Gemini. Try again.", Toast.LENGTH_SHORT).show()
                                            emptyList()
                                        }
                                    } finally {
                                        loadingRemote = false
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Refresh from Gemini")
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${activeWebAcct.label} · ${remoteChats.size} chats",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = {
                                    loadingRemote = true
                                    scope.launch {
                                        try {
                                            remoteChats = container.geminiAccountSyncCoordinator.fetchRemoteChatList(
                                                account = com.example.gemini.protocol.AccountRef(
                                                    id = activeWebAcct.id,
                                                    label = activeWebAcct.label
                                                ),
                                                geminiClient = container.webSessionClient
                                            ).getOrElse {
                                                Toast.makeText(context, "Could not refresh chats.", Toast.LENGTH_SHORT).show()
                                                remoteChats
                                            }
                                        } finally {
                                            loadingRemote = false
                                        }
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Refresh")
                            }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(remoteChats, key = { it.conversationId }) { remote ->
                                val isImporting = importingRemoteId == remote.conversationId
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !isImporting) {
                                            importingRemoteId = remote.conversationId
                                            scope.launch {
                                                try {
                                                    val wsId = conversations.firstOrNull()?.workspaceId ?: "ws_aio_dev"
                                                    val localId = container.geminiAccountSyncCoordinator.importRemoteChatAsThread(
                                                        account = com.example.gemini.protocol.AccountRef(
                                                            id = activeWebAcct.id,
                                                            label = activeWebAcct.label
                                                        ),
                                                        remoteConversationId = remote.conversationId,
                                                        remoteTitle = remote.title,
                                                        workspaceId = wsId
                                                    )
                                                    val importedConv = conversations.firstOrNull { it.id == localId }
                                                        ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                            container.database.conversationDao().getById(localId)
                                                        }
                                                    if (importedConv != null) {
                                                        onSelectConversation(importedConv)
                                                    }
                                                    onSyncRemoteChats?.invoke()
                                                    onDismiss()
                                                } catch (t: Throwable) {
                                                    Toast.makeText(context, "Import failed. Please try again.", Toast.LENGTH_SHORT).show()
                                                } finally {
                                                    importingRemoteId = null
                                                }
                                            }
                                        }
                                        .testTag("import_remote_${remote.conversationId}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = remote.title.ifBlank { "Untitled Gemini chat" },
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isImporting) "Importing full history…" else "Tap to import & continue 1:1",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isImporting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (isImporting) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (sheetTab == 0) {
                OutlinedTextField(
                    value = historyQuery,
                    onValueChange = { historyQuery = it },
                    placeholder = {
                        Text(
                            text = "Search threads...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (historyQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { historyQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null,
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        var menuOpen by remember { mutableStateOf(false) }

                        Surface(
                            color = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = {
                                        onSelectConversation(conv)
                                        onDismiss()
                                    },
                                    onLongClick = { menuOpen = true }
                                )
                                .testTag("conversation_row_${conv.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Light dot indicator for active chat (Spec §10.1 #8)
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        )
                                )

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (conv.pinned) {
                                            Icon(
                                                imageVector = Icons.Outlined.PushPin,
                                                contentDescription = "Pinned",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                        Text(
                                            text = conv.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    // Mode and account subtitle reflects active connection mode honestly
                                    val isGemini = conv.providerId.equals("gemini", ignoreCase = true)
                                    val subLabel = buildString {
                                        append(conv.providerId.replaceFirstChar { it.uppercase() })
                                        if (isGemini && prefsState.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION) {
                                            append(" · web")
                                        }
                                        if (conv.modelId.isNotBlank()) append(" · ${conv.modelId}")
                                    }
                                    Text(
                                        text = subLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Quiet overflow menu for actions rather than 3 crowded icons on every row
                                Box {
                                    IconButton(
                                        onClick = { menuOpen = true },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("conv_menu_btn_${conv.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.MoreVert,
                                            contentDescription = "Thread options",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(if (conv.pinned) "Unpin" else "Pin") },
                                            leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                                            onClick = {
                                                menuOpen = false
                                                onPinConversation(conv)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Rename") },
                                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                            onClick = {
                                                menuOpen = false
                                                onRenameConversation(conv)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Outlined.Delete,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            },
                                            onClick = {
                                                menuOpen = false
                                                pendingDeleteId = conv.id
                                            }
                                        )
                                    }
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

    pendingDeleteId?.let { targetId ->
        var alsoDeleteRemote by remember(targetId) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Delete Conversation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Are you sure you want to delete this conversation? This action cannot be undone.")
                    if (onDeleteConversationWithRemote != null && activeWebAcct != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { alsoDeleteRemote = !alsoDeleteRemote }
                                .padding(top = 4.dp)
                        ) {
                            androidx.compose.material3.Checkbox(
                                checked = alsoDeleteRemote,
                                onCheckedChange = { alsoDeleteRemote = it }
                            )
                            Text(
                                text = "Also delete on Gemini",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = targetId
                        val deleteRemote = alsoDeleteRemote
                        pendingDeleteId = null
                        if (onDeleteConversationWithRemote != null) {
                            onDeleteConversationWithRemote(id, deleteRemote)
                        } else {
                            onDeleteConversation(id)
                        }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_conv_btn")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text("Cancel")
                }
            }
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
    autoFallbackEnabled: Boolean = false,
    onAutoFallbackChange: (Boolean) -> Unit = {},
    onCustomInstructionsChange: (String) -> Unit,
    onIncludeKnowledgeChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        com.example.ui.components.SyncSheetSystemBars(isDark = com.example.ui.theme.LocalAioVisualTokens.current.isDark)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(androidx.compose.ui.res.stringResource(com.example.R.string.auto_fallback_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.example.R.string.auto_fallback_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoFallbackEnabled,
                    onCheckedChange = onAutoFallbackChange,
                    modifier = Modifier.testTag("toggle_auto_fallback")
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
    onCycleAudioRoute: () -> Unit = {},
    onSelectPipeline: (VoicePipelineMode) -> Unit = {},
    onToggleFallbackRecording: (Boolean) -> Unit,
    onToggleNaturalVoice: () -> Unit = {},
    onSelectVoiceMode: (VoiceNaturalnessMode) -> Unit = {},
    onSelectGeminiVoice: (String) -> Unit = {},
    onSelectVoiceInputEngine: (VoiceInputEngine) -> Unit = {},
    onCommitSpeechTurn: () -> Unit = {},
    onSelectDeviceVoice: (String) -> Unit = {},
    onSetVoiceTuning: (rate: Float, pitch: Float) -> Unit = { _, _ -> },
    onAuditionVoice: () -> Unit = {},
    onInstallSystemVoices: () -> Unit = {},
    onRequestSystemOverlay: () -> Unit = {},
    developerMode: Boolean = false,
    onEndCall: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current
    // 0: Animated AIO App Icon Vector, 1: 3D Fibonacci Dot Matrix Sphere
    var visualStyle by remember { mutableIntStateOf(0) }
    var showVoiceSettings by remember { mutableStateOf(false) }
    var showTranscript by remember { mutableStateOf(false) }

    val animatedAmp by animateFloatAsState(
        targetValue = if (state.isMuted) 0f else state.amplitude.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "vc_amp"
    )

    val infinite = rememberInfiniteTransition(label = "vc_motion")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    state.isMuted -> 9000
                    state.phase == VoiceCallPhase.SPEAKING -> 2200
                    state.phase == VoiceCallPhase.LISTENING -> 3400
                    state.phase == VoiceCallPhase.THINKING || state.phase == VoiceCallPhase.CONNECTING -> 1750
                    else -> 7600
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
            animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vc_ripple"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.045f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state.phase == VoiceCallPhase.SPEAKING) 680 else 1900,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vc_breathe"
    )

    BackHandler(enabled = true) {
        if (showTranscript) {
            showTranscript = false
        } else {
            onMinimize()
        }
    }

    val hostView = androidx.compose.ui.platform.LocalView.current
    if (!hostView.isInEditMode) {
        DisposableEffect(hostView, tokens.isDark) {
            val win = (hostView.context as? Activity)?.window
            val ctrl = win?.let { androidx.core.view.WindowCompat.getInsetsController(it, hostView) }
            val prevLightStatus = ctrl?.isAppearanceLightStatusBars
            val prevLightNav = ctrl?.isAppearanceLightNavigationBars
            ctrl?.isAppearanceLightStatusBars = !tokens.isDark
            ctrl?.isAppearanceLightNavigationBars = !tokens.isDark
            onDispose {
                if (prevLightStatus != null) ctrl.isAppearanceLightStatusBars = prevLightStatus
                if (prevLightNav != null) ctrl.isAppearanceLightNavigationBars = prevLightNav
            }
        }
    }

    var callSeconds by remember { mutableStateOf(0) }
    LaunchedEffect(state.isCallRunning) {
        if (!state.isCallRunning) {
            callSeconds = 0
            return@LaunchedEffect
        }
        while (state.isCallRunning) {
            kotlinx.coroutines.delay(1000L)
            callSeconds += 1
        }
    }
    val callTimerFormatted = remember(callSeconds) {
        "%d:%02d".format(callSeconds / 60, callSeconds % 60)
    }

    val colorScheme = MaterialTheme.colorScheme
    val topControlBg = colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    val topControlBorder = colorScheme.outlineVariant.copy(alpha = 0.65f)
    val activeControlBorder = colorScheme.primary.copy(alpha = 0.65f)
    val mutedBadgeBg = colorScheme.errorContainer
    val mutedBadgeContent = colorScheme.onErrorContainer

    // Rendered as a true in-window full-bleed surface so Oppo ColorOS and other OEM ROMs
    // never letterbox or clip the call screen inside a compatibility Dialog window.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.voiceBackdrop)
    ) {
        val isError = state.phase == VoiceCallPhase.ERROR
        val isActiveSpeech = state.phase == VoiceCallPhase.SPEAKING || state.phase == VoiceCallPhase.LISTENING
        val isThinking = state.phase == VoiceCallPhase.THINKING || state.phase == VoiceCallPhase.CONNECTING
        val phaseAccent = when {
            isError -> colorScheme.error
            state.isMuted -> colorScheme.outline
            state.phase == VoiceCallPhase.SPEAKING -> if (tokens.isDark) tokens.highlightRim else colorScheme.primary
            state.phase == VoiceCallPhase.LISTENING -> tokens.glowPrimary
            isThinking -> tokens.glowSecondary
            else -> tokens.glowPrimary
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            tokens.voiceBackdrop,
                            colorScheme.surface.copy(alpha = if (tokens.isDark) 0.96f else 0.92f),
                            tokens.backdropBottom
                        )
                    )
                )
                .testTag("live_voice_call_overlay")
        ) {
            val isCompact = maxHeight < 660.dp || maxWidth < 360.dp
            val targetVisualSize = when {
                showTranscript && isCompact -> 116.dp
                showTranscript -> 136.dp
                maxWidth >= 600.dp -> 264.dp
                isCompact -> 196.dp
                else -> 240.dp
            }
            val visualSize by androidx.compose.animation.core.animateDpAsState(
                targetValue = targetVisualSize,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "vc_visual_size"
            )

            // Quiet radial aura centered behind the active voice visual
            Canvas(modifier = Modifier.fillMaxSize()) {
                val auraAlpha = when {
                    state.isMuted -> 0.04f
                    state.phase == VoiceCallPhase.SPEAKING -> 0.22f + animatedAmp * 0.14f
                    state.phase == VoiceCallPhase.LISTENING -> 0.15f + animatedAmp * 0.10f
                    isThinking -> 0.17f
                    else -> 0.08f
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to phaseAccent.copy(alpha = auraAlpha),
                        0.55f to tokens.glowSecondary.copy(alpha = auraAlpha * 0.36f),
                        1.0f to Color.Transparent,
                        center = Offset(size.width * 0.5f, size.height * 0.46f),
                        radius = size.minDimension * 0.62f
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.46f),
                    radius = size.minDimension * 0.62f
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Clean top bar: Minimize (left) · Tappable Voice Badge (center) · Transcript + Style Toggle (right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMinimize()
                        },
                        shape = CircleShape,
                        color = topControlBg,
                        border = BorderStroke(1.dp, topControlBorder),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("vc_minimize_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "Minimize voice call",
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Quiet centered voice engine badge (opens voice settings on tap)
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showVoiceSettings = true
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = topControlBg,
                        border = BorderStroke(1.dp, phaseAccent.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vc_voice_settings_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(phaseAccent)
                            )
                            Text(
                                text = state.displayBadge(developerMode),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = "Voice settings",
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showTranscript = !showTranscript
                            },
                            shape = CircleShape,
                            color = if (showTranscript) colorScheme.primaryContainer else topControlBg,
                            border = BorderStroke(
                                1.dp,
                                if (showTranscript) activeControlBorder else topControlBorder
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("vc_transcript_toggle")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = if (showTranscript) "Hide transcript" else "Show transcript",
                                    tint = if (showTranscript) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                visualStyle = if (visualStyle == 0) 1 else 0
                            },
                            shape = CircleShape,
                            color = topControlBg,
                            border = BorderStroke(1.dp, topControlBorder),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("vc_orb_style_toggle")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (visualStyle == 0) {
                                    Canvas(modifier = Modifier.size(18.dp)) {
                                        val step = size.minDimension / 3f
                                        val start = step * 0.5f
                                        val r = 1.6.dp.toPx()
                                        for (gx in 0..2) {
                                            for (gy in 0..2) {
                                                drawCircle(
                                                    color = colorScheme.onSurface.copy(alpha = if (gx == 1 && gy == 1) 0.96f else 0.68f),
                                                    radius = r,
                                                    center = Offset(start + gx * step, start + gy * step)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    AioOrbitalEmblem(
                                        tint = colorScheme.onSurface,
                                        accent = phaseAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Pure centerpiece: ONLY animated App Icon Vector or 3D Dot Matrix Sphere
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(visualSize)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when {
                                    state.phase == VoiceCallPhase.IDLE || isError -> onStartOrRetry()
                                    state.phase == VoiceCallPhase.SPEAKING || state.phase == VoiceCallPhase.THINKING -> onInterruptOrSpeakTap()
                                    state.isFallbackCaptureActive ||
                                        state.pipelineMode == VoicePipelineMode.MANUAL_HOLD ||
                                        state.voiceInputEngine == VoiceInputEngine.MANUAL_TAP ||
                                        state.liveUserPartial.contains("Tap", ignoreCase = true) -> {
                                        onToggleFallbackRecording(state.isFallbackCaptureActive)
                                    }
                                    state.phase == VoiceCallPhase.LISTENING && state.liveUserPartial.isNotBlank() -> {
                                        onCommitSpeechTurn()
                                    }
                                    // Hands-free CONTINUOUS_VAD listening with no captured speech yet: stay hands-free rather than launching fallback capture
                                    else -> Unit
                                }
                            }
                            .testTag("vc_center_orb"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (visualStyle == 0) {
                            AnimatedAioAppIconVector(
                                phase = phase,
                                amplitude = animatedAmp,
                                breathe = breathe,
                                rippleProgress = rippleProgress,
                                isMuted = state.isMuted,
                                isError = isError,
                                isActiveSpeech = isActiveSpeech,
                                isThinking = isThinking,
                                primaryColor = tokens.glowPrimary,
                                highlightColor = tokens.highlightRim,
                                phaseAccent = phaseAccent,
                                inkColor = colorScheme.onSurface,
                                secondaryInkColor = lerp(colorScheme.onSurface, phaseAccent, 0.35f),
                                nodeCoreColor = colorScheme.surface,
                                errorColor = colorScheme.error,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            DotMatrixVoiceSphere(
                                phase = phase,
                                amplitude = animatedAmp,
                                breathe = breathe,
                                rippleProgress = rippleProgress,
                                isMuted = state.isMuted,
                                isError = isError,
                                isSpeaking = state.phase == VoiceCallPhase.SPEAKING,
                                isListening = state.phase == VoiceCallPhase.LISTENING,
                                isThinking = isThinking,
                                primaryColor = tokens.glowPrimary,
                                secondaryColor = tokens.glowSecondary,
                                highlightColor = tokens.highlightRim,
                                phaseAccent = phaseAccent,
                                errorColor = colorScheme.error,
                                mutedColor = colorScheme.outline,
                                tertiaryColor = colorScheme.tertiary,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (state.isMuted) {
                            Surface(
                                color = mutedBadgeBg.copy(alpha = 0.94f),
                                border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.45f)),
                                shape = CircleShape,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.MicOff,
                                        contentDescription = "Microphone Muted",
                                        tint = mutedBadgeContent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(if (showTranscript) 12.dp else if (isCompact) 18.dp else 28.dp))

                    // Clean live caption & plain-word state indicator (Spec v2 §10.5)
                    val cleanReplyPartial = remember(state.currentReplyPartial) {
                        UniversalVoiceEngine.sanitizeLiveCaption(state.currentReplyPartial)
                    }
                    val stateWord = when {
                        isError -> "Connection issue"
                        state.isMuted -> "Muted"
                        state.phase == VoiceCallPhase.CONNECTING || state.phase == VoiceCallPhase.RECONNECTING -> "Reconnecting"
                        state.phase == VoiceCallPhase.WAITING -> "Rate limit paused"
                        state.phase == VoiceCallPhase.THINKING -> "Thinking"
                        state.phase == VoiceCallPhase.SPEAKING -> "Speaking"
                        state.phase == VoiceCallPhase.LISTENING -> "Listening"
                        else -> "Ready"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stateWord,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 18.sp
                            ),
                            color = if (isError) colorScheme.error else colorScheme.onSurface
                        )
                        if (state.isCallRunning && callSeconds > 0) {
                            Text(
                                text = callTimerFormatted,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val bindingCaption = remember(state.boundConversationTitle, state.accountLabel) {
                        listOfNotNull(
                            state.boundConversationTitle?.takeIf { it.isNotBlank() },
                            state.accountLabel?.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                    }
                    val subtleCaption = when {
                        state.idlePromptVisible -> "Still there? Tap to continue or end the call."
                        state.phase == VoiceCallPhase.WAITING && !state.waitingResetHint.isNullOrBlank() -> "Rate limit reached · ${state.waitingResetHint}"
                        isError && !state.errorMessage.isNullOrBlank() -> state.errorMessage
                        state.liveUserPartial.isNotBlank() -> state.liveUserPartial
                        cleanReplyPartial.isNotBlank() -> cleanReplyPartial
                        bindingCaption.isNotBlank() -> bindingCaption
                        else -> "Connected to this conversation"
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = subtleCaption,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = if (state.liveUserPartial.isNotBlank() || cleanReplyPartial.isNotBlank()) 16.sp else 13.sp,
                            lineHeight = 22.sp
                        ),
                        color = when {
                            isError -> colorScheme.error
                            state.liveUserPartial.isNotBlank() || cleanReplyPartial.isNotBlank() -> colorScheme.onSurface
                            else -> colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .padding(horizontal = 16.dp)
                    )
                    AnimatedVisibility(
                        visible = showTranscript,
                        enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
                    ) {
                        val transcriptListState = rememberLazyListState()
                        LaunchedEffect(state.transcriptTurns.size, showTranscript) {
                            if (showTranscript && state.transcriptTurns.isNotEmpty()) {
                                transcriptListState.animateScrollToItem(state.transcriptTurns.lastIndex)
                            }
                        }
                        Surface(
                            color = colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 440.dp)
                                .padding(top = 12.dp)
                                .heightIn(min = 120.dp, max = if (isCompact) 220.dp else 280.dp)
                                .testTag("vc_transcript_panel")
                        ) {
                            if (state.transcriptTurns.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Start talking — your conversation appears here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                LazyColumn(
                                    state = transcriptListState,
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(state.transcriptTurns) { turn ->
                                        val displayText = if (turn.isUser) turn.text else UniversalVoiceEngine.sanitizeLiveCaption(turn.text).ifBlank { "Done." }
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = if (turn.isUser) Alignment.End else Alignment.Start
                                        ) {
                                            Text(
                                                text = if (turn.isUser) "You" else "AIO",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (turn.isUser) colorScheme.onSurfaceVariant else colorScheme.primary
                                            )
                                            Text(
                                                text = displayText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (turn.isUser) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                                                textAlign = if (turn.isUser) TextAlign.End else TextAlign.Start
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (!state.activeActionReceipt.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = colorScheme.secondaryContainer,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("vc_action_receipt_pill")
                        ) {
                            Text(
                                text = state.activeActionReceipt,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                    if (!state.lastTtsNotice.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = state.lastTtsNotice,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = colorScheme.tertiary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 320.dp)
                                .minimumInteractiveComponentSize()
                                .clickable { showVoiceSettings = true }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag("vc_tts_fallback_notice")
                        )
                    }
                }

                // Clean M3 bottom controls: Mute · Turn Action · Audio Route · End Call (or Start/Retry when stopped)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (isCompact) 14.dp else 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.phase == VoiceCallPhase.IDLE || isError) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onEndCall()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("vc_idle_end_btn")
                                ) {
                                    Icon(Icons.Outlined.CallEnd, null, tint = colorScheme.error, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("End", color = colorScheme.error, style = MaterialTheme.typography.titleSmall)
                                }
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onStartOrRetry()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .widthIn(min = 148.dp, max = 220.dp)
                                        .height(52.dp)
                                        .testTag("start_live_voice_confirm")
                                ) {
                                    Icon(Icons.Outlined.Mic, null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (isError) "Retry" else "Start",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                            }
                            if (isError && state.mode == VoiceCallMode.GEMINI_LIVE) {
                                TextButton(
                                    onClick = onSwitchToUniversal,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Use Mic Mode", color = colorScheme.primary)
                                }
                            }
                        }
                    } else {
                        val hasSendableSpeech = state.phase == VoiceCallPhase.LISTENING &&
                            state.liveUserPartial.isNotBlank() &&
                            !state.liveUserPartial.startsWith("Tap", ignoreCase = true)
                        val canInterrupt = state.phase == VoiceCallPhase.SPEAKING || state.phase == VoiceCallPhase.THINKING

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 20.dp else 26.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = if (state.isMuted) colorScheme.errorContainer else topControlBg,
                                    border = BorderStroke(
                                        1.2.dp,
                                        if (state.isMuted) colorScheme.error.copy(alpha = 0.65f) else topControlBorder
                                    ),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(if (isCompact) 58.dp else 64.dp)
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
                                            tint = if (state.isMuted) colorScheme.onErrorContainer else colorScheme.onSurface,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (state.isMuted) "Unmute" else "Mute",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (state.isMuted) colorScheme.error else colorScheme.onSurfaceVariant
                                )
                            }

                            if (hasSendableSpeech || canInterrupt || state.isFallbackCaptureActive) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        color = colorScheme.primaryContainer,
                                        border = BorderStroke(1.2.dp, activeControlBorder),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .size(if (isCompact) 58.dp else 64.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                when {
                                                    state.isFallbackCaptureActive -> onToggleFallbackRecording(true)
                                                    hasSendableSpeech -> onCommitSpeechTurn()
                                                    canInterrupt -> onInterruptOrSpeakTap()
                                                }
                                            }
                                            .testTag("vc_primary_turn_action_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (canInterrupt) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.Send,
                                                contentDescription = if (canInterrupt) "Interrupt AIO" else "Send speech now",
                                                tint = colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (canInterrupt) "Stop" else "Send",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurface
                                    )
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val nonSpeakerRoute = state.audioRoute != VoiceAudioRoute.SPEAKER
                                Surface(
                                    color = if (nonSpeakerRoute) colorScheme.primaryContainer else topControlBg,
                                    border = BorderStroke(
                                        1.2.dp,
                                        if (nonSpeakerRoute) activeControlBorder else topControlBorder
                                    ),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(if (isCompact) 58.dp else 64.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onCycleAudioRoute()
                                        }
                                        .testTag("vc_audio_route_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = when (state.audioRoute) {
                                                VoiceAudioRoute.SPEAKER -> Icons.AutoMirrored.Outlined.VolumeUp
                                                VoiceAudioRoute.EARPIECE -> Icons.Outlined.PhoneInTalk
                                                VoiceAudioRoute.BLUETOOTH -> Icons.Outlined.BluetoothAudio
                                            },
                                            contentDescription = "Audio output: ${state.audioRoute.label}",
                                            tint = if (nonSpeakerRoute) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = state.audioRoute.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = colorScheme.errorContainer,
                                    border = BorderStroke(1.2.dp, colorScheme.error.copy(alpha = 0.65f)),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(if (isCompact) 58.dp else 64.dp)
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
                                            tint = colorScheme.onErrorContainer,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "End",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            if (showVoiceSettings) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showVoiceSettings = false },
                    sheetState = sheetState,
                    containerColor = colorScheme.surface,
                    contentColor = colorScheme.onSurface
                ) {
                    SyncSheetSystemBars(isDark = tokens.isDark)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.GraphicEq,
                                            contentDescription = null,
                                            tint = colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "AIO Voice Settings",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = SpaceGroteskFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = state.displayBadge(developerMode),
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(onClick = { showVoiceSettings = false }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Close voice settings",
                                    tint = colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 440.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                color = colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Audio Output",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Active route: ${state.audioRoute.label}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onCycleAudioRoute,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Switch", fontSize = 12.sp)
                                    }
                                }
                            }

                            Text(
                                text = if (developerMode) "VOICE PIPELINE" else "Conversation mode",
                                style = if (developerMode) MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily, fontSize = 10.sp) else MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VoicePipelineMode.entries
                                    .filter { developerMode || !it.isExperimental }
                                    .forEach { pipeline ->
                                        FilterChip(
                                            selected = state.pipelineMode == pipeline,
                                            onClick = { onSelectPipeline(pipeline) },
                                            label = { Text(pipeline.title, fontSize = 12.sp) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("vc_sheet_pipeline_${pipeline.name.lowercase()}")
                                        )
                                    }
                            }

                            Surface(
                                color = colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Natural Cloud Voice",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (state.isUsingGeminiNaturalVoice) "Expressive natural voice synthesis" else "Low-latency on-device voice",
                                            fontSize = 11.5.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = state.isUsingGeminiNaturalVoice,
                                        onCheckedChange = { onToggleNaturalVoice() },
                                        modifier = Modifier.testTag("vc_sheet_natural_voice_switch")
                                    )
                                }
                            }

                            Text(
                                text = if (developerMode) "VOICE ENGINE" else "Voice style",
                                style = if (developerMode) MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily, fontSize = 10.sp) else MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.primary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VoiceNaturalnessMode.entries
                                    .filter { developerMode || it != VoiceNaturalnessMode.OPENAI_TTS }
                                    .forEach { mode ->
                                        FilterChip(
                                            selected = state.voiceNaturalnessMode == mode,
                                            onClick = { onSelectVoiceMode(mode) },
                                            label = { Text(VoiceCallUiState.displayModeLabel(mode, developerMode), fontSize = 12.sp) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("vc_sheet_mode_${mode.name.lowercase()}")
                                        )
                                    }
                            }

                            if (state.voiceNaturalnessMode == VoiceNaturalnessMode.GEMINI_NATURAL) {
                                Text(
                                    text = if (developerMode) "AIO PERSONA" else "Voice character",
                                    style = if (developerMode) MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily, fontSize = 10.sp) else MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    GeminiFirebaseAdapter.GEMINI_VOICE_OPTIONS.forEach { persona ->
                                        FilterChip(
                                            selected = state.geminiVoiceName.equals(persona.id, ignoreCase = true),
                                            onClick = { onSelectGeminiVoice(persona.id) },
                                            label = { Text("${persona.label} · ${persona.tone}", fontSize = 12.sp) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("vc_sheet_persona_${persona.id.lowercase()}")
                                        )
                                    }
                                }
                            } else if (state.voiceNaturalnessMode == VoiceNaturalnessMode.AUTO_NEURAL_DEVICE) {
                                if (availableDeviceVoices.isNotEmpty()) {
                                    Text(
                                        text = if (developerMode) "DEVICE VOICES" else "Device voices",
                                        style = if (developerMode) MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily, fontSize = 10.sp) else MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        availableDeviceVoices.take(8).forEach { voice ->
                                            FilterChip(
                                                selected = state.activeVoiceLabel.contains(voice.label, ignoreCase = true),
                                                onClick = { onSelectDeviceVoice(voice.name) },
                                                label = { Text(voice.label, fontSize = 12.sp) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            )
                                        }
                                    }
                                }
                                TextButton(
                                    onClick = onInstallSystemVoices,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Install HD System Voices", color = colorScheme.primary, fontSize = 12.sp)
                                }
                            }

                            Text(
                                text = if (developerMode) {
                                    "SPEECH SPEED · ${String.format(java.util.Locale.US, "%.2fx", state.voiceSpeechRate)}"
                                } else {
                                    "Speaking speed · ${String.format(java.util.Locale.US, "%.2fx", state.voiceSpeechRate)}"
                                },
                                style = if (developerMode) MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily, fontSize = 10.sp) else MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = state.voiceSpeechRate.coerceIn(0.75f, 1.35f),
                                onValueChange = { nextRate ->
                                    onSetVoiceTuning(nextRate, state.voicePitch)
                                },
                                valueRange = 0.75f..1.35f,
                                modifier = Modifier.fillMaxWidth().testTag("vc_sheet_rate_slider")
                            )

                            Text(
                                text = if (developerMode) "SPEECH INPUT" else "Mic detection",
                                style = if (developerMode) MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily, fontSize = 10.sp) else MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VoiceInputEngine.entries.forEach { engine ->
                                    FilterChip(
                                        selected = state.voiceInputEngine == engine,
                                        onClick = { onSelectVoiceInputEngine(engine) },
                                        label = { Text(engine.label, fontSize = 12.sp) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("vc_sheet_input_${engine.name.lowercase()}")
                                    )
                                }
                            }

                            if (!canDrawSystemOverlay) {
                                OutlinedButton(
                                    onClick = onRequestSystemOverlay,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text("Allow floating bubble over other apps", fontSize = 12.sp)
                                }
                            }

                            if (!state.lastTtsNotice.isNullOrBlank()) {
                                Surface(
                                    color = colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = state.lastTtsNotice,
                                        fontSize = 11.sp,
                                        color = colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onAuditionVoice,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Test Voice")
                            }
                            Button(
                                onClick = { showVoiceSettings = false },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Done")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedAioAppIconVector(
    phase: Float,
    amplitude: Float,
    breathe: Float,
    rippleProgress: Float,
    isMuted: Boolean,
    isError: Boolean,
    isActiveSpeech: Boolean,
    isThinking: Boolean,
    primaryColor: Color,
    highlightColor: Color,
    phaseAccent: Color,
    inkColor: Color,
    secondaryInkColor: Color,
    nodeCoreColor: Color,
    errorColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val c = Offset(cx, cy)
        val scale = (if (isMuted) 0.92f else breathe) + amplitude * 0.11f
        val r = size.minDimension * 0.30f * scale

        // Expanding soft ring ripple on live listening/speaking
        if (!isMuted && (isActiveSpeech || isThinking)) {
            val pulseR = r * (1.05f + rippleProgress * 0.42f)
            drawCircle(
                color = phaseAccent.copy(alpha = (1f - rippleProgress) * 0.34f),
                radius = pulseR,
                center = c,
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        // Soft interior aura mirroring ic_launcher_foreground.xml
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to (if (isError) errorColor else primaryColor).copy(alpha = if (isMuted) 0.04f else 0.22f + amplitude * 0.18f),
                0.70f to highlightColor.copy(alpha = if (isMuted) 0.02f else 0.08f),
                1.0f to Color.Transparent,
                center = c,
                radius = r * 1.38f
            ),
            radius = r * 1.38f,
            center = c
        )

        val strokeWidth = (r * 0.145f).coerceIn(3.5.dp.toPx(), 10.dp.toPx())
        val mainTint = when {
            isError -> errorColor
            isMuted -> inkColor.copy(alpha = 0.26f)
            else -> inkColor
        }
        val sweepArc2Tint = when {
            isError -> errorColor.copy(alpha = 0.78f)
            isMuted -> inkColor.copy(alpha = 0.18f)
            else -> secondaryInkColor
        }

        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val glowStroke = Stroke(width = strokeWidth * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        val baseRotationDeg = if (isMuted) 0f else (sin(phase * 0.5f) * 14f) + (if (isThinking) phase * 180f / PI.toFloat() else 0f)
        val flex = if (isMuted) 0f else (0.045f + amplitude * 0.14f) * sin(phase * 2.0f)
        val flex2 = if (isMuted) 0f else (0.045f + amplitude * 0.14f) * cos(phase * 1.7f)

        withTransform({
            rotate(degrees = baseRotationDeg, pivot = c)
        }) {
            if (!isMuted) {
                drawCircle(
                    color = phaseAccent.copy(alpha = 0.18f + amplitude * 0.18f),
                    radius = r,
                    center = c,
                    style = glowStroke
                )
            }

            drawCircle(
                color = mainTint,
                radius = r,
                center = c,
                style = stroke
            )

            val arc1 = Path().apply {
                moveTo(cx - 0.55f * r, cy - 0.835f * r)
                cubicTo(
                    cx - (0.51f + flex) * r, cy + (0.02f + flex) * r,
                    cx + (0.04f - flex) * r, cy + (0.37f + flex) * r,
                    cx + 0.91f * r, cy + 0.415f * r
                )
            }
            if (!isMuted) {
                drawPath(path = arc1, color = primaryColor.copy(alpha = 0.22f + amplitude * 0.18f), style = glowStroke)
            }
            drawPath(path = arc1, color = mainTint, style = stroke)

            val arc2 = Path().apply {
                moveTo(cx + 0.67f * r, cy - 0.742f * r)
                cubicTo(
                    cx - (0.43f - flex2) * r, cy - (0.49f + flex2) * r,
                    cx - (0.65f + flex2) * r, cy + (0.16f - flex2) * r,
                    cx - 0.34f * r, cy + 0.940f * r
                )
            }
            if (!isMuted) {
                drawPath(path = arc2, color = highlightColor.copy(alpha = 0.22f + amplitude * 0.16f), style = glowStroke)
            }
            drawPath(path = arc2, color = sweepArc2Tint, style = stroke)

            if (!isMuted) {
                val nodeAngle = phase * (if (isActiveSpeech) 1.5f else 1.0f)
                val nx = cx + cos(nodeAngle) * r
                val ny = cy + sin(nodeAngle) * r
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(inkColor, phaseAccent.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(nx, ny),
                        radius = strokeWidth * 2.1f
                    ),
                    radius = strokeWidth * 2.1f,
                    center = Offset(nx, ny)
                )
                drawCircle(
                    color = nodeCoreColor,
                    radius = strokeWidth * 0.62f,
                    center = Offset(nx, ny)
                )
            }
        }
    }
}

@Composable
private fun DotMatrixVoiceSphere(
    phase: Float,
    amplitude: Float,
    breathe: Float,
    rippleProgress: Float,
    isMuted: Boolean,
    isError: Boolean,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    highlightColor: Color,
    phaseAccent: Color,
    errorColor: Color,
    mutedColor: Color,
    tertiaryColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val center = Offset(cx, cy)
        val maxRadius = size.minDimension * 0.43f *
            ((if (isMuted) 0.92f else breathe) + amplitude * 0.09f)

        if (!isMuted && (isListening || isSpeaking)) {
            val pulseR = maxRadius * (0.94f + rippleProgress * 0.20f)
            drawCircle(
                color = phaseAccent.copy(alpha = (1f - rippleProgress) * 0.28f),
                radius = pulseR,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )
        }

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = if (isMuted) 0.06f else 0.22f),
                    secondaryColor.copy(alpha = if (isMuted) 0.02f else 0.10f),
                    Color.Transparent
                ),
                center = center,
                radius = maxRadius * 1.06f
            ),
            radius = maxRadius * 1.06f,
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
            isMuted -> 0.015f
            isSpeaking -> 0.12f + amplitude * 0.18f
            isListening -> 0.07f + amplitude * 0.14f
            isThinking -> 0.09f
            else -> 0.035f
        }

        val cLow = primaryColor
        val cMid = highlightColor
        val cHigh = lerp(secondaryColor, tertiaryColor, 0.45f)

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
                (1f + if (isSpeaking) amplitude * 0.24f else 0f)
            val gradientMix = ((d.normX * 0.45f - d.normY * 0.45f) + 0.5f).coerceIn(0f, 1f)
            val baseDotColor = when {
                isError -> errorColor
                isMuted -> mutedColor
                gradientMix < 0.48f -> lerp(cLow, cMid, gradientMix / 0.48f)
                else -> lerp(cMid, cHigh, (gradientMix - 0.48f) / 0.52f)
            }
            val dotAlpha = (0.14f + depth * 0.84f).coerceIn(0.12f, 0.98f)
            drawCircle(
                color = baseDotColor.copy(alpha = dotAlpha),
                radius = dotRadius,
                center = Offset(d.x, d.y)
            )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PastedSourceViewerSheet(
    artifact: LocalSourceArtifactEntity,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val lines = remember(artifact.id, artifact.content) { artifact.content.lines() }
    val listState = rememberLazyListState()

    var searchQuery by remember(artifact.id) { mutableStateOf("") }
    var jumpLineInput by remember(artifact.id) { mutableStateOf("") }

    val matchingIndices = remember(lines, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else lines.mapIndexedNotNull { idx, line ->
            if (line.contains(q, ignoreCase = true)) idx else null
        }
    }
    var activeMatchPos by remember(searchQuery, artifact.id) { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("pasted_source_viewer_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artifact.label,
                        fontFamily = SpaceGroteskFamily,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${lines.size} lines · ${artifact.charCount} chars · Full source",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(artifact.content))
                            Toast.makeText(context, "Copied pasted source to clipboard", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("copy_pasted_artifact_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy full source"
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_pasted_artifact_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close source viewer"
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.pasted_source_search_hint), maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    trailingIcon = {
                        if (matchingIndices.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    val next = (activeMatchPos + 1) % matchingIndices.size
                                    activeMatchPos = next
                                    scope.launch { listState.animateScrollToItem(matchingIndices[next]) }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("${activeMatchPos + 1}/${matchingIndices.size}", fontSize = 11.sp)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pasted_source_search_input")
                )

                OutlinedTextField(
                    value = jumpLineInput,
                    onValueChange = { raw -> jumpLineInput = raw.filter { it.isDigit() }.take(6) },
                    placeholder = { Text(stringResource(R.string.pasted_source_jump_hint), maxLines = 1) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .width(92.dp)
                        .testTag("pasted_source_jump_input")
                )

                OutlinedButton(
                    onClick = {
                        val target = (jumpLineInput.toIntOrNull() ?: 1).coerceIn(1, lines.size.coerceAtLeast(1)) - 1
                        scope.launch { listState.animateScrollToItem(target) }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pasted_source_jump_btn")
                ) {
                    Text("Go")
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 460.dp)
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pasted_source_lazy_list")
                ) {
                    itemsIndexed(lines) { idx, line ->
                        val isMatch = searchQuery.isNotBlank() && line.contains(searchQuery.trim(), ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isMatch) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
                                    else Color.Transparent
                                )
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = (idx + 1).toString().padStart(4, ' '),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            )
                            Text(
                                text = line.ifEmpty { " " },
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllAttachmentsSheet(
    attachments: List<ChatAttachment>,
    onRemoveAttachment: (Int) -> Unit,
    onPreviewTextAttachment: (ChatAttachment) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .testTag("all_attachments_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.attachments_tray_title, attachments.size),
                    fontFamily = SpaceGroteskFamily,
                    style = MaterialTheme.typography.titleMedium
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("all_attachments_close_btn")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close attachments")
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(attachments) { idx, att ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !att.textSnippet.isNullOrBlank()) {
                                onPreviewTextAttachment(att)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val bmp = att.bitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = att.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.AttachFile,
                                            contentDescription = att.name,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = att.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val linesCount = att.textSnippet?.lines()?.size ?: 0
                                Text(
                                    text = if (linesCount > 0) "${att.mimeType} · $linesCount lines" else att.mimeType,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!att.textSnippet.isNullOrBlank()) {
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(att.textSnippet))
                                        Toast.makeText(context, "Copied ${att.name}", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy ${att.name}")
                                }
                            }
                            IconButton(
                                onClick = { onRemoveAttachment(idx) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("all_attachments_remove_$idx")
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove ${att.name}")
                            }
                        }
                    }
                }
            }
        }
    }
}

