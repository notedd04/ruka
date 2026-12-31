package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.core.AioContainer
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.core.security.WorkspaceAuthSnapshot
import com.example.data.local.AppPreferences
import com.example.data.local.GeminiConnectionMode
import com.example.data.local.WebSessionLimitPolicy
import com.example.gemini.android.GeminiWebSignInActivity
import com.example.gemini.android.WebAccountRecord
import com.example.gemini.android.WebSessionVault
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.BootstrapParseResult
import com.example.gemini.protocol.WebAccountState
import com.example.ui.components.CalmBadgeTone
import com.example.ui.components.CalmConfirmationDialog
import com.example.ui.components.CalmDangerRow
import com.example.ui.components.CalmEmptyState
import com.example.ui.components.CalmRowDivider
import com.example.ui.components.CalmSettingsGroup
import com.example.ui.components.CalmSettingsRow
import com.example.ui.components.CalmStatusBadge
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.ThemeProfile
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SettingsSubRoute(val title: String) {
    HOME("Settings"),
    SIGN_IN("Sign-in and profile"),
    GEMINI_CONNECTION("Gemini connection"),
    CONNECTED_SERVICES("Connected services"),
    BACKUP_SYNC("Backup and sync"),
    VOICE("Voice"),
    COLOURS_ICON("Colours and icon"),
    MODELS_KEYS("Models and keys"),
    DIAGNOSTICS("Diagnostics"),
    APP_SIGNING("App signing"),
    COMPUTE_BRIDGE("Compute bridge")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalmSettingsSubScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    BackHandler(onBack = onBack)
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_sub_back")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )
        content()
    }
}

