package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import coil.compose.AsyncImage
import com.example.R
import com.example.core.security.WorkspaceAuthSnapshot
import com.example.core.security.onGoogleSignInClicked
import com.example.core.security.signOutGoogle
import com.example.data.local.AppPreferences
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import com.example.engine.OffloadedTaskState
import com.example.engine.RemoteComputeManager
import com.example.engine.RemoteComputeState
import com.example.ui.components.ErrorBanner
import com.example.ui.components.OffloadedTaskCard
import com.example.ui.components.StudioCard
import com.example.ui.components.SyncSheetSystemBars
import com.example.ui.theme.EditorialGreenDark
import com.example.ui.theme.EditorialGreenLight
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.viewmodel.SyncStatusUi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.core.content.FileProvider
import com.google.firebase.auth.FirebaseUser
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GoogleAccountObsidianAvatar(
    currentUser: FirebaseUser?,
    preferences: AppPreferences,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val cachedFile = remember(preferences.cachedGoogleAvatarPath) {
        preferences.cachedGoogleAvatarPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
    }
    val displayName = currentUser?.displayName?.takeIf { it.isNotBlank() } ?: preferences.cachedGoogleName
    val email = currentUser?.email?.takeIf { it.isNotBlank() } ?: preferences.cachedGoogleEmail
    val initial = (displayName.take(1).ifBlank { email.take(1) }).uppercase()

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.4.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                cachedFile != null -> AsyncImage(
                    model = cachedFile,
                    contentDescription = stringResource(R.string.cd_google_avatar),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
                currentUser?.photoUrl != null -> AsyncImage(
                    model = currentUser.photoUrl.toString(),
                    contentDescription = stringResource(R.string.cd_google_avatar),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
                initial.isNotBlank() -> Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                else -> Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Login,
                    contentDescription = stringResource(R.string.cd_google_sign_in),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(size * 0.48f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoogleWorkspaceHubCard(
    currentUser: FirebaseUser?,
    preferences: AppPreferences,
    isOnline: Boolean,
    syncStatus: SyncStatusUi,
    workspaceSnapshot: WorkspaceAuthSnapshot,
    workspaceActionMessage: String?,
    onClearActionMessage: () -> Unit,
    onSetUseGoogleAvatarAccent: (Boolean) -> Unit,
    onRequestWorkspaceConsent: (String?) -> Unit,
    onBackupWorkspacesToDrive: () -> Unit,
    onExportWorkspacesJson: () -> String = { "{}" },
    onImportWorkspacesJson: (String) -> Result<String> = { Result.failure(IllegalStateException("Unavailable")) },
    onWorkspaceActionFeedback: (String) -> Unit = {},
    onTriggerCloudSync: () -> Unit,
    onSignOutClearCache: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    var authError by remember { mutableStateOf<String?>(null) }
    var isSigningIn by remember { mutableStateOf(false) }
    var showTroubleshooter by remember { mutableStateOf(false) }
    val (sha1Fingerprint, sha256Fingerprint) = remember(context) {
        com.example.core.security.readRuntimeSigningSha1AndSha256(context)
    }

    val saveLocalBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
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

    val restoreLocalBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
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

    val effectiveEmail = currentUser?.email?.takeIf { it.isNotBlank() } ?: preferences.cachedGoogleEmail
    val effectiveName = currentUser?.displayName?.takeIf { it.isNotBlank() }
        ?: preferences.cachedGoogleName.ifBlank { "Google Account" }

    StudioCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GoogleAccountObsidianAvatar(
                    currentUser = currentUser,
                    preferences = preferences,
                    size = 46.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (currentUser != null) effectiveName else "Google Account & Workspace",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            currentUser != null && !isOnline -> "$effectiveEmail · Offline cache active"
                            currentUser != null -> effectiveEmail.ifBlank { "Signed in with Google" }
                            !isOnline -> "Offline — sign in once internet returns for Drive, Calendar & Gmail"
                            else -> "Sign in for cloud sync, avatar accent, Drive, Calendar & Gmail"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (currentUser != null || preferences.avatarAccentPrimaryArgb != 0L) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (preferences.avatarAccentPrimaryArgb != 0L) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(preferences.avatarAccentPrimaryArgb.toInt()))
                            )
                        } else {
                            Icon(Icons.Outlined.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Google Avatar Accent Tint", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Blend accents from your Google profile photo while keeping Light & Dark surfaces crisp",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.useGoogleAvatarAccent,
                            onCheckedChange = onSetUseGoogleAvatarAccent,
                            modifier = Modifier.testTag("settings_avatar_accent_switch")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "GOOGLE ECOSYSTEM",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Connect services individually so each scope stays isolated. Google Maps, Google Labs & Firebase Sync work without OAuth verification; Drive, Docs, Calendar & Gmail require either GCP verification or a listed Test User.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                workspaceSnapshot.statuses.forEach { resource ->
                    val badgeText = when {
                        resource.apiBlocked -> "Blocked (403)"
                        resource.connected -> "Ready"
                        !isOnline && currentUser != null -> "Offline"
                        resource.requiresConsent -> "Connect"
                        else -> "Signed out"
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (resource.apiBlocked) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when (resource.iconResName) {
                                        "docs" -> Icons.Outlined.Description
                                        "calendar" -> Icons.Outlined.Event
                                        "gmail" -> Icons.Outlined.Email
                                        "maps" -> Icons.Outlined.LocationOn
                                        "labs" -> Icons.Outlined.Science
                                        else -> Icons.Outlined.CloudSync
                                    },
                                    contentDescription = resource.serviceName,
                                    tint = when {
                                        resource.apiBlocked -> MaterialTheme.colorScheme.error
                                        resource.connected -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(resource.serviceName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = resource.details,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    color = when {
                                        resource.apiBlocked -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                                        resource.connected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = badgeText,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        color = when {
                                            resource.apiBlocked -> MaterialTheme.colorScheme.onErrorContainer
                                            resource.connected -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if ((currentUser != null && resource.requiresConsent) ||
                                (resource.apiBlocked && resource.helpUrl.isNotBlank()) ||
                                resource.actionUrl.isNotBlank()
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (currentUser != null && resource.requiresConsent && resource.scopeUrl.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { onRequestWorkspaceConsent(resource.serviceKey) },
                                            enabled = isOnline,
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("connect_service_${resource.serviceKey}_btn")
                                        ) {
                                            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(15.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Connect ${resource.serviceName}")
                                        }
                                    }
                                    if (resource.apiBlocked && resource.helpUrl.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { openExternalUrl(context, resource.helpUrl) },
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("enable_api_${resource.iconResName}_btn")
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(15.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Open GCP Console")
                                        }
                                    }
                                    if (resource.connected && resource.actionUrl.isNotBlank()) {
                                        TextButton(
                                            onClick = { openExternalUrl(context, resource.actionUrl) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("open_service_${resource.serviceKey}_btn")
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Open")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Google OAuth 403 / Verification Troubleshooter Card
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showTroubleshooter = !showTroubleshooter }
                                .heightIn(min = 48.dp)
                                .testTag("google_403_troubleshooter_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Google 403 & Verification Troubleshooter",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            Icon(
                                imageVector = if (showTroubleshooter) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (showTroubleshooter) "Collapse troubleshooter" else "Expand troubleshooter"
                            )
                        }
                        if (showTroubleshooter) {
                            Text(
                                text = "1. Add your Google email under OAuth Consent Screen -> Audience -> Test Users so Drive/Docs/Calendar/Gmail allow testing without Google app review.\n" +
                                    "2. Confirm Android OAuth Client matches package ${context.packageName} and this release SHA-1 fingerprint:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (sha1Fingerprint.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "SHA-1: $sha1Fingerprint",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp
                                        )
                                        if (sha256Fingerprint.isNotBlank()) {
                                            Text(
                                                text = "SHA-256: ${sha256Fingerprint.take(47)}...",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 9.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (sha1Fingerprint.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(sha1Fingerprint))
                                            Toast.makeText(context, "Copied SHA-1 fingerprint", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("copy_runtime_sha1_btn")
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Copy SHA-1")
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        openExternalUrl(context, com.example.core.security.GoogleWorkspaceManager.OAUTH_CONSENT_SCREEN_URL)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("open_gcp_consent_screen_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("OAuth Test Users")
                                }
                                OutlinedButton(
                                    onClick = {
                                        openExternalUrl(context, com.example.core.security.GoogleWorkspaceManager.GCP_CREDENTIALS_URL)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("open_gcp_credentials_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("GCP Credentials")
                                }
                            }
                        }
                    }
                }
            }

            if (!workspaceActionMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = workspaceActionMessage,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearActionMessage, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Dismiss message", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            authError?.let { ErrorBanner(message = it, onDismiss = { authError = null }) }

            if (currentUser == null) {
                Button(
                    onClick = {
                        if (!isOnline) {
                            authError = "Internet connection required to sign in with Google."
                            return@Button
                        }
                        authError = null
                        isSigningIn = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onAuthSuccess = {
                                isSigningIn = false
                                onTriggerCloudSync()
                            },
                            onAuthError = { msg ->
                                isSigningIn = false
                                authError = msg
                            },
                            onAuthCancelled = { isSigningIn = false }
                        )
                    },
                    enabled = !isSigningIn,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_google_signin_btn")
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.AutoMirrored.Outlined.Login, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSigningIn) "Signing in…" else "Sign in with Google")
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (!workspaceSnapshot.hasWorkspaceConsent) {
                        Button(
                            onClick = { onRequestWorkspaceConsent(null) },
                            enabled = isOnline,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_grant_workspace_btn")
                        ) {
                            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Grant All Scopes")
                        }
                    }
                    OutlinedButton(
                        onClick = onBackupWorkspacesToDrive,
                        enabled = isOnline,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_drive_backup_btn")
                    ) {
                        Icon(Icons.Outlined.Backup, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back up to Drive")
                    }
                    Button(
                        onClick = onTriggerCloudSync,
                        enabled = isOnline && syncStatus !is SyncStatusUi.Syncing,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_sync_now_btn")
                    ) {
                        if (syncStatus is SyncStatusUi.Syncing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.CloudSync, null, Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Sync Now")
                    }
                    OutlinedButton(
                        onClick = {
                            signOutGoogle(credentialManager, scope, context = context) {
                                onSignOutClearCache()
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("settings_signout_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }

            // Zero-permission local JSON backup / restore / share (always works even if Google APIs return 403 or offline)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                        saveLocalBackupLauncher.launch("aio-workspaces-$stamp.json")
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("settings_local_backup_btn")
                ) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Backup (.json)")
                }
                OutlinedButton(
                    onClick = { restoreLocalBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("settings_local_restore_btn")
                ) {
                    Icon(Icons.Outlined.FileOpen, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore (.json)")
                }
                OutlinedButton(
                    onClick = {
                        shareWorkspaceJsonBackup(
                            context = context,
                            jsonPayload = onExportWorkspacesJson(),
                            onError = onWorkspaceActionFeedback
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("settings_share_backup_btn")
                ) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Backup")
                }
            }

            when (syncStatus) {
                is SyncStatusUi.Success -> {
                    val report = syncStatus.report
                    val timeLabel = remember(report.timestampMillis) {
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(report.timestampMillis))
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_sync_dashboard")
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Last synced: $timeLabel",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Pushed ${report.uploadedCount} new · Pulled ${report.downloadedCount} remote · Updated ${report.updatedCount} existing",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                is SyncStatusUi.Error -> ErrorBanner(message = syncStatus.message)
                else -> {}
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteComputeHubCard(
    preferences: AppPreferences,
    isOnline: Boolean,
    remoteComputeState: RemoteComputeState,
    actionMessage: String? = null,
    onClearActionMessage: () -> Unit = {},
    onSaveGithubToken: (String) -> Unit,
    onDisconnectGithub: () -> Unit,
    onControlCodespace: (name: String, action: String) -> Unit,
    onInitializeWorkspaceRepo: () -> Unit = {},
    onCreateWorkspaceCodespace: () -> Unit = {},
    onSyncSecretsToGithub: () -> Unit = {},
    onRefreshOffloadTasks: () -> Unit = {},
    onOpenOffloadedCreation: (OffloadedTaskState) -> Unit = {},
    onPingRemoteBridge: (String) -> Unit,
    onRefreshRemoteCompute: () -> Unit,
    githubDevicePrompt: com.example.engine.GithubDeviceCodePrompt? = null,
    githubDeviceStatus: String? = null,
    onStartGithubDeviceFlow: (String) -> Unit = {},
    onCancelGithubDeviceFlow: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tokens = LocalAioVisualTokens.current
    var githubPatDraft by remember { mutableStateOf("") }
    var githubClientIdDraft by remember { mutableStateOf("") }
    var showDeviceFlowInput by remember { mutableStateOf(false) }
    var bridgeUrlDraft by remember(preferences.remoteCompanionUrl) {
        mutableStateOf(preferences.remoteCompanionUrl)
    }

    StudioCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = stringResource(R.string.cd_remote_compute),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.remote_compute_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily
                    )
                }
                IconButton(
                    onClick = onRefreshRemoteCompute,
                    enabled = isOnline && !remoteComputeState.isBusy,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_refresh_compute_btn")
                ) {
                    if (remoteComputeState.isBusy) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh remote compute")
                    }
                }
            }

            if (!actionMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = actionMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onClearActionMessage,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Dismiss status", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // GitHub Codespaces & Private Autonomous Workspace section
            Surface(
                color = tokens.glassSurfaceElevated,
                border = BorderStroke(1.dp, tokens.glassBorderTop),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "GitHub Codespaces",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        Surface(
                            color = if (remoteComputeState.githubConnected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = if (remoteComputeState.githubConnected && remoteComputeState.githubUsername.isNotBlank()) {
                                    "@${remoteComputeState.githubUsername}"
                                } else if (remoteComputeState.githubConnected) "Connected" else "Setup needed",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = if (remoteComputeState.githubConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = remoteComputeState.codespacesStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!remoteComputeState.githubConnected) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { openExternalUrl(context, RemoteComputeManager.GITHUB_PAT_CREATE_URL) },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("codespaces_get_token_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("1-Tap GitHub Token")
                            }
                            OutlinedButton(
                                onClick = { showDeviceFlowInput = !showDeviceFlowInput },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("codespaces_device_flow_toggle_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Login, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("OAuth Device Flow")
                            }
                        }
                        if (showDeviceFlowInput || githubDevicePrompt != null || !githubDeviceStatus.isNullOrBlank()) {
                            if (githubDevicePrompt != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "Device Code: ${githubDevicePrompt.userCode}",
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = githubDeviceStatus ?: "Enter the code in GitHub to finish sign-in.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(githubDevicePrompt.userCode))
                                                    openExternalUrl(context, githubDevicePrompt.verificationUri)
                                                },
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text("Copy Code & Open")
                                            }
                                            TextButton(onClick = onCancelGithubDeviceFlow) { Text("Cancel") }
                                        }
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = githubClientIdDraft,
                                    onValueChange = { githubClientIdDraft = it },
                                    label = { Text("GitHub OAuth Client ID") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { onStartGithubDeviceFlow(githubClientIdDraft) },
                                    enabled = isOnline && githubClientIdDraft.isNotBlank(),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Start Device Code Login")
                                }
                                if (!githubDeviceStatus.isNullOrBlank()) {
                                    Text(
                                        text = githubDeviceStatus,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = githubPatDraft,
                            onValueChange = { githubPatDraft = it },
                            label = { Text("Paste GitHub Token (repo, workflow, codespace)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("codespaces_token_input")
                        )
                        Button(
                            onClick = {
                                onSaveGithubToken(githubPatDraft)
                                githubPatDraft = ""
                            },
                            enabled = githubPatDraft.isNotBlank(),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("codespaces_connect_btn")
                        ) {
                            Icon(Icons.Outlined.Key, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Encrypt & Connect Codespaces")
                        }
                    } else {
                        // Private aio-workspace repository & sealed-box secret sync controls
                        val repoStatus = remoteComputeState.workspaceRepo
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (repoStatus.bootstrapped) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Lock,
                                            contentDescription = "Private repository",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = repoStatus.repoFullName.ifBlank { "Private aio-workspace Repo" },
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = if (repoStatus.bootstrapped) "PRIVATE · READY" else "PRIVATE",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 9.5.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = repoStatus.statusDetail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = onInitializeWorkspaceRepo,
                                        enabled = isOnline && !remoteComputeState.isBusy,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("compute_init_workspace_repo_btn")
                                    ) {
                                        Icon(Icons.Outlined.CloudUpload, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (repoStatus.bootstrapped) "Sync Templates" else "Init Private Repo",
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onCreateWorkspaceCodespace,
                                        enabled = isOnline && !remoteComputeState.isBusy,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("compute_create_codespace_btn")
                                    ) {
                                        Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Launch Codespace", maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        onClick = onSyncSecretsToGithub,
                                        enabled = isOnline && !remoteComputeState.isBusy,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("compute_sync_secrets_btn")
                                    ) {
                                        Icon(Icons.Outlined.Shield, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Sync Encrypted Keys", maxLines = 1, softWrap = false)
                                    }
                                    if (repoStatus.htmlUrl.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { openExternalUrl(context, repoStatus.htmlUrl) },
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("compute_open_repo_btn")
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Open Repo", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                if (repoStatus.syncedSecretNames.isNotEmpty()) {
                                    val secretOkColor = if (LocalAioVisualTokens.current.isDark) EditorialGreenDark else EditorialGreenLight
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        repoStatus.syncedSecretNames.forEach { secretName ->
                                            Surface(
                                                color = secretOkColor.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = secretName,
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 9.5.sp,
                                                    color = secretOkColor,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        remoteComputeState.codespaces.forEach { cs ->
                            val isActive = cs.state.equals("Available", ignoreCase = true)
                            val isBooting = cs.state.contains("start", ignoreCase = true) ||
                                cs.state.contains("rebuild", ignoreCase = true) ||
                                cs.state.contains("provision", ignoreCase = true)
                            val activeGreen = if (LocalAioVisualTokens.current.isDark) EditorialGreenDark else EditorialGreenLight
                            val badgeColor = when {
                                isActive -> activeGreen
                                isBooting -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(cs.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = listOf(cs.repository, cs.branch, cs.machineName).filter { it.isNotBlank() }.joinToString(" · "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            color = badgeColor.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(999.dp)
                                        ) {
                                            Text(
                                                text = cs.state,
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                color = badgeColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { onControlCodespace(cs.name, if (isActive || isBooting) "stop" else "start") },
                                            enabled = isOnline && !remoteComputeState.isBusy,
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isActive || isBooting) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isActive || isBooting) "Stop" else "Start", maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = { openExternalUrl(context, cs.webUrl) },
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Open", maxLines = 1, softWrap = false)
                                        }
                                        Spacer(Modifier.weight(1f))
                                        TextButton(
                                            onClick = { onControlCodespace(cs.name, "delete") },
                                            enabled = isOnline && !remoteComputeState.isBusy,
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Delete", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }

                        if (remoteComputeState.githubRepos.isNotEmpty()) {
                            Text(
                                text = "Connected Repositories (${remoteComputeState.githubRepos.size})",
                                style = MaterialTheme.typography.titleSmall
                            )
                            remoteComputeState.githubRepos.take(8).forEach { repo ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { openExternalUrl(context, repo.htmlUrl) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = repo.fullName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${if (repo.privateRepo) "Private" else "Public"} · ${repo.defaultBranch}" +
                                                    if (repo.updatedAt.isNotBlank()) " · Updated ${repo.updatedAt}" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                            contentDescription = "Open ${repo.fullName}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { openExternalUrl(context, RemoteComputeManager.GITHUB_CODESPACES_WEB_URL) },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Code, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Codespaces Web", maxLines = 1, softWrap = false)
                            }
                            TextButton(
                                onClick = onDisconnectGithub,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("codespaces_disconnect_btn")
                            ) {
                                Text("Disconnect", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (remoteComputeState.offloadedTasks.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cloud Reasoning & Build Tasks (${remoteComputeState.offloadedTasks.size})",
                                style = MaterialTheme.typography.titleSmall
                            )
                            TextButton(
                                onClick = onRefreshOffloadTasks,
                                enabled = isOnline,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("compute_refresh_offload_btn")
                            ) {
                                Text("Sync Status", maxLines = 1, softWrap = false)
                            }
                        }
                        remoteComputeState.offloadedTasks.take(5).forEach { task ->
                            OffloadedTaskCard(
                                task = task,
                                onOpenCreation = onOpenOffloadedCreation,
                                onOpenRepoOrRun = { url -> openExternalUrl(context, url) },
                                onRefreshNow = { onRefreshOffloadTasks() }
                            )
                        }
                    }
                }
            }

            // Google Colab, AI Studio Labs & Remote Bridge Ping
            Surface(
                color = tokens.glassSurfaceElevated,
                border = BorderStroke(1.dp, tokens.glassBorderTop),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Google Colab & Compute Bridge",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        Surface(
                            color = if (remoteComputeState.bridgeHealth.reachable) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = remoteComputeState.bridgeHealth.statusLabel,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = if (remoteComputeState.bridgeHealth.reachable) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = remoteComputeState.bridgeHealth.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { openExternalUrl(context, RemoteComputeManager.GOOGLE_COLAB_NEW_URL) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("open_google_colab_btn")
                        ) {
                            Icon(Icons.Outlined.Psychology, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Colab Notebook")
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(RemoteComputeManager.COLAB_BRIDGE_SNIPPET))
                                Toast.makeText(
                                    context,
                                    "Copied Colab FastAPI + cloudflared cell! Paste & run in Colab.",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("copy_colab_bridge_btn")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Colab Bridge Cell")
                        }
                        OutlinedButton(
                            onClick = { openExternalUrl(context, RemoteComputeManager.GOOGLE_AI_STUDIO_URL) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("open_ai_studio_labs_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("AI Studio Labs")
                        }
                    }
                    OutlinedTextField(
                        value = bridgeUrlDraft,
                        onValueChange = { bridgeUrlDraft = it },
                        label = { Text("Colab Tunnel or Companion Runner URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("remote_bridge_url_input")
                    )
                    Button(
                        onClick = { onPingRemoteBridge(bridgeUrlDraft) },
                        enabled = !remoteComputeState.isBusy,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("remote_bridge_ping_btn")
                    ) {
                        Text("Save & Test Bridge Ping")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GoogleAccountEcosystemSheet(
    currentUser: FirebaseUser?,
    preferences: AppPreferences,
    isOnline: Boolean,
    workspaceSnapshot: WorkspaceAuthSnapshot,
    onRequestWorkspaceConsent: () -> Unit,
    onBackupWorkspacesToDrive: () -> Unit,
    onOpenComputeTab: () -> Unit,
    onSignOutClearCache: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    var authError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        SyncSheetSystemBars(isDark = LocalAioVisualTokens.current.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Google Ecosystem & Compute", style = MaterialTheme.typography.titleLarge, fontFamily = SpaceGroteskFamily)
                    Text(
                        text = currentUser?.email ?: preferences.cachedGoogleEmail.ifBlank { "Sign in to unlock Drive, Calendar & Gmail" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close account sheet")
                }
            }

            if (currentUser != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GoogleAccountObsidianAvatar(currentUser = currentUser, preferences = preferences, size = 48.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(currentUser.displayName ?: "Google User", style = MaterialTheme.typography.titleMedium)
                            Text(currentUser.email ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(
                            onClick = {
                                signOutGoogle(credentialManager, scope, context = context) {
                                    onSignOutClearCache()
                                    onDismiss()
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sign Out")
                        }
                    }
                }
            } else {
                Button(
                    onClick = {
                        if (!isOnline) {
                            authError = "Internet connection required to sign in."
                            return@Button
                        }
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onAuthSuccess = {
                                authError = null
                                onRequestWorkspaceConsent()
                            },
                            onAuthError = { authError = it }
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Login, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sign In with Google Account")
                }
            }

            authError?.let { ErrorBanner(message = it, onDismiss = { authError = null }) }

            if (!isOnline) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Offline mode — cached profile active; cloud actions resume when online.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (currentUser != null && !workspaceSnapshot.hasWorkspaceConsent) {
                    Button(
                        onClick = onRequestWorkspaceConsent,
                        enabled = isOnline,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Grant Drive, Calendar & Gmail")
                    }
                }
                if (currentUser != null) {
                    OutlinedButton(
                        onClick = onBackupWorkspacesToDrive,
                        enabled = isOnline,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Back up to Drive")
                    }
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenComputeTab()
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Open Remote Compute Hub")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

internal fun shareWorkspaceJsonBackup(
    context: Context,
    jsonPayload: String,
    onError: (String) -> Unit
) {
    runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val outFile = File(dir, "aio-workspaces-$stamp.json")
        outFile.writeText(jsonPayload, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "AIO Mobile Workspace Backup")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Workspace Backup"))
    }.onFailure { err ->
        onError("Share backup failed: ${err.localizedMessage ?: "error"}")
    }
}

internal fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Unable to open browser link.", Toast.LENGTH_SHORT).show()
    }
}
