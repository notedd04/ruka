package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ProviderId
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.core.security.WorkspaceAuthSnapshot
import com.example.core.security.readRuntimeSigningSha1AndSha256
import com.example.data.local.AppPreferences
import com.example.data.local.VoiceInputEngine
import com.example.data.local.VoiceNaturalnessMode
import com.example.engine.GithubDeviceCodePrompt
import com.example.engine.NaturalVoiceOption
import com.example.engine.OffloadedTaskState
import com.example.engine.RemoteComputeState
import com.example.gemini.android.DiagnosticsMetrics
import com.example.gemini.android.GeminiWebSignInActivity
import com.example.gemini.android.WebAccountRecord
import com.example.gemini.android.WebSessionVault
import com.example.gemini.protocol.GeminiConnectionMode
import com.example.gemini.protocol.MediaDeliveryPreference
import com.example.gemini.protocol.RateLimitSwitchPolicy
import com.example.gemini.protocol.WebAccountState
import com.example.ui.components.AioBadgeTone
import com.example.ui.components.AioConfirmDialog
import com.example.ui.components.AioEmptyState
import com.example.ui.components.AioGroupDivider
import com.example.ui.components.AioPrimaryButton
import com.example.ui.components.AioSecondaryButton
import com.example.ui.components.AioSegmentedRow
import com.example.ui.components.AioSettingsGroup
import com.example.ui.components.AioSettingsRow
import com.example.ui.components.AioSettingsToggleRow
import com.example.ui.components.AioSpacing
import com.example.ui.components.AioStatusBadge
import com.example.ui.components.AioSubScreenScaffold
import com.example.ui.components.NeumorphicGlassIconBadge
import com.example.ui.components.StudioIconKind
import com.example.ui.components.SyncSheetSystemBars
import com.example.ui.theme.IconCostume
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.resolveAioVisualTokens
import com.example.viewmodel.SyncStatusUi
import com.example.voice.VoiceCallUiState
import com.google.firebase.auth.FirebaseUser
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SettingsSubRoute {
    MAIN,
    GEMINI_CONNECTION,
    CONNECTED_SERVICES,
    BACKUP_SYNC,
    VOICE,
    DUSK_STORAGE,
    COLOURS_ICON,
    MODELS_KEYS,
    DIAGNOSTICS,
    APP_SIGNING,
    COMPUTE_BRIDGE,
    RENDER_TEST_PAGE
}