@Composable
fun CalmSettingsHomeList(
    preferences: AppPreferences,
    currentUser: FirebaseUser?,
    isOnline: Boolean,
    selectedModelLabel: String,
    activeWorkspaceName: String,
    geminiConnectionBadge: String,
    geminiConnectionTone: CalmBadgeTone,
    onOpenRoute: (SettingsSubRoute) -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenWorkspacePicker: () -> Unit,
    onOpenDuskWorkspace: () -> Unit,
    onOpenProjectMemory: () -> Unit,
    onSetAutoApprove: (Boolean) -> Unit,
    onSetTheme: (ThemePreference) -> Unit,
    onSetDeveloperMode: (Boolean) -> Unit,
    onSignOutConfirmed: () -> Unit,
    onDeleteAccountConfirmed: suspend () -> Result<String> = { Result.failure(IllegalStateException("Unavailable")) },
    modifier: Modifier = Modifier
) {
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmDeleteAccount by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }
    val actionScope = rememberCoroutineScope()
    val actionContext = LocalContext.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 680.dp)
            .testTag("calm_settings_home_list"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)
    ) {
        // Single calm account row at top
        item {
            CalmSettingsGroup {
                CalmSettingsRow(
                    title = currentUser?.email ?: preferences.cachedGoogleEmail.ifBlank { "Local workspace" },
                    subtitle = currentUser?.displayName ?: if (currentUser == null) "Not signed in" else null,
                    icon = Icons.Outlined.Person,
                    badgeText = when {
                        !isOnline -> "Offline"
                        currentUser != null -> "Synced"
                        else -> "Local"
                    },
                    badgeTone = when {
                        !isOnline -> CalmBadgeTone.ERROR
                        currentUser != null -> CalmBadgeTone.ACCENT
                        else -> CalmBadgeTone.NEUTRAL
                    },
                    showChevron = true,
                    testTag = "settings_top_account_row",
                    onClick = { onOpenRoute(SettingsSubRoute.SIGN_IN) }
                )
            }
        }

        // Group 1: Account
        item {
            CalmSettingsGroup(header = "Account") {
                CalmSettingsRow(
                    title = "Backup and sync",
                    subtitle = "Save chats and projects across devices",
                    icon = Icons.Outlined.CloudSync,
                    showChevron = true,
                    testTag = "settings_row_backup_sync",
                    onClick = { onOpenRoute(SettingsSubRoute.BACKUP_SYNC) }
                )
            }
        }

        // Group 2: AI
        item {
            CalmSettingsGroup(header = "AI") {
                CalmSettingsRow(
                    title = "Default model",
                    icon = Icons.Outlined.SmartToy,
                    value = selectedModelLabel,
                    badgeText = geminiConnectionBadge,
                    badgeTone = geminiConnectionTone,
                    showChevron = true,
                    testTag = "settings_row_default_model",
                    onClick = onOpenModelPicker
                )
                CalmRowDivider()
                CalmSettingsRow(
                    title = "Voice",
                    icon = Icons.Outlined.GraphicEq,
                    showChevron = true,
                    testTag = "settings_row_voice",
                    onClick = { onOpenRoute(SettingsSubRoute.VOICE) }
                )
            }
        }

        // Group 4: Appearance
        item {
            CalmSettingsGroup(header = "Appearance") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Theme",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf(
                            ThemePreference.LIGHT to "Light",
                            ThemePreference.DARK to "Dark",
                            ThemePreference.SYSTEM to "System"
                        ).forEachIndexed { idx, (pref, label) ->
                            SegmentedButton(
                                selected = preferences.themePreference == pref,
                                onClick = { onSetTheme(pref) },
                                shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("settings_theme_${pref.name.lowercase()}")
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                }
                CalmRowDivider()
                CalmSettingsRow(
                    title = "Colours and icon",
                    icon = Icons.Outlined.ColorLens,
                    value = preferences.themeProfile.label,
                    showChevron = true,
                    testTag = "settings_row_colours_icon",
                    onClick = { onOpenRoute(SettingsSubRoute.COLOURS_ICON) }
                )
            }
        }

        // Group 4: Advanced (Progressive disclosure for power-user & optional beta features)
        item {
            val settingsCtx = LocalContext.current
            val settingsContainer = remember(settingsCtx) { AioContainer.getInstance(settingsCtx) }
            val toggleScope = rememberCoroutineScope()
            CalmSettingsGroup(header = "Advanced") {
                CalmSettingsRow(
                    title = "Show advanced tools",
                    subtitle = "Web session, API keys, Workspace OAuth, and terminal",
                    icon = Icons.Outlined.Code,
                    trailing = {
                        Switch(
                            checked = preferences.developerMode,
                            onCheckedChange = onSetDeveloperMode,
                            modifier = Modifier.testTag("settings_toggle_dev_mode")
                        )
                    }
                )
                if (preferences.developerMode) {
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "AI connection mode",
                        subtitle = "Switch between Firebase AI, API key, or Web session",
                        icon = Icons.Outlined.AutoAwesome,
                        badgeText = geminiConnectionBadge,
                        badgeTone = geminiConnectionTone,
                        showChevron = true,
                        testTag = "settings_row_gemini_connection",
                        onClick = { onOpenRoute(SettingsSubRoute.GEMINI_CONNECTION) }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Connected services (Beta)",
                        subtitle = "Google Workspace scopes & GitHub integration",
                        icon = Icons.Outlined.CloudDone,
                        showChevron = true,
                        testTag = "settings_row_connected_services",
                        onClick = { onOpenRoute(SettingsSubRoute.CONNECTED_SERVICES) }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Active project",
                        icon = Icons.Outlined.Folder,
                        value = activeWorkspaceName,
                        showChevron = true,
                        testTag = "settings_row_active_project",
                        onClick = onOpenWorkspacePicker
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Local workspace & terminal",
                        icon = Icons.Outlined.Terminal,
                        showChevron = true,
                        testTag = "settings_row_files_terminal",
                        onClick = onOpenDuskWorkspace
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Project memory & patch log",
                        icon = Icons.Outlined.Memory,
                        showChevron = true,
                        testTag = "settings_row_project_memory",
                        onClick = onOpenProjectMemory
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Auto-approve actions",
                        subtitle = "Chain file tools without asking between steps",
                        icon = Icons.Outlined.Tune,
                        trailing = {
                            Switch(
                                checked = preferences.autoApproveActions,
                                onCheckedChange = onSetAutoApprove,
                                modifier = Modifier.testTag("settings_toggle_auto_approve")
                            )
                        }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Third-party media fallback",
                        subtitle = "Allow Pollinations.ai when no Gemini image key is set",
                        icon = Icons.Outlined.AutoAwesome,
                        trailing = {
                            Switch(
                                checked = preferences.allowPollinationsImageFallback,
                                onCheckedChange = { enabled ->
                                    toggleScope.launch {
                                        settingsContainer.preferencesStore.setAllowPollinationsImageFallback(enabled)
                                    }
                                },
                                modifier = Modifier.testTag("settings_toggle_pollinations_fallback")
                            )
                        }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Models and keys",
                        icon = Icons.Outlined.Key,
                        showChevron = true,
                        testTag = "settings_row_models_keys",
                        onClick = { onOpenRoute(SettingsSubRoute.MODELS_KEYS) }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Diagnostics",
                        icon = Icons.Outlined.BugReport,
                        showChevron = true,
                        testTag = "settings_row_diagnostics",
                        onClick = { onOpenRoute(SettingsSubRoute.DIAGNOSTICS) }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "App signing",
                        icon = Icons.Outlined.VerifiedUser,
                        showChevron = true,
                        testTag = "settings_row_app_signing",
                        onClick = { onOpenRoute(SettingsSubRoute.APP_SIGNING) }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Compute bridge",
                        icon = Icons.Outlined.Hub,
                        showChevron = true,
                        testTag = "settings_row_compute_bridge",
                        onClick = { onOpenRoute(SettingsSubRoute.COMPUTE_BRIDGE) }
                    )
                }
            }
        }

        // Quiet muted-red Sign out & Delete account last
        if (currentUser != null) {
            item {
                Spacer(Modifier.height(16.dp))
                CalmSettingsGroup {
                    CalmDangerRow(
                        title = "Sign out",
                        icon = Icons.AutoMirrored.Outlined.Logout,
                        testTag = "settings_sign_out_row",
                        onClick = { confirmSignOut = true }
                    )
                    CalmRowDivider()
                    CalmDangerRow(
                        title = if (isDeletingAccount) "Deleting account & data…" else "Delete account & cloud data",
                        icon = Icons.Outlined.DeleteOutline,
                        testTag = "settings_delete_account_row",
                        onClick = { if (!isDeletingAccount) confirmDeleteAccount = true }
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(20.dp))
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "AIO Mobile v${com.example.BuildConfig.VERSION_NAME} (${com.example.BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.testTag("settings_app_version_footer")
                )
            }
        }
    }

    if (confirmSignOut) {
        CalmConfirmationDialog(
            title = "Sign out of Google?",
            body = "Saved local projects stay on this device until you delete them.",
            confirmLabel = "Sign out",
            destructive = true,
            onConfirm = {
                confirmSignOut = false
                onSignOutConfirmed()
            },
            onDismiss = { confirmSignOut = false }
        )
    }

    if (confirmDeleteAccount) {
        CalmConfirmationDialog(
            title = "Delete account & all data?",
            body = "Permanently deletes your AIO Google account link, cloud sync records, saved API keys, and local chats/projects from this device. This cannot be undone.",
            confirmLabel = "Delete everything",
            destructive = true,
            onConfirm = {
                confirmDeleteAccount = false
                isDeletingAccount = true
                actionScope.launch {
                    val outcome = onDeleteAccountConfirmed()
                    isDeletingAccount = false
                    Toast.makeText(
                        actionContext,
                        outcome.getOrElse { it.localizedMessage ?: "Account deletion failed." },
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onDismiss = { confirmDeleteAccount = false }
        )
    }
}

@Composable
fun GeminiConnectionSubScreen(
    preferences: AppPreferences,
    onBack: () -> Unit,
    onOpenModelsKeys: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenAccountSignIn: () -> Unit
) {
    val context = LocalContext.current
    val container = remember(context) { AioContainer.getInstance(context) }
    val scope = rememberCoroutineScope()
    val accounts by container.webSessionVault.accounts.collectAsState()
    var accountPendingDisconnect by remember { mutableStateOf<WebAccountRecord?>(null) }
    var cacheBytes by remember { mutableStateOf(container.localMediaProxy.cacheUsedBytes()) }
    var savedBytes by remember { mutableStateOf(container.localMediaProxy.savedUsedBytes()) }

    var showFallbackPasteDialog by remember { mutableStateOf(false) }
    var showFallbackManualDialog by remember { mutableStateOf(false) }
    var pendingReauthAccount by remember { mutableStateOf<WebAccountRecord?>(null) }
    var pasteHeaderDraft by remember { mutableStateOf("") }
    var psidDraft by remember { mutableStateOf("") }
    var psidtsDraft by remember { mutableStateOf("") }
    var labelDraft by remember { mutableStateOf("") }
    var verifyingFallback by remember { mutableStateOf(false) }
    var fallbackError by remember { mutableStateOf("") }

    val signInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val status = res.data?.getStringExtra(GeminiWebSignInActivity.RESULT_STATUS).orEmpty()
        if (res.resultCode == Activity.RESULT_OK) {
            val id = res.data?.getStringExtra(GeminiWebSignInActivity.RESULT_ACCOUNT_ID).orEmpty()
            val acct = container.webSessionVault.findAccount(id)
            Toast.makeText(
                context,
                if (pendingReauthAccount != null) "Reconnected ${acct?.label ?: "account"}" else "Connected ${acct?.label ?: "Gemini"}",
                Toast.LENGTH_SHORT
            ).show()
            pendingReauthAccount = null
        } else {
            when (status) {
                GeminiWebSignInActivity.FALLBACK_PASTE_HEADER -> {
                    fallbackError = ""
                    labelDraft = pendingReauthAccount?.label ?: "Account ${accounts.size + 1}"
                    showFallbackPasteDialog = true
                }
                GeminiWebSignInActivity.FALLBACK_MANUAL_FIELDS -> {
                    fallbackError = ""
                    labelDraft = pendingReauthAccount?.label ?: "Account ${accounts.size + 1}"
                    showFallbackManualDialog = true
                }
            }
        }
    }

    fun launchWebSignIn(reauth: WebAccountRecord? = null) {
        pendingReauthAccount = reauth
        val label = reauth?.label ?: "Account ${accounts.size + 1}"
        signInLauncher.launch(GeminiWebSignInActivity.createIntent(context, reauth?.id, label))
    }

    fun verifyAndSaveCookieHeader(rawHeader: String, label: String, existingId: String?) {
        if (rawHeader.isBlank()) {
            fallbackError = "Paste your cookie header first."
            return
        }
        verifyingFallback = true
        fallbackError = ""
        scope.launch {
            val outcome = container.webSessionClient.verifyRawCookies(rawHeader)
            verifyingFallback = false
            when (val parsed = outcome.result) {
                is BootstrapParseResult.Success -> {
                    val saved = runCatching {
                        container.webSessionVault.saveAccountWithCookies(
                            existingId = existingId,
                            label = label,
                            cookieHeader = outcome.mergedCookieHeader,
                            initialModels = parsed.discoveredModels
                        )
                    }.getOrElse { err ->
                        fallbackError = err.message ?: "Missing __Secure-1PSID cookie."
                        return@launch
                    }
                    container.preferencesStore.setActiveWebAccountId(saved.id)
                    container.preferencesStore.setGeminiConnectionMode(GeminiConnectionMode.WEB_SESSION)
                    runCatching { container.webSessionClient.init(AccountRef(id = saved.id, label = saved.label)) }
                    showFallbackPasteDialog = false
                    showFallbackManualDialog = false
                    pendingReauthAccount = null
                    pasteHeaderDraft = ""
                    psidDraft = ""
                    psidtsDraft = ""
                    Toast.makeText(context, "Connected ${saved.label}", Toast.LENGTH_SHORT).show()
                }
                is BootstrapParseResult.Failure -> {
                    fallbackError = parsed.message.ifBlank { "Verification failed. Check cookies and retry." }
                }
            }
        }
    }

    val activeAcct = remember(accounts, preferences.activeWebAccountId) {
        accounts.firstOrNull { it.id == preferences.activeWebAccountId } ?: accounts.firstOrNull()
    }

    CalmSettingsSubScaffold(
        title = "Gemini connection",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("gemini_connection_subscreen"),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            item {
                CalmSettingsGroup(header = "Connection mode") {
                    GeminiConnectionMode.entries.forEachIndexed { idx, mode ->
                        if (idx > 0) CalmRowDivider()
                        CalmSettingsRow(
                            title = mode.label,
                            subtitle = mode.subtitle,
                            trailing = {
                                RadioButton(
                                    selected = preferences.geminiConnectionMode == mode,
                                    onClick = {
                                        scope.launch { container.preferencesStore.setGeminiConnectionMode(mode) }
                                    }
                                )
                            },
                            onClick = {
                                scope.launch { container.preferencesStore.setGeminiConnectionMode(mode) }
                            }
                        )
                    }
                }
            }

            when (preferences.geminiConnectionMode) {
                GeminiConnectionMode.GEMINI_API -> {
                    item {
                        CalmSettingsGroup(header = "API key") {
                            CalmSettingsRow(
                                title = "Manage Gemini API key",
                                subtitle = "Official API key route",
                                icon = Icons.Outlined.Key,
                                showChevron = true,
                                onClick = onOpenModelsKeys
                            )
                        }
                    }
                }

                GeminiConnectionMode.GOOGLE_ACCOUNT -> {
                    item {
                        CalmSettingsGroup(header = "Firebase AI (Default)") {
                            CalmSettingsRow(
                                title = "Built-in Gemini active",
                                subtitle = "Primary: Gemini 4 Hydrogen with automatic failover to Gemini 3.5 Flash-Lite. No API key required.",
                                icon = Icons.Outlined.AutoAwesome,
                                badgeText = "Ready",
                                badgeTone = CalmBadgeTone.SUCCESS,
                                showChevron = false
                            )
                            CalmRowDivider()
                            CalmSettingsRow(
                                title = "Manage Google sign-in",
                                subtitle = "Optional account sign-in for cloud sync",
                                icon = Icons.Outlined.Person,
                                showChevron = true,
                                onClick = onOpenAccountSignIn
                            )
                        }
                    }
                }

                GeminiConnectionMode.WEB_SESSION -> {
                    item {
                        val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
                        CalmSettingsGroup(header = "Session status") {
                            if (activeAcct == null) {
                                CalmEmptyState(
                                    heading = "No web session yet",
                                    body = "Connect your own Gemini account to chat, sync history, and stream generated media.",
                                    actionLabel = "Add account",
                                    actionTestTag = "gemini_add_account_empty_btn",
                                    onAction = { launchWebSignIn(null) }
                                )
                            } else {
                                val badge = when (activeAcct.state) {
                                    WebAccountState.ACTIVE -> "Connected"
                                    WebAccountState.LIMITED -> "Limited"
                                    WebAccountState.EXPIRED -> "Expired"
                                    WebAccountState.NEEDS_REAUTH -> "Reconnect"
                                    WebAccountState.DISABLED -> "Disabled"
                                }
                                val tone = when (activeAcct.state) {
                                    WebAccountState.ACTIVE -> CalmBadgeTone.SUCCESS
                                    WebAccountState.LIMITED -> CalmBadgeTone.WARNING
                                    WebAccountState.EXPIRED, WebAccountState.NEEDS_REAUTH -> CalmBadgeTone.ERROR
                                    WebAccountState.DISABLED -> CalmBadgeTone.NEUTRAL
                                }
                                CalmSettingsRow(
                                    title = activeAcct.label,
                                    subtitle = activeAcct.maskedCookieHint.ifBlank { "Encrypted vault" },
                                    badgeText = badge,
                                    badgeTone = tone,
                                    onClick = { launchWebSignIn(activeAcct) }
                                )
                                CalmRowDivider()
                                val usage = activeAcct.usageSnapshot
                                val readAt = usage.readAtMillis
                                val readTag = when {
                                    readAt == null -> "not read yet"
                                    usage.isEstimated -> "estimated · ${timeFmt.format(Date(readAt))}"
                                    else -> "read at ${timeFmt.format(Date(readAt))}"
                                }
                                val curText = if (usage.currentPercent != null) {
                                    "${usage.currentPercent}% used${usage.currentResetAt?.let { ", resets $it" }.orEmpty()} · $readTag"
                                } else {
                                    "Not read yet · Tap Refresh to check"
                                }
                                val wkText = if (usage.weeklyPercent != null) {
                                    "Weekly ${usage.weeklyPercent}%${usage.weeklyResetAt?.let { ", resets $it" }.orEmpty()} · $readTag"
                                } else null
                                var refreshingUsage by remember(activeAcct.id) { mutableStateOf(false) }
                                CalmSettingsRow(
                                    title = "Usage",
                                    subtitle = listOfNotNull(curText, wkText).joinToString("\n"),
                                    trailing = {
                                        TextButton(
                                            enabled = !refreshingUsage,
                                            onClick = {
                                                refreshingUsage = true
                                                scope.launch {
                                                    try {
                                                        val ref = AccountRef(id = activeAcct.id, label = activeAcct.label)
                                                        container.webSessionClient.setActiveAccount(ref)
                                                        val refreshed = container.geminiAccountSyncCoordinator.refreshUsage(ref, container.webSessionClient)
                                                        Toast.makeText(
                                                            context,
                                                            if (refreshed?.currentPercent != null) "Usage: ${refreshed.currentPercent}%" else "Usage read finished",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    } catch (t: Throwable) {
                                                        Toast.makeText(
                                                            context,
                                                            t.message ?: "Could not refresh usage.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    } finally {
                                                        refreshingUsage = false
                                                    }
                                                }
                                            },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            if (refreshingUsage) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text("Refresh")
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    item {
                        CalmSettingsGroup(header = "Saved accounts") {
                            accounts.forEachIndexed { idx, acct ->
                                if (idx > 0) CalmRowDivider()
                                val selected = acct.id == activeAcct?.id
                                CalmSettingsRow(
                                    title = acct.label,
                                    subtitle = if (selected) "Tap Reconnect to refresh session in place" else "Tap to switch active account",
                                    badgeText = if (selected) "Active" else acct.state.name.lowercase().replaceFirstChar { it.uppercase() },
                                    badgeTone = if (selected) CalmBadgeTone.ACCENT else CalmBadgeTone.NEUTRAL,
                                    trailing = if (acct.state != WebAccountState.ACTIVE || selected) {
                                        {
                                            TextButton(
                                                onClick = { launchWebSignIn(acct) },
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text("Reconnect")
                                            }
                                        }
                                    } else null,
                                    onClick = {
                                        scope.launch {
                                            container.preferencesStore.setActiveWebAccountId(acct.id)
                                            runCatching { container.webSessionClient.init(AccountRef(id = acct.id, label = acct.label)) }
                                            Toast.makeText(context, "Switched to ${acct.label}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                            if (accounts.isNotEmpty()) CalmRowDivider()
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (accounts.isNotEmpty()) {
                                    Button(
                                        onClick = { launchWebSignIn(null) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("gemini_add_account_button")
                                    ) {
                                        Text("Add account")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    TextButton(
                                        onClick = {
                                            pendingReauthAccount = null
                                            fallbackError = ""
                                            labelDraft = "Account ${accounts.size + 1}"
                                            showFallbackPasteDialog = true
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Paste header")
                                    }
                                    TextButton(
                                        onClick = {
                                            pendingReauthAccount = null
                                            fallbackError = ""
                                            labelDraft = "Account ${accounts.size + 1}"
                                            showFallbackManualDialog = true
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("2-field entry")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        CalmSettingsGroup(header = "When a limit is reached") {
                            WebSessionLimitPolicy.entries.forEachIndexed { idx, policy ->
                                if (idx > 0) CalmRowDivider()
                                CalmSettingsRow(
                                    title = policy.label,
                                    subtitle = policy.description,
                                    trailing = {
                                        RadioButton(
                                            selected = preferences.webSessionLimitPolicy == policy,
                                            onClick = {
                                                scope.launch { container.preferencesStore.setWebSessionLimitPolicy(policy) }
                                            }
                                        )
                                    },
                                    onClick = {
                                        scope.launch { container.preferencesStore.setWebSessionLimitPolicy(policy) }
                                    }
                                )
                            }
                        }
                    }

                    item {
                        val cacheMb = String.format(Locale.US, "%.1f MB", cacheBytes / (1024f * 1024f))
                        val savedMb = String.format(Locale.US, "%.1f MB", savedBytes / (1024f * 1024f))
                        CalmSettingsGroup(header = "Media") {
                            CalmSettingsRow(
                                title = "Stream and save on tap",
                                subtitle = "Cache: $cacheMb · Saved: $savedMb (cap ${preferences.mediaCacheLimitMb} MB)",
                                trailing = {
                                    TextButton(
                                        onClick = {
                                            val before = container.localMediaProxy.cacheUsedBytes()
                                            container.localMediaProxy.clearCache()
                                            cacheBytes = container.localMediaProxy.cacheUsedBytes()
                                            savedBytes = container.localMediaProxy.savedUsedBytes()
                                            val freed = (before - cacheBytes).coerceAtLeast(0L)
                                            Toast.makeText(
                                                context,
                                                "Cleared ${String.format(Locale.US, "%.1f MB", freed / (1024f * 1024f))} cache",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Clear")
                                    }
                                }
                            )
                        }
                    }

                    if (preferences.developerMode) {
                        item {
                            CalmSettingsGroup(header = "Developer") {
                                CalmSettingsRow(
                                    title = "Diagnostics",
                                    icon = Icons.Outlined.BugReport,
                                    showChevron = true,
                                    onClick = onOpenDiagnostics
                                )
                            }
                        }
                    }

                    if (activeAcct != null) {
                        item {
                            Spacer(Modifier.height(16.dp))
                            CalmSettingsGroup {
                                CalmDangerRow(
                                    title = "Disconnect this account",
                                    icon = Icons.Outlined.DeleteOutline,
                                    testTag = "gemini_disconnect_account_row",
                                    onClick = { accountPendingDisconnect = activeAcct }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFallbackPasteDialog) {
        AlertDialog(
            onDismissRequest = { if (!verifyingFallback) showFallbackPasteDialog = false },
            title = { Text("Paste cookie header") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = labelDraft,
                        onValueChange = { labelDraft = it },
                        label = { Text("Account label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pasteHeaderDraft,
                        onValueChange = { pasteHeaderDraft = it },
                        label = { Text("Cookie header (__Secure-1PSID=...)") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (fallbackError.isNotBlank()) {
                        Text(fallbackError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !verifyingFallback,
                    onClick = { verifyAndSaveCookieHeader(pasteHeaderDraft, labelDraft, pendingReauthAccount?.id) }
                ) {
                    Text(if (verifyingFallback) "Verifying…" else "Verify & save")
                }
            },
            dismissButton = {
                TextButton(enabled = !verifyingFallback, onClick = { showFallbackPasteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showFallbackManualDialog) {
        AlertDialog(
            onDismissRequest = { if (!verifyingFallback) showFallbackManualDialog = false },
            title = { Text("Enter session cookies") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = labelDraft,
                        onValueChange = { labelDraft = it },
                        label = { Text("Account label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = psidDraft,
                        onValueChange = { psidDraft = it },
                        label = { Text("__Secure-1PSID (required)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = psidtsDraft,
                        onValueChange = { psidtsDraft = it },
                        label = { Text("__Secure-1PSIDTS (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (fallbackError.isNotBlank()) {
                        Text(fallbackError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !verifyingFallback,
                    onClick = {
                        val header = WebSessionVault.buildFromManualPair(psidDraft, psidtsDraft)
                        verifyAndSaveCookieHeader(header, labelDraft, pendingReauthAccount?.id)
                    }
                ) {
                    Text(if (verifyingFallback) "Verifying…" else "Verify & save")
                }
            },
            dismissButton = {
                TextButton(enabled = !verifyingFallback, onClick = { showFallbackManualDialog = false }) { Text("Cancel") }
            }
        )
    }

    accountPendingDisconnect?.let { acct ->
        CalmConfirmationDialog(
            title = "Disconnect ${acct.label}?",
            body = "Removes its encrypted session cookies and clears WebView cookies. Your local chats stay intact.",
            confirmLabel = "Disconnect",
            destructive = true,
            onConfirm = {
                container.webSessionVault.removeAccount(acct.id)
                WebSessionVault.clearAppWebViewCookies()
                accountPendingDisconnect = null
                Toast.makeText(context, "Disconnected ${acct.label}", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { accountPendingDisconnect = null }
        )
    }
}

@Composable
fun DiagnosticsSubScreen(
    preferences: AppPreferences,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val container = remember(context) { AioContainer.getInstance(context) }
    val scope = rememberCoroutineScope()
    val safeMode by container.crashLoopGuard.safeModeActive.collectAsState()
    val logs by container.diagnosticsLogger.recentEvents.collectAsState()
    val frames by container.diagnosticsLogger.rawFrameSamples.collectAsState()
    val metrics by container.diagnosticsLogger.metrics.collectAsState()

    fun copyReport() {
        val report = container.diagnosticsLogger.buildCopyableDiagnosticReport(
            container.crashLoopGuard.readLastCrashReport()
        )
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("AIO Diagnostics", report))
        Toast.makeText(context, "Copied redacted diagnostics report", Toast.LENGTH_SHORT).show()
    }

    CalmSettingsSubScaffold(
        title = "Diagnostics",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("diagnostics_subscreen"),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            if (safeMode) {
                item {
                    CalmSettingsGroup(header = "Safe mode active") {
                        CalmSettingsRow(
                            title = "Crash-loop guard paused Web session auto-start",
                            subtitle = "Copy crash report to inspect, or clear safe mode after fixing.",
                            badgeText = "Safe mode",
                            badgeTone = CalmBadgeTone.ERROR,
                            trailing = {
                                TextButton(
                                    onClick = { container.crashLoopGuard.clearSafeMode() },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Resume")
                                }
                            }
                        )
                    }
                }
            }

            item {
                CalmSettingsGroup(header = "Live metrics") {
                    CalmSettingsRow(
                        title = "Bootstrap ${metrics.lastBootstrapMs} ms · TTFT ${metrics.lastTtftMs} ms",
                        subtitle = "Speed ${"%.1f".format(metrics.lastTokensPerSec)} tok/s · Watchdog max stall ${container.mainThreadWatchdog.longestObservedStallMs()} ms"
                    )
                }
            }

            item {
                CalmSettingsGroup(header = "Controls") {
                    CalmSettingsRow(
                        title = "Raw frame logger (redacted)",
                        subtitle = "Records redacted Gemini response shapes locally",
                        trailing = {
                            Switch(
                                checked = preferences.developerFrameLoggerEnabled,
                                onCheckedChange = { enabled ->
                                    container.diagnosticsLogger.rawFrameCaptureEnabled = enabled
                                    scope.launch { container.preferencesStore.setDeveloperFrameLoggerEnabled(enabled) }
                                }
                            )
                        }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Copy diagnostics report",
                        subtitle = "Includes last crash/stall stack and 50 redacted lines",
                        icon = Icons.Outlined.ContentCopy,
                        onClick = ::copyReport
                    )
                }
            }

            item {
                CalmSettingsGroup(header = "Recent logs (${logs.size})") {
                    if (logs.isEmpty()) {
                        CalmEmptyState(
                            heading = "No diagnostic entries",
                            body = "Network, watchdog, and provider events will appear here."
                        )
                    } else {
                        logs.takeLast(30).reversed().forEachIndexed { idx, line ->
                            if (idx > 0) CalmRowDivider()
                            Text(
                                text = line,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            if (frames.isNotEmpty()) {
                item {
                    CalmSettingsGroup(header = "Redacted frames (${frames.size})") {
                        frames.takeLast(12).reversed().forEachIndexed { idx, block ->
                            if (idx > 0) CalmRowDivider()
                            Text(
                                text = block,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectedServicesSubScreen(
    workspaceSnapshot: WorkspaceAuthSnapshot,
    githubConnected: Boolean,
    onBack: () -> Unit,
    onRequestGoogleScopes: () -> Unit,
    onOpenComputeBridge: () -> Unit
) {
    var showGoogleDetail by remember { mutableStateOf(false) }

    CalmSettingsSubScaffold(
        title = "Connected services",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            item {
                CalmSettingsGroup(header = "Services") {
                    CalmSettingsRow(
                        title = "Google Workspace (Beta)",
                        subtitle = "Optional Drive, Docs, Calendar and Gmail — requires test-user approval during beta",
                        badgeText = if (workspaceSnapshot.hasWorkspaceConsent) "Ready" else "Optional",
                        badgeTone = if (workspaceSnapshot.hasWorkspaceConsent) CalmBadgeTone.SUCCESS else CalmBadgeTone.NEUTRAL,
                        showChevron = true,
                        onClick = { showGoogleDetail = !showGoogleDetail }
                    )
                    if (showGoogleDetail) {
                        CalmRowDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRequestGoogleScopes,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(if (workspaceSnapshot.hasWorkspaceConsent) "Refresh access" else "Grant scopes")
                            }
                        }
                    }
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "GitHub Codespaces",
                        badgeText = if (githubConnected) "Ready" else "Not set up",
                        badgeTone = if (githubConnected) CalmBadgeTone.SUCCESS else CalmBadgeTone.NEUTRAL,
                        showChevron = true,
                        onClick = onOpenComputeBridge
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Colab compute",
                        badgeText = "Not set up",
                        badgeTone = CalmBadgeTone.NEUTRAL,
                        showChevron = true,
                        onClick = onOpenComputeBridge
                    )
                }
            }
        }
    }
}

@Composable
fun BackupSyncSubScreen(
    onBack: () -> Unit,
    onBackupToDrive: () -> Unit,
    onSyncNow: () -> Unit,
    onExportJson: () -> Unit
) {
    CalmSettingsSubScaffold(
        title = "Backup and sync",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            item {
                CalmSettingsGroup(header = "Cloud & export") {
                    CalmSettingsRow(
                        title = "Sync now",
                        icon = Icons.Outlined.CloudSync,
                        showChevron = true,
                        onClick = onSyncNow
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Back up to Drive",
                        icon = Icons.Outlined.CloudDone,
                        showChevron = true,
                        onClick = onBackupToDrive
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Export backup (.json)",
                        icon = Icons.Outlined.ContentCopy,
                        showChevron = true,
                        onClick = onExportJson
                    )
                }
            }
        }
    }
}

@Composable
fun ColoursAndIconSubScreen(
    preferences: AppPreferences,
    onBack: () -> Unit,
    onSetThemeProfile: (ThemeProfile) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetExtendedVisuals: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val container = remember(context) { AioContainer.getInstance(context) }
    val scope = rememberCoroutineScope()

    CalmSettingsSubScaffold(
        title = "Colours and icon",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            item {
                CalmSettingsGroup(header = "Accent profile") {
                    ThemeProfile.entries.forEachIndexed { idx, profile ->
                        if (idx > 0) CalmRowDivider()
                        CalmSettingsRow(
                            title = profile.label,
                            subtitle = profile.tagline,
                            trailing = {
                                RadioButton(
                                    selected = preferences.themeProfile == profile,
                                    onClick = { onSetThemeProfile(profile) }
                                )
                            },
                            onClick = { onSetThemeProfile(profile) }
                        )
                    }
                }
            }
            item {
                CalmSettingsGroup(header = "Effects & accessibility") {
                    CalmSettingsRow(
                        title = "Adaptive wallpaper colours",
                        trailing = {
                            Switch(
                                checked = preferences.dynamicColor,
                                onCheckedChange = onSetDynamicColor
                            )
                        }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Ambient visuals",
                        subtitle = "Off by default for focused workspace density",
                        trailing = {
                            Switch(
                                checked = preferences.extendedVisuals,
                                onCheckedChange = onSetExtendedVisuals
                            )
                        }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Reduced motion",
                        subtitle = "Replaces spring morphs with quick fades",
                        trailing = {
                            Switch(
                                checked = preferences.reducedMotionEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch { container.preferencesStore.setReducedMotionEnabled(enabled) }
                                }
                            )
                        }
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Left-handed call tray",
                        subtitle = "Mirrors the default dock position",
                        trailing = {
                            Switch(
                                checked = preferences.leftHandedTrayEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch { container.preferencesStore.setLeftHandedTrayEnabled(enabled) }
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AppSigningSubScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    CalmSettingsSubScaffold(
        title = "App signing",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            item {
                CalmSettingsGroup(header = "Package identity") {
                    CalmSettingsRow(
                        title = "Package name",
                        subtitle = context.packageName,
                        icon = Icons.Outlined.Security
                    )
                    CalmRowDivider()
                    CalmSettingsRow(
                        title = "Copy package name",
                        icon = Icons.Outlined.ContentCopy,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Package", context.packageName))
                            Toast.makeText(context, "Copied package name", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ComputeBridgeSubScreen(
    remoteUrl: String,
    onBack: () -> Unit,
    onPing: (String) -> Unit
) {
    var draft by remember(remoteUrl) { mutableStateOf(remoteUrl) }
    CalmSettingsSubScaffold(
        title = "Compute bridge",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            item {
                CalmSettingsGroup(header = "Runner endpoint") {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            label = { Text("Colab tunnel or companion URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onPing(draft) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Test connection")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ModelsKeysSubScreen(
    keyStatuses: List<KeySourceStatus>,
    onBack: () -> Unit,
    onEditKey: (SecretProviderKey) -> Unit
) {
    CalmSettingsSubScaffold(
        title = "Models and keys",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            item {
                CalmSettingsGroup(header = "API keys") {
                    keyStatuses.forEachIndexed { idx, status ->
                        if (idx > 0) CalmRowDivider()
                        CalmSettingsRow(
                            title = status.providerKey.label,
                            subtitle = if (status.isConfigured) status.sourceLabel else "Not configured",
                            badgeText = if (status.isConfigured) "Saved" else "Empty",
                            badgeTone = if (status.isConfigured) CalmBadgeTone.SUCCESS else CalmBadgeTone.NEUTRAL,
                            showChevron = true,
                            onClick = { onEditKey(status.providerKey) }
                        )
                    }
                }
            }
        }
    }
}
