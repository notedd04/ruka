package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.core.security.WorkspaceAuthSnapshot
import com.example.core.security.readRuntimeSigningSha1AndSha256
import com.example.data.local.AppPreferences
import com.example.engine.GithubDeviceCodePrompt
import com.example.engine.OffloadedTaskState
import com.example.engine.RemoteComputeState
import com.example.ui.components.AioBadgeTone
import com.example.ui.components.AioGroupDivider
import com.example.ui.components.AioPrimaryButton
import com.example.ui.components.AioSettingsGroup
import com.example.ui.components.AioSettingsRow
import com.example.ui.components.AioSpacing
import com.example.ui.components.AioSubScreenScaffold
import com.example.viewmodel.SyncStatusUi
import com.google.firebase.auth.FirebaseUser

/**
 * Calm Editorial Account & Sign-in screen.
 * Keeps Google Sign-in & Firebase sync front and center while progressive-disclosing
 * developer compute bridges and app signing details.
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val (sha1, sha256) = remember(context) { readRuntimeSigningSha1AndSha256(context) }
    var showComputeDetails by remember { mutableStateOf(false) }

    LaunchedEffect(currentUser?.uid) {
        onRefreshWorkspaceStatus()
    }

    AioSubScreenScaffold(
        title = "Account",
        subtitle = currentUser?.email ?: preferences.cachedGoogleEmail.ifBlank { "Sign-in and cloud sync" },
        onBack = onBack,
        testTag = "account_connections_screen",
        actions = {
            Box(modifier = Modifier.padding(end = 8.dp)) {
                GoogleAccountObsidianAvatar(
                    currentUser = currentUser,
                    preferences = preferences,
                    size = 36.dp
                )
            }
        }
    ) {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(AioSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
        ) {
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

            item(key = "firebase_identity_status") {
                val activeCount = workspaceSnapshot.statuses.count { it.connected }
                AioSettingsGroup(title = "Cloud sync") {
                    AioSettingsRow(
                        title = "Firebase sync",
                        subtitle = if (currentUser != null) {
                            "Signed in · $activeCount connected services syncing"
                        } else {
                            "Local only until you sign in with Google"
                        },
                        badgeText = if (currentUser != null) "Synced" else "Local",
                        badgeTone = if (currentUser != null) AioBadgeTone.POSITIVE else AioBadgeTone.NEUTRAL,
                        icon = Icons.Outlined.CloudSync,
                        showChevron = false
                    )
                }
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
                            AioSettingsRow(
                                title = "SHA-1",
                                subtitle = sha1,
                                showChevron = false
                            )
                        }
                        if (sha256.isNotBlank()) {
                            AioGroupDivider()
                            AioSettingsRow(
                                title = "SHA-256",
                                subtitle = sha256,
                                showChevron = false
                            )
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("account_copy_sha1_btn")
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
        }
    }
}
