package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.security.WorkspaceAuthSnapshot
import com.example.core.security.readRuntimeSigningSha1AndSha256
import com.example.data.local.AppPreferences
import com.example.engine.GithubDeviceCodePrompt
import com.example.engine.OffloadedTaskState
import com.example.engine.RemoteComputeState
import com.example.ui.components.StudioCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import com.example.viewmodel.SyncStatusUi
import com.google.firebase.auth.FirebaseUser

/**
 * Full-screen dedicated AIO Account & Connections management page.
 * Centralizes Google Sign-In, Firebase Cloud Sync, Google Ecosystem (Drive, Docs, Calendar, Maps, Gmail, Labs),
 * 403/OAuth Verification diagnostics, GitHub Repositories & Codespaces, Colab Bridge, and AIO App Signing Identity
 * so the main Settings screen remains focused and unbloated.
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

    BackHandler(onBack = onBack)

    LaunchedEffect(currentUser?.uid) {
        onRefreshWorkspaceStatus()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
            .testTag("account_connections_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("account_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Account & Connections",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    fontFamily = SpaceGroteskFamily,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = currentUser?.email ?: preferences.cachedGoogleEmail.ifBlank { "Manage Google Ecosystem, Firebase & GitHub" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GoogleAccountObsidianAvatar(
                currentUser = currentUser,
                preferences = preferences,
                size = 38.dp
            )
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 840.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                StudioCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CloudSync, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                Text("Firebase Sync & Identity", style = MaterialTheme.typography.titleSmall, fontFamily = SpaceGroteskFamily)
                            }
                            Surface(
                                color = if (currentUser != null) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (currentUser != null) "ACTIVE · $activeCount/6" else "LOCAL ONLY",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = if (currentUser != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = if (currentUser != null) {
                                "UID ${currentUser.uid.take(10)}… · Workspaces, chats, knowledge & models sync bidirectionally to Firestore."
                            } else {
                                "Sign in with Google above to sync chats, workspaces, knowledge nodes & settings across devices."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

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

            item(key = "aio_signing_identity") {
                StudioCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                            Text("AIO App Signing & Verification", style = MaterialTheme.typography.titleSmall, fontFamily = SpaceGroteskFamily)
                        }
                        Text(
                            text = "Package: ${context.packageName}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (sha1.isNotBlank()) {
                            Text(
                                text = "Release Key SHA-1: $sha1",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (sha256.isNotBlank()) {
                            Text(
                                text = "SHA-256: $sha256",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (sha1.isNotBlank()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(sha1))
                                        Toast.makeText(context, "Copied AIO SHA-1", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .testTag("account_copy_sha1_btn")
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy SHA-1")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
