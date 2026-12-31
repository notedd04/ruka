package com.example.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AioContainer
import com.example.core.security.WorkspaceAuthSnapshot
import com.example.core.security.readRuntimeSigningSha1AndSha256
import com.example.data.local.AppPreferences
import com.example.data.local.GeminiConnectionMode
import com.example.engine.GithubDeviceCodePrompt
import com.example.engine.OffloadedTaskState
import com.example.engine.RemoteComputeState
import com.example.gemini.android.GeminiWebSignInActivity
import com.example.gemini.android.WebAccountRecord
import com.example.gemini.android.WebSessionVault
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.GeminiCapability
import com.example.gemini.protocol.WebAccountState
import com.example.ui.components.AioBadgeTone
import com.example.ui.components.AioCapabilityChip
import com.example.ui.components.AioConfirmDialog
import com.example.ui.components.AioGroupDivider
import com.example.ui.components.AioPrimaryButton
import com.example.ui.components.AioSettingsGroup
import com.example.ui.components.AioSettingsRow
import com.example.ui.components.AioSpacing
import com.example.ui.components.AioStatusBadge
import com.example.ui.components.AioSubScreenScaffold
import com.example.ui.components.AioUsageMeterBar
import com.example.ui.theme.EditorialAmberDark
import com.example.ui.theme.EditorialAmberLight
import com.example.ui.theme.EditorialGreenDark
import com.example.ui.theme.EditorialGreenLight
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.viewmodel.SyncStatusUi
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ambitious Profile & Account Identity Hub (AIO v6.1):
 * - Unified identity header with live sync dot
 * - Gemini Session Health Card with real current/weekly usage meters, tier summary & one-tap Reconnect/Sync
 * - Connected Capabilities strip (Extensions, Notebooks, Scheduled, Media library)
 * - Saved Web Session accounts with in-place Re-auth preserving 1:1 thread bindings
 * - Progressive-disclosed Developer Tools & quiet muted-red danger actions at bottom
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountConnectionsScreen(
    currentUser: FirebaseUser?,
    preferences: AppPreferences,
    isOnline: Boolean,
    syncStatus: SyncStatusUi,
    workspaceSnapshot: WorkspaceAuthSnapshot,
    workspaceActionMessage: String?,
    remoteComputeState: RemoteComputeState,
    githubDevicePrompt: GithubDeviceCodePrompt? = null,
    githubDeviceStatus: String? = null,
    onBack: () -> Unit,
    onClearWorkspaceActionMessage: () -> Unit,
    onSetUseGoogleAvatarAccent: (Boolean) -> Unit,
    onRequestWorkspaceConsent: (String?) -> Unit,
    onBackupWorkspacesToDrive: () -> Unit,
    onExportWorkspacesJson: () -> String,
    onImportWorkspacesJson: (String) -> Result<String>,
    onWorkspaceActionFeedback: (String) -> Unit,
    onTriggerCloudSync: () -> Unit,
    onRefreshWorkspaceStatus: () -> Unit,
    onSignOutClearCache: () -> Unit,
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
    onCancelGithubDeviceFlow: () -> Unit,
    onDeleteAccountAndData: suspend () -> Result<String> = { Result.failure(IllegalStateException("Unavailable")) },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val container = remember(context) { AioContainer.getInstance(context) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val isDark = LocalAioVisualTokens.current.isDark
    val webAccounts by container.webSessionVault.accounts.collectAsState()
    val (sha1, sha256) = remember(context) { readRuntimeSigningSha1AndSha256(context) }
    var showComputeDetails by remember { mutableStateOf(false) }
    var isSyncingUsage by remember { mutableStateOf(false) }
    var pendingDisconnect by remember { mutableStateOf<WebAccountRecord?>(null) }
    var showDeleteAccountConfirm by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }

    val activeWebAcct = remember(webAccounts, preferences.activeWebAccountId) {
        webAccounts.firstOrNull { it.id == preferences.activeWebAccountId } ?: webAccounts.firstOrNull()
    }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    val reauthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "Gemini session updated in place", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(currentUser?.uid) {
        onRefreshWorkspaceStatus()
    }

    AioSubScreenScaffold(
        title = "Profile",
        subtitle = "Identity, Gemini session & sync",
        onBack = onBack,
        testTag = "account_connections_screen"
    ) {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
            // 1. Unified Identity Hero Header
            item(key = "profile_identity_hero") {
                val dotColor = when {
                    activeWebAcct?.state == WebAccountState.ACTIVE || currentUser != null ->
                        if (isDark) EditorialGreenDark else EditorialGreenLight
                    activeWebAcct?.state == WebAccountState.LIMITED ->
                        if (isDark) EditorialAmberDark else EditorialAmberLight
                    else -> MaterialTheme.colorScheme.outline
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AioSpacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box {
                            GoogleAccountObsidianAvatar(
                                currentUser = currentUser,
                                preferences = preferences,
                                size = 56.dp
                            )
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = currentUser?.displayName?.takeIf { it.isNotBlank() }
                                    ?: activeWebAcct?.label
                                    ?: "AIO Workspace",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 20.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentUser?.email
                                    ?: preferences.cachedGoogleEmail.ifBlank {
                                        if (activeWebAcct != null) "Gemini Web · ${activeWebAcct.maskedCookieHint}" else "Local device session"
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AioStatusBadge(
                                    text = if (isOnline) "Online" else "Offline",
                                    tone = if (isOnline) AioBadgeTone.POSITIVE else AioBadgeTone.WARNING
                                )
                                AioStatusBadge(
                                    text = when (preferences.geminiConnectionMode) {
                                        GeminiConnectionMode.WEB_SESSION -> "Web session"
                                        GeminiConnectionMode.GEMINI_API -> "Gemini API"
                                        GeminiConnectionMode.GOOGLE_ACCOUNT -> "Firebase AI"
                                    },
                                    tone = AioBadgeTone.ACCENT
                                )
                            }
                        }
                    }
                }
            }

            // 1b. Primary Built-in AI card (Firebase AI) for standard beta testers
            if (!preferences.developerMode) {
                item(key = "firebase_ai_primary") {
                    AioSettingsGroup(title = "Built-in Gemini AI") {
                        AioSettingsRow(
                            title = "Firebase AI active",
                            subtitle = "Ready out of the box — no API key needed. Sign in below to sync chats and projects across devices.",
                            badgeText = "Ready",
                            badgeTone = AioBadgeTone.POSITIVE,
                            icon = Icons.Outlined.AutoAwesome,
                            showChevron = false
                        )
                    }
                }
            }

            // 2. Gemini Session Health & Live Usage Meters Card (Advanced / Developer Mode)
            if (preferences.developerMode) {
            item(key = "gemini_session_health") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("profile_gemini_health_card")
                ) {
                    Column(
                        modifier = Modifier.padding(AioSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Gemini session health",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = SpaceGroteskFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = activeWebAcct?.let { acct ->
                                        val refreshedStr = if (acct.lastRefreshedAtMillis > 0L) {
                                            "Refreshed ${timeFmt.format(Date(acct.lastRefreshedAtMillis))}"
                                        } else "Waiting for first sync"
                                        "${acct.label} · $refreshedStr"
                                    } ?: "Connect your Gemini account for 1:1 thread sync & media",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            activeWebAcct?.let { acct ->
                                val tone = when (acct.state) {
                                    WebAccountState.ACTIVE -> AioBadgeTone.POSITIVE
                                    WebAccountState.LIMITED -> AioBadgeTone.WARNING
                                    WebAccountState.EXPIRED, WebAccountState.NEEDS_REAUTH -> AioBadgeTone.DANGER
                                    WebAccountState.DISABLED -> AioBadgeTone.NEUTRAL
                                }
                                val label = when (acct.state) {
                                    WebAccountState.ACTIVE -> "Connected"
                                    WebAccountState.LIMITED -> "Limited"
                                    WebAccountState.EXPIRED -> "Expired"
                                    WebAccountState.NEEDS_REAUTH -> "Reconnect"
                                    WebAccountState.DISABLED -> "Disabled"
                                }
                                AioStatusBadge(text = label, tone = tone)
                            }
                        }

                        if (activeWebAcct != null) {
                            val usage = activeWebAcct.usageSnapshot
                            val readAt = usage.readAtMillis
                            val stamp = when {
                                readAt == null -> "not synced"
                                usage.isEstimated -> "estimated"
                                else -> "read ${timeFmt.format(Date(readAt))}"
                            }
                            AioUsageMeterBar(
                                label = "Current window",
                                percent = usage.currentPercent,
                                resetHint = usage.currentResetAt,
                                timestampHint = stamp
                            )
                            if (usage.weeklyPercent != null || usage.weeklyResetAt != null) {
                                AioUsageMeterBar(
                                    label = "Weekly allowance",
                                    percent = usage.weeklyPercent,
                                    resetHint = usage.weeklyResetAt,
                                    timestampHint = stamp
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        reauthLauncher.launch(
                                            GeminiWebSignInActivity.createIntent(
                                                context,
                                                existingAccountId = activeWebAcct.id,
                                                accountLabel = activeWebAcct.label
                                            )
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_reconnect_gemini_btn")
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Reconnect",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    enabled = !isSyncingUsage && isOnline,
                                    onClick = {
                                        isSyncingUsage = true
                                        scope.launch {
                                            try {
                                                val ref = AccountRef(id = activeWebAcct.id, label = activeWebAcct.label)
                                                container.webSessionClient.rotateCookies(activeWebAcct.id)
                                                val updated = container.geminiAccountSyncCoordinator.refreshUsage(ref, container.webSessionClient)
                                                Toast.makeText(
                                                    context,
                                                    if (updated?.currentPercent != null) "Usage synced: ${updated.currentPercent}%" else "Session checked",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } catch (t: Throwable) {
                                                Toast.makeText(
                                                    context,
                                                    "Could not sync right now. Check connection and try again.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } finally {
                                                isSyncingUsage = false
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_sync_gemini_btn")
                                ) {
                                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isSyncingUsage) "Syncing…" else "Sync now",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            AioPrimaryButton(
                                text = "Connect Gemini account",
                                icon = Icons.Outlined.Add,
                                onClick = {
                                    reauthLauncher.launch(
                                        GeminiWebSignInActivity.createIntent(context, null, "Account 1")
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_connect_gemini_btn")
                            )
                        }
                    }
                }
            }

            // 3. Connected Capabilities Strip
            item(key = "capabilities_strip") {
                val caps = activeWebAcct?.capabilities.orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Capabilities",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = AioSpacing.xs)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AioCapabilityChip(
                            label = "Extensions",
                            active = GeminiCapability.EXTENSIONS in caps || workspaceSnapshot.statuses.any { it.connected },
                            icon = Icons.Outlined.Extension
                        )
                        AioCapabilityChip(
                            label = "Media library",
                            active = GeminiCapability.IMAGE_GEN in caps,
                            icon = Icons.Outlined.PhotoLibrary
                        )
                    }
                }
            }

            // 4. Saved Gemini Web Accounts List (in-place switch & re-auth)
            if (webAccounts.isNotEmpty()) {
                item(key = "saved_web_accounts") {
                    AioSettingsGroup(title = "Gemini accounts") {
                        webAccounts.forEachIndexed { idx, acct ->
                            if (idx > 0) AioGroupDivider()
                            val isActive = acct.id == activeWebAcct?.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = acct.label,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${acct.maskedCookieHint.ifBlank { "Encrypted" }}${acct.usageSnapshot.currentPercent?.let { " · $it% used" }.orEmpty()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isActive) {
                                    AioStatusBadge(text = "Active", tone = AioBadgeTone.ACCENT)
                                } else {
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                container.preferencesStore.setActiveWebAccountId(acct.id)
                                                runCatching {
                                                    container.webSessionClient.init(AccountRef(id = acct.id, label = acct.label))
                                                }
                                                Toast.makeText(context, "Switched to ${acct.label}", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Switch")
                                    }
                                }
                            }
                        }
                        AioGroupDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    reauthLauncher.launch(
                                        GeminiWebSignInActivity.createIntent(
                                            context,
                                            existingAccountId = null,
                                            accountLabel = "Account ${webAccounts.size + 1}"
                                        )
                                    )
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add account")
                            }
                        }
                    }
                }
            }
            }

            // 5. Google Workspace & Cloud Backup Hub
            item(key = "google_workspace_hub") {
                GoogleWorkspaceHubCard(
                    currentUser = currentUser,
                    preferences = preferences,
                    isOnline = isOnline,
                    syncStatus = syncStatus,
                    workspaceSnapshot = workspaceSnapshot,
                    workspaceActionMessage = workspaceActionMessage,
                    onClearActionMessage = onClearWorkspaceActionMessage,
                    onSetUseGoogleAvatarAccent = onSetUseGoogleAvatarAccent,
                    onRequestWorkspaceConsent = onRequestWorkspaceConsent,
                    onBackupWorkspacesToDrive = onBackupWorkspacesToDrive,
                    onExportWorkspacesJson = onExportWorkspacesJson,
                    onImportWorkspacesJson = onImportWorkspacesJson,
                    onWorkspaceActionFeedback = onWorkspaceActionFeedback,
                    onTriggerCloudSync = onTriggerCloudSync,
                    onSignOutClearCache = onSignOutClearCache
                )
            }

            if (preferences.developerMode) {
                item(key = "remote_compute_toggle") {
                    AioSettingsGroup(title = "Developer tools") {
                        AioSettingsRow(
                            title = "GitHub Codespaces and Colab",
                            subtitle = if (remoteComputeState.githubConnected) {
                                "@${remoteComputeState.githubUsername.ifBlank { "connected" }}"
                            } else {
                                "Manage remote runner and codespaces"
                            },
                            badgeText = if (remoteComputeState.githubConnected) "Connected" else "Not set up",
                            badgeTone = if (remoteComputeState.githubConnected) AioBadgeTone.POSITIVE else AioBadgeTone.NEUTRAL,
                            icon = Icons.Outlined.Hub,
                            onClick = { showComputeDetails = !showComputeDetails }
                        )
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "App signing identity",
                            subtitle = context.packageName,
                            icon = Icons.Outlined.VerifiedUser,
                            showChevron = false
                        )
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
                                        Toast.makeText(context, "Copied AIO SHA-1", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("account_copy_sha1_btn")
                                )
                            }
                        }
                    }
                }

                if (showComputeDetails) {
                    item(key = "remote_compute_hub") {
                        RemoteComputeHubCard(
                            preferences = preferences,
                            isOnline = isOnline,
                            remoteComputeState = remoteComputeState,
                            actionMessage = workspaceActionMessage,
                            onClearActionMessage = onClearWorkspaceActionMessage,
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

            // 6. Quiet danger row at the bottom
            if ((preferences.developerMode && activeWebAcct != null) || currentUser != null) {
                item(key = "danger_disconnect") {
                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AioSettingsGroup {
                        if (preferences.developerMode && activeWebAcct != null) {
                            AioSettingsRow(
                                title = "Disconnect ${activeWebAcct.label}",
                                subtitle = "Wipes encrypted cookies only; local chats remain",
                                icon = Icons.Outlined.DeleteOutline,
                                destructive = true,
                                showChevron = false,
                                testTag = "profile_disconnect_gemini_row",
                                onClick = { pendingDisconnect = activeWebAcct }
                            )
                        }
                        if (preferences.developerMode && activeWebAcct != null && currentUser != null) {
                            AioGroupDivider()
                        }
                        if (currentUser != null) {
                            AioSettingsRow(
                                title = if (isDeletingAccount) "Deleting account & data…" else "Delete account & cloud data",
                                subtitle = "Erases your cloud sync data, keys, and local workspace permanently",
                                icon = Icons.Outlined.DeleteOutline,
                                destructive = true,
                                showChevron = false,
                                testTag = "profile_delete_account_row",
                                onClick = { if (!isDeletingAccount) showDeleteAccountConfirm = true }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDisconnect?.let { acct ->
        AioConfirmDialog(
            title = "Disconnect ${acct.label}?",
            message = "Removes its encrypted Gemini session cookies and clears WebView cookies. Your local chats stay intact.",
            confirmLabel = "Disconnect",
            destructive = true,
            onConfirm = {
                container.webSessionVault.removeAccount(acct.id)
                WebSessionVault.clearAppWebViewCookies()
                pendingDisconnect = null
                Toast.makeText(context, "Disconnected ${acct.label}", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { pendingDisconnect = null }
        )
    }

    if (showDeleteAccountConfirm) {
        AioConfirmDialog(
            title = "Delete account & all data?",
            message = "Permanently deletes your AIO account link, cloud sync data, saved API keys, and local chats/projects on this device.",
            confirmLabel = "Delete everything",
            destructive = true,
            onConfirm = {
                showDeleteAccountConfirm = false
                isDeletingAccount = true
                scope.launch {
                    val outcome = onDeleteAccountAndData()
                    isDeletingAccount = false
                    Toast.makeText(
                        context,
                        outcome.getOrElse { it.localizedMessage ?: "Account deletion failed." },
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onDismiss = { showDeleteAccountConfirm = false }
        )
    }
}