@Composable
fun GeminiConnectionSubScreen(
    preferences: AppPreferences,
    webAccounts: List<WebAccountRecord>,
    activeWebAccount: WebAccountRecord?,
    mediaCacheUsedBytes: Long,
    mediaSavedUsedBytes: Long,
    onBack: () -> Unit,
    onSetConnectionMode: (GeminiConnectionMode) -> Unit,
    onSelectWebAccount: (String) -> Unit,
    onSaveWebAccountCookies: (existingId: String?, label: String, cookieHeader: String) -> Unit,
    onRenameWebAccount: (accountId: String, newLabel: String) -> Unit,
    onTestWebAccount: (accountId: String) -> Unit,
    onDisconnectWebAccount: (accountId: String) -> Unit,
    onRemoveWebAccount: (accountId: String) -> Unit,
    onSetRateLimitPolicy: (RateLimitSwitchPolicy) -> Unit,
    onSetMediaDelivery: (MediaDeliveryPreference) -> Unit,
    onSetMediaCacheCapMb: (Int) -> Unit,
    onClearMediaCache: () -> Unit,
    onOpenModelsKeys: () -> Unit,
    onOpenGoogleSignIn: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onRefreshVault: () -> Unit
) {
    var showModeMenu by remember { mutableStateOf(false) }
    var showConnectSheet by remember { mutableStateOf(false) }
    var initialMethodStep by remember { mutableIntStateOf(0) }
    var targetAccountForAuth by remember { mutableStateOf<WebAccountRecord?>(null) }
    var renamingAccount by remember { mutableStateOf<WebAccountRecord?>(null) }
    var confirmDisconnect by remember { mutableStateOf<WebAccountRecord?>(null) }
    var confirmRemove by remember { mutableStateOf<WebAccountRecord?>(null) }

    val webSignInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        onRefreshVault()
        val status = res.data?.getStringExtra(GeminiWebSignInActivity.RESULT_STATUS).orEmpty()
        when (status) {
            GeminiWebSignInActivity.FALLBACK_PASTE_HEADER -> {
                initialMethodStep = 1
                showConnectSheet = true
            }
            GeminiWebSignInActivity.FALLBACK_MANUAL_FIELDS -> {
                initialMethodStep = 2
                showConnectSheet = true
            }
            GeminiWebSignInActivity.RESULT_OK_CONNECTED -> {
                val id = res.data?.getStringExtra(GeminiWebSignInActivity.RESULT_ACCOUNT_ID)
                if (!id.isNullOrBlank()) {
                    onSelectWebAccount(id)
                }
            }
        }
    }

    val statusText = remember(activeWebAccount) {
        formatWebAccountStatusText(activeWebAccount)
    }

    AioSubScreenScaffold(
        title = "Gemini connection",
        subtitle = statusText,
        onBack = onBack,
        testTag = "gemini_connection_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                AioSettingsGroup(
                    title = "Connection route",
                    footer = "Your chosen route never switches silently. Saved web sessions stay encrypted on this device."
                ) {
                    Box {
                        AioSettingsRow(
                            title = "Gemini connection",
                            subtitle = when (preferences.geminiConnectionMode) {
                                GeminiConnectionMode.GEMINI_API -> "Official API key route"
                                GeminiConnectionMode.GOOGLE_ACCOUNT -> "Firebase Google sign-in route"
                                GeminiConnectionMode.WEB_SESSION -> "Signed-in Gemini web session"
                            },
                            value = preferences.geminiConnectionMode.label,
                            badgeText = if (preferences.geminiConnectionMode == GeminiConnectionMode.WEB_SESSION) {
                                val pct = activeWebAccount?.usageSnapshot?.currentPercent
                                if (pct != null) "Web · $pct%" else "Web"
                            } else null,
                            badgeTone = when (activeWebAccount?.state) {
                                WebAccountState.ACTIVE -> AioBadgeTone.POSITIVE
                                WebAccountState.LIMITED -> AioBadgeTone.WARNING
                                WebAccountState.EXPIRED, WebAccountState.NEEDS_REAUTH -> AioBadgeTone.DANGER
                                else -> AioBadgeTone.NEUTRAL
                            },
                            onClick = { showModeMenu = true },
                            testTag = "gemini_mode_dropdown"
                        )
                        DropdownMenu(
                            expanded = showModeMenu,
                            onDismissRequest = { showModeMenu = false }
                        ) {
                            GeminiConnectionMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(mode.label) },
                                    onClick = {
                                        showModeMenu = false
                                        onSetConnectionMode(mode)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (preferences.geminiConnectionMode == GeminiConnectionMode.GEMINI_API) {
                item {
                    AioSettingsGroup(title = "Gemini API") {
                        AioSettingsRow(
                            title = "API keys and default model",
                            subtitle = "Configure your Gemini API key in Models and keys.",
                            onClick = onOpenModelsKeys,
                            testTag = "gemini_api_route_row"
                        )
                    }
                }
            } else if (preferences.geminiConnectionMode == GeminiConnectionMode.GOOGLE_ACCOUNT) {
                item {
                    AioSettingsGroup(title = "Google account") {
                        AioSettingsRow(
                            title = "Manage Google sign-in",
                            subtitle = "Firebase AI Logic uses your signed-in Google account.",
                            onClick = onOpenGoogleSignIn,
                            testTag = "gemini_google_route_row"
                        )
                    }
                }
            } else {
                // Web session panel
                item {
                    if (webAccounts.isEmpty()) {
                        AioEmptyState(
                            icon = Icons.Outlined.CloudSync,
                            heading = "Connect your Gemini account",
                            sentence = "Sign in on Google's page or paste session cookies to stream replies, usage meters, and generated media.",
                            actionLabel = "Connect Gemini",
                            onAction = {
                                targetAccountForAuth = null
                                initialMethodStep = 0
                                showConnectSheet = true
                            }
                        )
                    } else {
                        AioSettingsGroup(title = "Accounts (${webAccounts.size})") {
                            webAccounts.forEachIndexed { idx, acct ->
                                if (idx > 0) AioGroupDivider()
                                val isActive = acct.id == activeWebAccount?.id
                                val (badgeLabel, tone) = when (acct.state) {
                                    WebAccountState.ACTIVE -> "Connected" to AioBadgeTone.POSITIVE
                                    WebAccountState.LIMITED -> {
                                        val reset = acct.usageSnapshot.currentResetAt?.takeIf { it.isNotBlank() }
                                        (if (reset != null) "Limited until $reset" else "Limited") to AioBadgeTone.WARNING
                                    }
                                    WebAccountState.EXPIRED, WebAccountState.NEEDS_REAUTH -> "Reconnect needed" to AioBadgeTone.DANGER
                                    WebAccountState.DISABLED -> "Disabled" to AioBadgeTone.NEUTRAL
                                }
                                Column {
                                    AioSettingsRow(
                                        title = if (isActive) "${acct.label} (active)" else acct.label,
                                        subtitle = buildUsageOneLiner(acct),
                                        badgeText = badgeLabel,
                                        badgeTone = tone,
                                        onClick = { onSelectWebAccount(acct.id) },
                                        testTag = "web_account_row_${acct.id}"
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = AioSpacing.lg, end = AioSpacing.sm, bottom = AioSpacing.sm),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = { onTestWebAccount(acct.id) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) { Text("Test") }
                                        TextButton(
                                            onClick = { renamingAccount = acct },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) { Text("Rename") }
                                        TextButton(
                                            onClick = {
                                                targetAccountForAuth = acct
                                                initialMethodStep = 0
                                                showConnectSheet = true
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) { Text("Reconnect") }
                                        Spacer(Modifier.weight(1f))
                                        TextButton(
                                            onClick = { confirmDisconnect = acct },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Disconnect", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                            AioGroupDivider()
                            Box(modifier = Modifier.padding(AioSpacing.lg)) {
                                AioPrimaryButton(
                                    text = "Add account",
                                    icon = Icons.Outlined.Add,
                                    onClick = {
                                        targetAccountForAuth = null
                                        initialMethodStep = 0
                                        showConnectSheet = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("web_session_add_account_btn")
                                )
                            }
                        }
                    }
                }

                if (activeWebAccount != null) {
                    item {
                        val snap = activeWebAccount.usageSnapshot
                        val readStamp = snap.readAtMillis?.let {
                            "read at ${SimpleDateFormat("HH:mm", Locale.US).format(Date(it))}"
                        } ?: if (snap.isEstimated) "estimated" else "checking"

                        AioSettingsGroup(title = "Usage meter") {
                            AioSettingsRow(
                                title = "Current usage",
                                subtitle = if (snap.currentResetAt != null) "Resets ${snap.currentResetAt} · $readStamp" else readStamp,
                                value = snap.currentPercent?.let { "$it% used" } ?: "checking",
                                showChevron = false
                            )
                            AioGroupDivider()
                            AioSettingsRow(
                                title = "Weekly limit",
                                subtitle = if (snap.weeklyResetAt != null) "Resets ${snap.weeklyResetAt} · $readStamp" else readStamp,
                                value = snap.weeklyPercent?.let { "$it% used" } ?: "checking",
                                showChevron = false
                            )
                        }
                    }
                }

                item {
                    AioSettingsGroup(
                        title = "When a limit is reached",
                        footer = "Switching accounts to get around limits is your decision on your own accounts and may breach Google's terms of service, so Ask me is the default."
                    ) {
                        RateLimitSwitchPolicy.entries.forEachIndexed { idx, policy ->
                            if (idx > 0) AioGroupDivider()
                            val selected = preferences.rateLimitSwitchPolicy == policy
                            AioSettingsRow(
                                title = policy.label,
                                subtitle = when (policy) {
                                    RateLimitSwitchPolicy.ASK_ME -> "Ask with one tap to switch account or model"
                                    RateLimitSwitchPolicy.AUTO_SWITCH -> "Move immediately to your next ready account"
                                    RateLimitSwitchPolicy.WAIT_FOR_RESET -> "Stay on this account and wait for reset"
                                },
                                badgeText = if (selected) "Selected" else null,
                                badgeTone = AioBadgeTone.ACCENT,
                                showChevron = false,
                                onClick = { onSetRateLimitPolicy(policy) },
                                testTag = "rate_limit_policy_${policy.name.lowercase()}"
                            )
                        }
                    }
                }

                item {
                    val cacheMb = mediaCacheUsedBytes / (1024f * 1024f)
                    val savedMb = mediaSavedUsedBytes / (1024f * 1024f)
                    AioSettingsGroup(
                        title = "Media delivery",
                        footer = "Cached playback files clean automatically when full. Files only move to permanent storage when you tap Save."
                    ) {
                        AioSettingsRow(
                            title = "Stream and save on tap",
                            subtitle = if (preferences.mediaDeliveryPreference == MediaDeliveryPreference.STREAM_FIRST) {
                                "Play audio immediately while streaming"
                            } else {
                                "Stream with small bounded cache before saving"
                            },
                            value = preferences.mediaDeliveryPreference.label,
                            showChevron = false,
                            onClick = {
                                val next = if (preferences.mediaDeliveryPreference == MediaDeliveryPreference.STREAM_FIRST) {
                                    MediaDeliveryPreference.STREAM_AND_CACHE
                                } else {
                                    MediaDeliveryPreference.STREAM_FIRST
                                }
                                onSetMediaDelivery(next)
                            }
                        )
                        AioGroupDivider()
                        Column(modifier = Modifier.padding(AioSpacing.lg), verticalArrangement = Arrangement.spacedBy(AioSpacing.xs)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Cache limit", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium))
                                Text("${preferences.webMediaCacheCapMb} MB", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                text = "Used: ${"%.1f".format(cacheMb)} MB cache · ${"%.1f".format(savedMb)} MB saved",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = preferences.webMediaCacheCapMb.toFloat(),
                                onValueChange = { onSetMediaCacheCapMb(it.toInt()) },
                                valueRange = 16f..256f
                            )
                        }
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Clear playback cache",
                            destructive = true,
                            showChevron = false,
                            onClick = onClearMediaCache,
                            testTag = "clear_media_cache_row"
                        )
                    }
                }

                if (activeWebAccount != null && activeWebAccount.modelsOffered.isNotEmpty()) {
                    item {
                        AioSettingsGroup(title = "Models on ${activeWebAccount.label}") {
                            activeWebAccount.modelsOffered.forEachIndexed { idx, model ->
                                if (idx > 0) AioGroupDivider()
                                AioSettingsRow(
                                    title = model.displayName,
                                    subtitle = if (model.isAlwaysAvailable) "Always available tier" else "Standard usage tier",
                                    badgeText = if (model.isAlwaysAvailable) "Fast" else "Standard",
                                    badgeTone = if (model.isAlwaysAvailable) AioBadgeTone.POSITIVE else AioBadgeTone.NEUTRAL,
                                    showChevron = false
                                )
                            }
                        }
                    }
                }

                if (preferences.developerMode) {
                    item {
                        AioSettingsGroup(title = "Developer") {
                            AioSettingsRow(
                                title = "Diagnostics and raw frames",
                                subtitle = "Bootstrap timing, failure breakdown, and redacted frames",
                                onClick = onOpenDiagnostics,
                                testTag = "gemini_open_diagnostics_row"
                            )
                        }
                    }
                }

                if (activeWebAccount != null) {
                    item {
                        AioSettingsGroup {
                            AioSettingsRow(
                                title = "Disconnect this account",
                                destructive = true,
                                showChevron = false,
                                onClick = { confirmDisconnect = activeWebAccount },
                                testTag = "disconnect_active_web_account_row"
                            )
                            AioGroupDivider()
                            AioSettingsRow(
                                title = "Remove account",
                                destructive = true,
                                showChevron = false,
                                onClick = { confirmRemove = activeWebAccount },
                                testTag = "remove_active_web_account_row"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConnectSheet) {
        val context = LocalContext.current
        ConnectGeminiModalSheet(
            initialMethod = initialMethodStep,
            defaultLabel = targetAccountForAuth?.label ?: "Account ${webAccounts.size + 1}",
            onLaunchWebSignIn = { label ->
                showConnectSheet = false
                webSignInLauncher.launch(
                    GeminiWebSignInActivity.createIntent(
                        context = context,
                        existingAccountId = targetAccountForAuth?.id,
                        accountLabel = label
                    )
                )
            },
            onSaveCookieHeader = { label, header ->
                showConnectSheet = false
                onSaveWebAccountCookies(targetAccountForAuth?.id, label, header)
            },
            onSaveManualPair = { label, psid, psidts ->
                showConnectSheet = false
                onSaveWebAccountCookies(
                    targetAccountForAuth?.id,
                    label,
                    WebSessionVault.buildFromManualPair(psid, psidts)
                )
            },
            onDismiss = { showConnectSheet = false }
        )
    }

    renamingAccount?.let { acct ->
        var labelDraft by remember(acct.id) { mutableStateOf(acct.label) }
        AlertDialog(
            onDismissRequest = { renamingAccount = null },
            title = { Text("Rename account") },
            text = {
                OutlinedTextField(
                    value = labelDraft,
                    onValueChange = { labelDraft = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameWebAccount(acct.id, labelDraft)
                        renamingAccount = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { renamingAccount = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    confirmDisconnect?.let { acct ->
        AioConfirmDialog(
            title = "Disconnect ${acct.label}?",
            message = "This wipes saved session cookies for ${acct.label} and clears web cookies on this device.",
            confirmLabel = "Disconnect",
            destructive = true,
            onConfirm = {
                onDisconnectWebAccount(acct.id)
                confirmDisconnect = null
            },
            onDismiss = { confirmDisconnect = null }
        )
    }

    confirmRemove?.let { acct ->
        AioConfirmDialog(
            title = "Remove ${acct.label}?",
            message = "This deletes ${acct.label} and wipes its cookies from the encrypted vault.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                onRemoveWebAccount(acct.id)
                confirmRemove = null
            },
            onDismiss = { confirmRemove = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectGeminiModalSheet(
    initialMethod: Int,
    defaultLabel: String,
    onLaunchWebSignIn: (String) -> Unit,
    onSaveCookieHeader: (String, String) -> Unit,
    onSaveManualPair: (String, String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var methodIdx by remember(initialMethod) { mutableIntStateOf(initialMethod.coerceIn(0, 2)) }
    var labelDraft by remember(defaultLabel) { mutableStateOf(defaultLabel) }
    var cookieHeaderDraft by remember { mutableStateOf("") }
    var psidDraft by remember { mutableStateOf("") }
    var psidtsDraft by remember { mutableStateOf("") }
    var showPsid by remember { mutableStateOf(false) }
    var showPsidts by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        SyncSheetSystemBars(isDark = LocalAioVisualTokens.current.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AioSpacing.lg, vertical = AioSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.md)
        ) {
            Text(
                text = "Connect Gemini",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = SpaceGroteskFamily)
            )
            Text(
                text = "AIO reads only its own in-app sign-in window; it cannot read Chrome tabs or Custom Tabs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = labelDraft,
                onValueChange = { labelDraft = it },
                label = { Text("Account label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            AioSegmentedRow(
                options = listOf("Google sign-in", "Paste header", "Two cookies"),
                selectedIndex = methodIdx,
                onSelect = { methodIdx = it },
                testTagPrefix = "connect_gemini_method"
            )

            when (methodIdx) {
                0 -> {
                    Text(
                        text = "Opens Google's sign-in page inside AIO and verifies the session before saving.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AioPrimaryButton(
                        text = "Connect with Google",
                        onClick = { onLaunchWebSignIn(labelDraft.ifBlank { defaultLabel }) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_gemini_webview_btn")
                    )
                }
                1 -> {
                    OutlinedTextField(
                        value = cookieHeaderDraft,
                        onValueChange = { cookieHeaderDraft = it },
                        label = { Text("Full Cookie header") },
                        placeholder = { Text("__Secure-1PSID=...; __Secure-1PSIDTS=...") },
                        visualTransformation = PasswordVisualTransformation(),
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_gemini_header_input")
                    )
                    AioPrimaryButton(
                        text = "Validate and save",
                        enabled = cookieHeaderDraft.contains("__Secure-1PSID", ignoreCase = true),
                        onClick = { onSaveCookieHeader(labelDraft.ifBlank { defaultLabel }, cookieHeaderDraft) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_gemini_header_save_btn")
                    )
                }
                else -> {
                    OutlinedTextField(
                        value = psidDraft,
                        onValueChange = { psidDraft = it },
                        label = { Text("__Secure-1PSID (required)") },
                        visualTransformation = if (showPsid) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showPsid = !showPsid }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = if (showPsid) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showPsid) "Hide cookie" else "Show cookie"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_gemini_psid_input")
                    )
                    OutlinedTextField(
                        value = psidtsDraft,
                        onValueChange = { psidtsDraft = it },
                        label = { Text("__Secure-1PSIDTS (optional)") },
                        visualTransformation = if (showPsidts) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showPsidts = !showPsidts }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = if (showPsidts) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showPsidts) "Hide cookie" else "Show cookie"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_gemini_psidts_input")
                    )
                    AioPrimaryButton(
                        text = "Validate and save",
                        enabled = psidDraft.isNotBlank(),
                        onClick = {
                            onSaveManualPair(
                                labelDraft.ifBlank { defaultLabel },
                                psidDraft,
                                psidtsDraft.takeIf { it.isNotBlank() }
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_gemini_manual_save_btn")
                    )
                }
            }
            Spacer(Modifier.height(AioSpacing.md))
        }
    }
}

@Composable
fun ConnectedServicesSubScreen(
    currentUser: FirebaseUser?,
    isOnline: Boolean,
    workspaceSnapshot: WorkspaceAuthSnapshot,
    remoteComputeState: RemoteComputeState,
    onBack: () -> Unit,
    onRequestWorkspaceConsent: (String?) -> Unit,
    onOpenComputeBridge: () -> Unit,
    onOpenAccountPage: () -> Unit
) {
    var showGoogleDetails by remember { mutableStateOf(false) }

    AioSubScreenScaffold(
        title = "Connected services",
        onBack = onBack,
        testTag = "connected_services_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                val googleConnected = workspaceSnapshot.statuses.count { it.connected }
                val googleBlocked = workspaceSnapshot.statuses.any { it.apiBlocked }
                val (googleBadge, googleTone) = when {
                    googleBlocked -> "Needs access" to AioBadgeTone.WARNING
                    currentUser != null && googleConnected > 0 -> "Ready" to AioBadgeTone.POSITIVE
                    else -> "Not set up" to AioBadgeTone.NEUTRAL
                }
                val (ghBadge, ghTone) = if (remoteComputeState.githubConnected) {
                    "Ready" to AioBadgeTone.POSITIVE
                } else {
                    "Not set up" to AioBadgeTone.NEUTRAL
                }
                val (colabBadge, colabTone) = if (remoteComputeState.bridgeHealth.reachable) {
                    "Ready" to AioBadgeTone.POSITIVE
                } else {
                    "Not set up" to AioBadgeTone.NEUTRAL
                }

                AioSettingsGroup(title = "Services") {
                    AioSettingsRow(
                        title = "Google services",
                        subtitle = if (currentUser != null) "$googleConnected services active" else "Sign in with Google to connect",
                        badgeText = googleBadge,
                        badgeTone = googleTone,
                        onClick = { showGoogleDetails = !showGoogleDetails },
                        testTag = "connected_google_services_row"
                    )
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "GitHub Codespaces",
                        subtitle = if (remoteComputeState.githubConnected) {
                            "@${remoteComputeState.githubUsername.ifBlank { "connected" }}"
                        } else "Connect GitHub repository and codespaces",
                        badgeText = ghBadge,
                        badgeTone = ghTone,
                        onClick = onOpenComputeBridge,
                        testTag = "connected_github_row"
                    )
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Colab compute",
                        subtitle = remoteComputeState.bridgeHealth.detail,
                        badgeText = colabBadge,
                        badgeTone = colabTone,
                        onClick = onOpenComputeBridge,
                        testTag = "connected_colab_row"
                    )
                }
            }

            if (showGoogleDetails) {
                item {
                    AioSettingsGroup(title = "Google services") {
                        workspaceSnapshot.statuses.forEachIndexed { idx, res ->
                            if (idx > 0) AioGroupDivider()
                            val (badge, tone) = when {
                                res.apiBlocked -> "Needs access" to AioBadgeTone.WARNING
                                res.connected -> "Ready" to AioBadgeTone.POSITIVE
                                else -> "Not set up" to AioBadgeTone.NEUTRAL
                            }
                            AioSettingsRow(
                                title = res.serviceName,
                                subtitle = res.details,
                                badgeText = badge,
                                badgeTone = tone,
                                showChevron = false
                            )
                        }
                        if (currentUser != null && !workspaceSnapshot.hasWorkspaceConsent) {
                            AioGroupDivider()
                            Box(modifier = Modifier.padding(AioSpacing.lg)) {
                                AioPrimaryButton(
                                    text = if (workspaceSnapshot.statuses.any { it.apiBlocked }) "Fix access" else "Grant all scopes",
                                    enabled = isOnline,
                                    onClick = { onRequestWorkspaceConsent(null) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else if (currentUser == null) {
                            AioGroupDivider()
                            AioSettingsRow(
                                title = "Sign in with Google",
                                onClick = onOpenAccountPage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BackupSyncSubScreen(
    currentUser: FirebaseUser?,
    isOnline: Boolean,
    syncStatus: SyncStatusUi,
    onBack: () -> Unit,
    onTriggerCloudSync: () -> Unit,
    onBackupWorkspacesToDrive: () -> Unit,
    onExportWorkspacesJson: () -> String,
    onImportWorkspacesJson: (String) -> Result<String>,
    onWorkspaceActionFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val payload = onExportWorkspacesJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                } ?: error("Cannot write destination file")
            }.fold(
                onSuccess = { onWorkspaceActionFeedback("Saved local workspace backup (.json).") },
                onFailure = { err -> onWorkspaceActionFeedback("Local save failed: ${err.localizedMessage ?: "error"}") }
            )
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Cannot read selected file")
                onImportWorkspacesJson(raw).getOrThrow()
            }.fold(
                onSuccess = { msg -> onWorkspaceActionFeedback(msg) },
                onFailure = { err -> onWorkspaceActionFeedback("Restore failed: ${err.localizedMessage ?: "invalid JSON"}") }
            )
        }
    }

    val syncBadge = when (syncStatus) {
        is SyncStatusUi.Syncing -> "Syncing" to AioBadgeTone.ACCENT
        is SyncStatusUi.Success -> "Synced" to AioBadgeTone.POSITIVE
        is SyncStatusUi.Error -> "Sync issue" to AioBadgeTone.DANGER
        else -> (if (currentUser != null) "Ready" else "Local") to AioBadgeTone.NEUTRAL
    }

    AioSubScreenScaffold(
        title = "Backup and sync",
        onBack = onBack,
        testTag = "backup_sync_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                AioSettingsGroup(title = "Cloud sync") {
                    AioSettingsRow(
                        title = "Firebase sync status",
                        subtitle = when (syncStatus) {
                            is SyncStatusUi.Success -> "Last synced ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(syncStatus.report.timestampMillis))}"
                            is SyncStatusUi.Error -> syncStatus.message
                            else -> if (currentUser != null) "Signed in as ${currentUser.email}" else "Sign in with Google for cloud sync"
                        },
                        badgeText = syncBadge.first,
                        badgeTone = syncBadge.second,
                        showChevron = false
                    )
                    AioGroupDivider()
                    Box(modifier = Modifier.padding(AioSpacing.lg)) {
                        AioPrimaryButton(
                            text = if (syncStatus is SyncStatusUi.Syncing) "Syncing…" else "Sync now",
                            icon = Icons.Outlined.CloudSync,
                            enabled = isOnline && currentUser != null && syncStatus !is SyncStatusUi.Syncing,
                            onClick = onTriggerCloudSync,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backup_sync_now_btn")
                        )
                    }
                }
            }

            item {
                AioSettingsGroup(title = "Backups") {
                    if (currentUser != null) {
                        AioSettingsRow(
                            title = "Back up to Drive",
                            subtitle = "Save workspaces and project state to Google Drive",
                            icon = Icons.Outlined.CloudSync,
                            onClick = onBackupWorkspacesToDrive,
                            testTag = "backup_drive_row"
                        )
                        AioGroupDivider()
                    }
                    AioSettingsRow(
                        title = "Save backup (.json)",
                        subtitle = "Save an offline copy to phone storage",
                        icon = Icons.Outlined.Download,
                        onClick = {
                            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                            saveLauncher.launch("aio-workspaces-$stamp.json")
                        },
                        testTag = "backup_save_json_row"
                    )
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Restore backup (.json)",
                        subtitle = "Import workspaces from a JSON backup",
                        icon = Icons.Outlined.FileOpen,
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        testTag = "backup_restore_json_row"
                    )
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Share backup (.json)",
                        icon = Icons.Outlined.Share,
                        onClick = {
                            shareWorkspaceJsonBackup(
                                context = context,
                                jsonPayload = onExportWorkspacesJson(),
                                onError = onWorkspaceActionFeedback
                            )
                        },
                        testTag = "backup_share_json_row"
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceSettingsSubScreen(
    preferences: AppPreferences,
    keyStatuses: List<KeySourceStatus>,
    voiceLabel: String,
    availableVoices: List<NaturalVoiceOption>,
    canDrawSystemOverlay: Boolean,
    voiceTestStatus: String?,
    onBack: () -> Unit,
    onSetVoiceMode: (VoiceNaturalnessMode) -> Unit,
    onSetGeminiVoice: (String) -> Unit,
    onSetVoiceInputEngine: (VoiceInputEngine) -> Unit,
    onSelectDeviceVoice: (String) -> Unit,
    onSetVoiceTuning: (Float, Float) -> Unit,
    onAuditionVoice: () -> Unit,
    onSetSystemOverlayEnabled: (Boolean) -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onSetLeftHandedCallTray: (Boolean) -> Unit,
    onSetReducedMotion: (Boolean) -> Unit
) {
    AioSubScreenScaffold(
        title = "Voice",
        subtitle = voiceLabel,
        onBack = onBack,
        testTag = "voice_settings_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                AioSettingsGroup(title = "Voice source") {
                    Column(
                        modifier = Modifier.padding(AioSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(AioSpacing.md)
                    ) {
                        Text(
                            text = preferences.voiceNaturalnessMode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(AioSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(AioSpacing.sm)
                        ) {
                            VoiceNaturalnessMode.entries
                                .filter { preferences.developerMode || it != VoiceNaturalnessMode.OPENAI_TTS }
                                .forEach { mode ->
                                    FilterChip(
                                        selected = preferences.voiceNaturalnessMode == mode,
                                        onClick = { onSetVoiceMode(mode) },
                                        label = { Text(VoiceCallUiState.displayModeLabel(mode, preferences.developerMode)) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("voice_mode_chip_${mode.name.lowercase()}")
                                    )
                                }
                        }

                        if (preferences.voiceNaturalnessMode == VoiceNaturalnessMode.GEMINI_NATURAL) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GeminiFirebaseAdapter.GEMINI_VOICE_OPTIONS.forEach { persona ->
                                    FilterChip(
                                        selected = preferences.geminiVoiceName.equals(persona.id, ignoreCase = true),
                                        onClick = { onSetGeminiVoice(persona.id) },
                                        label = { Text("${persona.label} · ${persona.tone}") },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }

                        if (preferences.voiceNaturalnessMode == VoiceNaturalnessMode.AUTO_NEURAL_DEVICE) {
                            if (availableVoices.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    availableVoices.take(4).forEachIndexed { idx, opt ->
                                        FilterChip(
                                            selected = opt.label == voiceLabel,
                                            onClick = { onSelectDeviceVoice(opt.name) },
                                            label = { Text(if (idx == 0) "Auto · ${opt.label}" else opt.label) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Speed ${"%.2f".format(preferences.voiceSpeechRate)}x",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Slider(
                                value = preferences.voiceSpeechRate,
                                onValueChange = { onSetVoiceTuning(it, preferences.voicePitch) },
                                valueRange = 0.70f..1.45f
                            )
                            Text(
                                text = "Pitch ${"%.2f".format(preferences.voicePitch)}x",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Slider(
                                value = preferences.voicePitch,
                                onValueChange = { onSetVoiceTuning(preferences.voiceSpeechRate, it) },
                                valueRange = 0.75f..1.30f
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(AioSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AioSecondaryButton(
                                text = "Test voice",
                                icon = Icons.Outlined.PlayCircle,
                                onClick = onAuditionVoice,
                                modifier = Modifier.testTag("settings_test_aio_voice_btn")
                            )
                            if (!voiceTestStatus.isNullOrBlank()) {
                                Text(
                                    text = voiceTestStatus,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            item {
                AioSettingsGroup(title = "Microphone and call tray") {
                    Column(
                        modifier = Modifier.padding(AioSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(AioSpacing.sm)
                    ) {
                        Text(
                            text = preferences.voiceInputEngine.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(AioSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(AioSpacing.sm)
                        ) {
                            VoiceInputEngine.entries.forEach { engine ->
                                FilterChip(
                                    selected = preferences.voiceInputEngine == engine,
                                    onClick = { onSetVoiceInputEngine(engine) },
                                    label = { Text(engine.label) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                    AioGroupDivider()
                    AioSettingsToggleRow(
                        title = "Left-handed call tray",
                        subtitle = "Mirror the compact call dock for left-hand reach",
                        checked = preferences.leftHandedCallTray,
                        onCheckedChange = onSetLeftHandedCallTray,
                        switchTestTag = "settings_left_handed_tray_switch"
                    )
                    AioGroupDivider()
                    AioSettingsToggleRow(
                        title = "Reduced motion",
                        subtitle = "Replace expand and collapse morphs with gentle fades",
                        checked = preferences.reducedMotion,
                        onCheckedChange = onSetReducedMotion,
                        switchTestTag = "settings_reduced_motion_switch"
                    )
                    AioGroupDivider()
                    AioSettingsToggleRow(
                        title = "Float orb outside app",
                        subtitle = if (canDrawSystemOverlay) "Draw over apps is allowed" else "Permission needed in Android Settings",
                        checked = preferences.systemOverlayEnabled,
                        onCheckedChange = onSetSystemOverlayEnabled,
                        switchTestTag = "settings_system_overlay_switch"
                    )
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Draw over apps permission",
                        badgeText = if (canDrawSystemOverlay) "Allowed" else "Not set",
                        badgeTone = if (canDrawSystemOverlay) AioBadgeTone.POSITIVE else AioBadgeTone.NEUTRAL,
                        onClick = onOpenOverlayPermission
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DuskStorageSubScreen(
    preferences: AppPreferences,
    canUndoCleanup: Boolean,
    lastCleanupNotice: String?,
    onBack: () -> Unit,
    onOpenDuskWorkspace: () -> Unit,
    onSetUnstarredRetentionDays: (Int) -> Unit,
    onSetShowUnstarredDrafts: (Boolean) -> Unit,
    onCleanUnstarredNow: () -> Unit,
    onUndoCleanup: () -> Unit,
    onDismissCleanupNotice: () -> Unit
) {
    var confirmWipe by remember { mutableStateOf(false) }

    AioSubScreenScaffold(
        title = "Files and terminal",
        subtitle = "Dusk workspace and project storage",
        onBack = onBack,
        testTag = "dusk_storage_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                AioSettingsGroup(title = "Dusk workspace") {
                    AioSettingsRow(
                        title = stringResource(R.string.dusk_settings_title),
                        subtitle = stringResource(R.string.dusk_settings_subtitle),
                        badgeText = "On-device",
                        badgeTone = AioBadgeTone.NEUTRAL,
                        showChevron = false
                    )
                    AioGroupDivider()
                    Box(modifier = Modifier.padding(AioSpacing.lg)) {
                        AioPrimaryButton(
                            text = stringResource(R.string.dusk_open_workspace_cta),
                            icon = Icons.Outlined.Terminal,
                            onClick = onOpenDuskWorkspace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_dusk_btn")
                        )
                    }
                }
            }

            item {
                AioSettingsGroup(title = "Storage cleanup") {
                    Column(
                        modifier = Modifier.padding(AioSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(AioSpacing.sm)
                    ) {
                        Text(
                            text = "Keep unstarred drafts for",
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(AioSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(AioSpacing.sm)
                        ) {
                            listOf(7 to "7 days", 14 to "14 days", 30 to "30 days", 0 to "Manual").forEach { (days, label) ->
                                FilterChip(
                                    selected = preferences.unstarredRetentionDays == days,
                                    onClick = { onSetUnstarredRetentionDays(days) },
                                    label = { Text(label) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("retention_days_$days")
                                )
                            }
                        }
                    }
                    AioGroupDivider()
                    AioSettingsToggleRow(
                        title = stringResource(R.string.settings_show_unstarred_drafts_title),
                        subtitle = stringResource(R.string.settings_show_unstarred_drafts_subtitle),
                        checked = preferences.showUnstarredDrafts,
                        onCheckedChange = onSetShowUnstarredDrafts,
                        switchTestTag = "settings_show_unstarred_drafts_switch"
                    )
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Clean up unstarred",
                        subtitle = lastCleanupNotice,
                        destructive = true,
                        showChevron = false,
                        onClick = { confirmWipe = true },
                        testTag = "settings_clean_unstarred_btn"
                    )
                    if (!lastCleanupNotice.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.padding(horizontal = AioSpacing.lg, vertical = AioSpacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (canUndoCleanup) {
                                TextButton(onClick = onUndoCleanup, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(stringResource(R.string.creations_undo_cleanup))
                                }
                            }
                            TextButton(onClick = onDismissCleanupNotice, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmWipe) {
        AioConfirmDialog(
            title = "Wipe unstarred projects?",
            message = "All unstarred projects, cache bundles, and unstarred media files will be permanently deleted.",
            confirmLabel = "Wipe unstarred",
            destructive = true,
            onConfirm = {
                confirmWipe = false
                onCleanUnstarredNow()
            },
            onDismiss = { confirmWipe = false }
        )
    }
}

@Composable
fun ColoursIconSubScreen(
    preferences: AppPreferences,
    onBack: () -> Unit,
    onSetThemeProfile: (ThemeProfile) -> Unit,
    onSetIconCostume: (IconCostume) -> Unit,
    onSetExtendedVisuals: (Boolean) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetUseGoogleAvatarAccent: (Boolean) -> Unit,
    onPickThemePhoto: () -> Unit,
    onResetThemePhoto: () -> Unit,
    onReplayIntro: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    AioSubScreenScaffold(
        title = "Colours and icon",
        onBack = onBack,
        testTag = "colours_icon_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                AioSettingsGroup(title = "Atmosphere profile") {
                    LazyRow(
                        contentPadding = PaddingValues(AioSpacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(ThemeProfile.entries, key = { it.name }) { profile ->
                            val isSelected = preferences.themeProfile == profile
                            val pTokens = remember(profile, tokens.isDark) {
                                resolveAioVisualTokens(profile, isDark = tokens.isDark)
                            }
                            Surface(
                                color = if (tokens.isDark) profile.previewBackdrop else pTokens.backdropBottom,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (isSelected) 1.8.dp else 1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .width(138.dp)
                                    .height(88.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSetThemeProfile(profile) }
                                    .testTag("theme_profile_${profile.name.lowercase()}")
                            ) {
                                Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.align(Alignment.TopStart),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(Modifier.size(10.dp).clip(CircleShape).background(pTokens.glowPrimary))
                                        Box(Modifier.size(10.dp).clip(CircleShape).background(pTokens.glowSecondary))
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.align(Alignment.TopEnd).size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = profile.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (tokens.isDark) Color(0xFFF3F3F5) else Color(0xFF1A1916),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.BottomStart)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                AioSettingsGroup(title = "Icon costume") {
                    LazyRow(
                        contentPadding = PaddingValues(AioSpacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(IconCostume.entries, key = { it.name }) { costume ->
                            val isSelected = preferences.iconCostume == costume
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (isSelected) 1.6.dp else 1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .width(132.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSetIconCostume(costume) }
                                    .testTag("icon_costume_${costume.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    NeumorphicGlassIconBadge(
                                        size = 38.dp,
                                        cornerRadius = 11.dp,
                                        highlighted = isSelected,
                                        costume = costume,
                                        studioIconKind = StudioIconKind.HUB,
                                        iconSize = 19.dp
                                    )
                                    Text(
                                        text = costume.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                AioSettingsGroup(title = "Effects and wallpaper") {
                    AioSettingsToggleRow(
                        title = "Soft surface tint",
                        subtitle = "Keep matte editorial surfaces or blend subtle tinting",
                        checked = preferences.extendedVisuals,
                        onCheckedChange = onSetExtendedVisuals,
                        switchTestTag = "settings_extended_visuals_switch"
                    )
                    AioGroupDivider()
                    AioSettingsToggleRow(
                        title = "Adaptive wallpaper colours",
                        checked = preferences.dynamicColor,
                        onCheckedChange = onSetDynamicColor,
                        switchTestTag = "settings_dynamic_color_switch"
                    )
                    AioGroupDivider()
                    AioSettingsToggleRow(
                        title = "Google avatar accent tint",
                        checked = preferences.useGoogleAvatarAccent,
                        onCheckedChange = onSetUseGoogleAvatarAccent,
                        switchTestTag = "settings_avatar_accent_switch"
                    )
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Pick theme photo",
                        icon = Icons.Outlined.Image,
                        onClick = onPickThemePhoto,
                        testTag = "settings_pick_wallpaper_photo_btn"
                    )
                    if (preferences.customWallpaperPrimaryArgb != 0L) {
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Use wallpaper",
                            onClick = onResetThemePhoto,
                            testTag = "settings_reset_wallpaper_photo_btn"
                        )
                    }
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Replay welcome animation",
                        icon = Icons.Outlined.PlayCircle,
                        onClick = onReplayIntro,
                        testTag = "settings_replay_intro_btn"
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelsKeysSubScreen(
    preferences: AppPreferences,
    keyStatuses: List<KeySourceStatus>,
    selectedModelId: String,
    selectedProviderId: ProviderId,
    onBack: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenProviderSetup: (ProviderId) -> Unit,
    onSaveApiKey: (SecretProviderKey, String) -> Unit,
    onClearApiKey: (SecretProviderKey) -> Unit,
    onSetPaidApproval: (Boolean) -> Unit,
    onSetPollinationsFallback: (Boolean) -> Unit
) {
    var editingKey by remember { mutableStateOf<SecretProviderKey?>(null) }
    var keyDraft by remember { mutableStateOf("") }

    AioSubScreenScaffold(
        title = "Models and keys",
        onBack = onBack,
        testTag = "models_keys_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                AioSettingsGroup(title = "Default model") {
                    AioSettingsRow(
                        title = selectedModelId,
                        subtitle = selectedProviderId.displayName,
                        onClick = onOpenModelPicker,
                        testTag = "settings_change_model_btn"
                    )
                    AioGroupDivider()
                    AioSettingsToggleRow(
                        title = "Paid model confirmation",
                        subtitle = "Always ask before using a paid model",
                        checked = preferences.requirePaidApproval,
                        onCheckedChange = onSetPaidApproval,
                        switchTestTag = "settings_paid_guardrail_switch"
                    )
                    AioGroupDivider()
                    AioSettingsToggleRow(
                        title = "Pollinations image fallback",
                        subtitle = "Only used when Gemini cannot create an image; labelled on the message",
                        checked = preferences.pollinationsImageFallbackEnabled,
                        onCheckedChange = onSetPollinationsFallback,
                        switchTestTag = "settings_pollinations_fallback_switch"
                    )
                }
            }

            item {
                AioSettingsGroup(title = "API keys") {
                    keyStatuses.forEachIndexed { idx, st ->
                        if (idx > 0) AioGroupDivider()
                        AioSettingsRow(
                            title = st.providerKey.label,
                            subtitle = if (st.isConfigured) "${st.sourceLabel} · ${st.maskedPreview}" else "Not added",
                            badgeText = if (st.isConfigured) "Set" else "Empty",
                            badgeTone = if (st.isConfigured) AioBadgeTone.POSITIVE else AioBadgeTone.NEUTRAL,
                            onClick = {
                                editingKey = st.providerKey
                                keyDraft = ""
                            },
                            testTag = "edit_key_${st.providerKey.name.lowercase()}"
                        )
                        if (st.hasVaultKey) {
                            Row(modifier = Modifier.padding(start = AioSpacing.lg, bottom = AioSpacing.xs)) {
                                TextButton(
                                    onClick = { onClearApiKey(st.providerKey) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Clear key", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            item {
                AioSettingsGroup(title = "Provider setup") {
                    FlowRow(
                        modifier = Modifier.padding(AioSpacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(AioSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(AioSpacing.sm)
                    ) {
                        listOf(
                            ProviderId.GEMINI,
                            ProviderId.POLLINATIONS,
                            ProviderId.OPENROUTER,
                            ProviderId.GROQ,
                            ProviderId.CEREBRAS,
                            ProviderId.CLOUDFLARE,
                            ProviderId.DEEPSEEK,
                            ProviderId.XAI,
                            ProviderId.ANTHROPIC,
                            ProviderId.OPENAI
                        ).forEach { pid ->
                            AioSecondaryButton(
                                text = pid.displayName,
                                onClick = { onOpenProviderSetup(pid) },
                                modifier = Modifier.testTag("settings_setup_provider_${pid.id}")
                            )
                        }
                    }
                }
            }
        }
    }

    editingKey?.let { providerKey ->
        AlertDialog(
            onDismissRequest = { editingKey = null },
            title = { Text("Set ${providerKey.label}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Encrypted with AndroidKeyStore on this device only.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        label = { Text("API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_key_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveApiKey(providerKey, keyDraft)
                        editingKey = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("save_vault_key_btn")
                ) { Text("Encrypt & Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingKey = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun DiagnosticsSubScreen(
    metrics: DiagnosticsMetrics,
    recentEvents: List<String>,
    rawFrameSamples: List<String>,
    rawFrameCaptureEnabled: Boolean,
    crashReportText: String,
    onBack: () -> Unit,
    onToggleRawFrames: (Boolean) -> Unit,
    onBuildCopyableReport: () -> String,
    onClearDiagnostics: () -> Unit,
    onOpenRenderTestPage: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    AioSubScreenScaffold(
        title = "Diagnostics",
        subtitle = "Redacted timings, failure codes, and crash log",
        onBack = onBack,
        testTag = "diagnostics_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                AioSettingsGroup(title = "Measurements") {
                    AioSettingsRow(title = "Bootstrap time", value = "${metrics.lastBootstrapMs} ms", showChevron = false)
                    AioGroupDivider()
                    AioSettingsRow(title = "Time to first token", value = "${metrics.lastTtftMs} ms", showChevron = false)
                    AioGroupDivider()
                    AioSettingsRow(title = "Throughput", value = "${"%.1f".format(metrics.lastTokensPerSec)} tok/s", showChevron = false)
                    AioGroupDivider()
                    AioSettingsRow(title = "Recovery time", value = "${metrics.lastRecoveryTimeMs} ms", showChevron = false)
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Bytes transferred",
                        value = "${metrics.totalBytesTransferred / 1024} KB",
                        showChevron = false
                    )
                    if (metrics.lastVoiceStageSummary.isNotBlank()) {
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Voice stages",
                            subtitle = metrics.lastVoiceStageSummary,
                            showChevron = false
                        )
                    }
                    if (metrics.failureCounts.isNotEmpty()) {
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Failures by code",
                            subtitle = metrics.failureCounts.entries.joinToString(" · ") { "${it.key.name}: ${it.value}" },
                            showChevron = false
                        )
                    }
                    AioGroupDivider()
                    Box(modifier = Modifier.padding(AioSpacing.lg)) {
                        AioPrimaryButton(
                            text = "Copy diagnostics",
                            icon = Icons.Outlined.ContentCopy,
                            onClick = {
                                val report = onBuildCopyableReport()
                                clipboard.setText(AnnotatedString(report))
                                Toast.makeText(context, "Copied redacted diagnostics", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("diagnostics_copy_report_btn")
                        )
                    }
                }
            }

            item {
                AioSettingsGroup(title = "Raw frame logger") {
                    AioSettingsToggleRow(
                        title = "Capture redacted frame samples",
                        subtitle = "Redacted in memory and on disk; cookies and tokens stripped",
                        checked = rawFrameCaptureEnabled,
                        onCheckedChange = onToggleRawFrames,
                        switchTestTag = "diagnostics_raw_frame_switch"
                    )
                    if (rawFrameSamples.isNotEmpty()) {
                        AioGroupDivider()
                        rawFrameSamples.takeLast(6).forEachIndexed { idx, sample ->
                            if (idx > 0) AioGroupDivider()
                            var expanded by remember(idx, sample.length) { mutableStateOf(false) }
                            val preview = if (expanded) sample else sample.lines().take(6).joinToString("\n")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expanded = !expanded }
                                    .padding(AioSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(AioSpacing.xs)
                            ) {
                                Text(
                                    text = preview,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (expanded) "Show less" else "Show all",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            if (crashReportText.isNotBlank()) {
                item {
                    AioSettingsGroup(title = "Last crash or watchdog log") {
                        Text(
                            text = crashReportText.take(2_000),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(AioSpacing.lg)
                        )
                    }
                }
            }

            if (recentEvents.isNotEmpty()) {
                item {
                    AioSettingsGroup(title = "Recent events") {
                        Text(
                            text = recentEvents.takeLast(20).joinToString("\n"),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(AioSpacing.lg)
                        )
                    }
                }
            }

            item {
                AioSettingsGroup(title = "Tools") {
                    AioSettingsRow(
                        title = "Markdown rendering test page",
                        subtitle = "Snapshot and inspect CommonMark, tables, code, and cards",
                        icon = Icons.Outlined.BugReport,
                        onClick = onOpenRenderTestPage,
                        testTag = "diagnostics_open_render_test_btn"
                    )
                    AioGroupDivider()
                    AioSettingsRow(
                        title = "Clear diagnostics",
                        destructive = true,
                        showChevron = false,
                        onClick = onClearDiagnostics,
                        testTag = "diagnostics_clear_btn"
                    )
                }
            }
        }
    }
}

@Composable
fun AppSigningSubScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val (sha1, sha256) = remember(context) { readRuntimeSigningSha1AndSha256(context) }

    AioSubScreenScaffold(
        title = "App signing",
        onBack = onBack,
        testTag = "app_signing_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                AioSettingsGroup(title = "Android signing identity") {
                    AioSettingsRow(title = "Package", subtitle = context.packageName, showChevron = false)
                    if (sha1.isNotBlank()) {
                        AioGroupDivider()
                        AioSettingsRow(title = "SHA-1", subtitle = sha1, showChevron = false)
                    }
                    if (sha256.isNotBlank()) {
                        AioGroupDivider()
                        AioSettingsRow(title = "SHA-256", subtitle = sha256, showChevron = false)
                    }
                    if (sha1.isNotBlank()) {
                        AioGroupDivider()
                        Box(modifier = Modifier.padding(AioSpacing.lg)) {
                            AioPrimaryButton(
                                text = "Copy SHA-1",
                                icon = Icons.Outlined.ContentCopy,
                                onClick = {
                                    clipboard.setText(AnnotatedString(sha1))
                                    Toast.makeText(context, "Copied SHA-1", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ComputeBridgeSubScreen(
    preferences: AppPreferences,
    isOnline: Boolean,
    remoteComputeState: RemoteComputeState,
    actionMessage: String?,
    githubDevicePrompt: GithubDeviceCodePrompt?,
    githubDeviceStatus: String?,
    onBack: () -> Unit,
    onClearActionMessage: () -> Unit,
    onSaveGithubToken: (String) -> Unit,
    onDisconnectGithub: () -> Unit,
    onControlCodespace: (String, String) -> Unit,
    onInitializeWorkspaceRepo: () -> Unit,
    onCreateWorkspaceCodespace: () -> Unit,
    onSyncSecretsToGithub: () -> Unit,
    onRefreshOffloadTasks: () -> Unit,
    onOpenOffloadedCreation: (OffloadedTaskState) -> Unit,
    onPingRemoteBridge: (String) -> Unit,
    onRefreshRemoteCompute: () -> Unit,
    onStartGithubDeviceFlow: (String) -> Unit,
    onCancelGithubDeviceFlow: () -> Unit
) {
    AioSubScreenScaffold(
        title = "Compute bridge",
        subtitle = "GitHub Codespaces and Colab tunnel",
        onBack = onBack,
        testTag = "compute_bridge_subscreen"
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            item {
                RemoteComputeHubCard(
                    preferences = preferences,
                    isOnline = isOnline,
                    remoteComputeState = remoteComputeState,
                    actionMessage = actionMessage,
                    onClearActionMessage = onClearActionMessage,
                    onSaveGithubToken = onSaveGithubToken,
                    onDisconnectGithub = onDisconnectGithub,
                    onControlCodespace = onControlCodespace,
                    onInitializeWorkspaceRepo = onInitializeWorkspaceRepo,
                    onCreateWorkspaceCodespace = onCreateWorkspaceCodespace,
                    onSyncSecretsToGithub = onSyncSecretsToGithub,
                    onRefreshOffloadTasks = onRefreshOffloadTasks,
                    onOpenOffloadedCreation = onOpenOffloadedCreation,
                    onPingRemoteBridge = onPingRemoteBridge,
                    onRefreshRemoteCompute = onRefreshRemoteCompute,
                    githubDevicePrompt = githubDevicePrompt,
                    githubDeviceStatus = githubDeviceStatus,
                    onStartGithubDeviceFlow = onStartGithubDeviceFlow,
                    onCancelGithubDeviceFlow = onCancelGithubDeviceFlow
                )
            }
        }
    }
}

internal fun formatWebAccountStatusText(account: WebAccountRecord?): String {
    if (account == null) return "No account connected"
    val pct = account.usageSnapshot.currentPercent?.let { "$it% used" } ?: "checking usage"
    val reset = account.usageSnapshot.currentResetAt?.let { " · resets $it" }.orEmpty()
    return "${account.label} · $pct$reset"
}

private fun buildUsageOneLiner(account: WebAccountRecord): String {
    val snap = account.usageSnapshot
    val pct = snap.currentPercent?.let { "$it% used" } ?: "checking usage"
    val reset = snap.currentResetAt?.let { ", resets $it" }.orEmpty()
    val stamp = when {
        snap.readAtMillis != null -> " · read at ${SimpleDateFormat("HH:mm", Locale.US).format(Date(snap.readAtMillis))}"
        snap.isEstimated -> " · estimated"
        else -> ""
    }
    return "$pct$reset$stamp"
}
