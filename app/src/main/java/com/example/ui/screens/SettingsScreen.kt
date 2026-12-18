package com.example.ui.screens

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.credentials.CredentialManager
import com.example.ai.CatalogModel
import com.example.ai.ProviderId
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.core.security.WorkspaceAuthSnapshot
import com.example.core.security.signOutGoogle
import com.example.data.local.AppPreferences
import com.example.data.local.FileCacheEntity
import com.example.data.local.PatchRecordEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.local.VoiceInputEngine
import com.example.data.local.VoiceNaturalnessMode
import com.example.data.local.WorkspaceEntity
import com.example.engine.GithubDeviceCodePrompt
import com.example.engine.NaturalVoiceOption
import com.example.engine.OffloadedTaskState
import com.example.engine.RemoteComputeState
import com.example.gemini.android.DiagnosticsMetrics
import com.example.gemini.android.WebAccountRecord
import com.example.gemini.protocol.GeminiConnectionMode
import com.example.gemini.protocol.MediaDeliveryPreference
import com.example.gemini.protocol.RateLimitSwitchPolicy
import com.example.gemini.protocol.WebAccountState
import com.example.ui.components.AioBadgeTone
import com.example.ui.components.AioConfirmDialog
import com.example.ui.components.AioGroupDivider
import com.example.ui.components.AioPrimaryButton
import com.example.ui.components.AioSecondaryButton
import com.example.ui.components.AioSegmentedRow
import com.example.ui.components.AioSettingsGroup
import com.example.ui.components.AioSettingsRow
import com.example.ui.components.AioSettingsToggleRow
import com.example.ui.components.AioSpacing
import com.example.ui.components.AioStatusBadge
import com.example.ui.components.MarkdownRenderingTestPage
import com.example.ui.components.ModelPickerBottomSheet
import com.example.ui.components.ProjectMemorySheet
import com.example.ui.theme.IconCostume
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.WallpaperThemeExtractor
import com.example.viewmodel.SyncStatusUi
import com.google.firebase.auth.FirebaseUser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    keyStatuses: List<KeySourceStatus>,
    currentUser: FirebaseUser?,
    syncStatus: SyncStatusUi,
    isOnline: Boolean = true,
    workspaceSnapshot: WorkspaceAuthSnapshot = WorkspaceAuthSnapshot(),
    workspaceActionMessage: String? = null,
    remoteComputeState: RemoteComputeState = RemoteComputeState(),
    voiceLabel: String = "Device Neural",
    availableVoices: List<NaturalVoiceOption> = emptyList(),
    canDrawSystemOverlay: Boolean = false,
    onSetTheme: (ThemePreference) -> Unit,
    onSetThemeProfile: (ThemeProfile) -> Unit,
    onSetIconCostume: (IconCostume) -> Unit = {},
    onSetDynamicColor: (Boolean) -> Unit,
    onSetUseGoogleAvatarAccent: (Boolean) -> Unit = {},
    onSetCustomWallpaperColors: (Long, Long) -> Unit = { _, _ -> },
    onSetUnstarredRetentionDays: (Int) -> Unit = {},
    onCleanUnstarredNow: () -> Unit = {},
    canUndoCleanup: Boolean = false,
    onUndoCleanup: () -> Unit = {},
    onSetShowUnstarredDrafts: (Boolean) -> Unit = {},
    lastCleanupNotice: String? = null,
    onDismissCleanupNotice: () -> Unit = {},
    onSetExtendedVisuals: (Boolean) -> Unit = {},
    onOpenProviderSetup: (ProviderId) -> Unit = {},
    onSetPaidApproval: (Boolean) -> Unit,
    onSaveApiKey: (SecretProviderKey, String) -> Unit,
    onClearApiKey: (SecretProviderKey) -> Unit,
    onTriggerCloudSync: () -> Unit,
    onClearWorkspaceActionMessage: () -> Unit = {},
    onRequestWorkspaceConsent: (String?) -> Unit = {},
    onBackupWorkspacesToDrive: () -> Unit = {},
    onExportWorkspacesJson: () -> String = { "{}" },
    onImportWorkspacesJson: (String) -> Result<String> = { Result.failure(IllegalStateException("Unavailable")) },
    onWorkspaceActionFeedback: (String) -> Unit = {},
    onSignOutClearCache: () -> Unit = {},
    onSaveGithubToken: (String) -> Unit = {},
    onDisconnectGithub: () -> Unit = {},
    onControlCodespace: (String, String) -> Unit = { _, _ -> },
    onInitializeWorkspaceRepo: () -> Unit = {},
    onCreateWorkspaceCodespace: () -> Unit = {},
    onSyncSecretsToGithub: () -> Unit = {},
    onRefreshOffloadTasks: () -> Unit = {},
    onOpenOffloadedCreation: (OffloadedTaskState) -> Unit = {},
    onPingRemoteBridge: (String) -> Unit = {},
    onRefreshRemoteCompute: () -> Unit = {},
    onSetVoiceMode: (VoiceNaturalnessMode) -> Unit = {},
    onSetGeminiVoice: (String) -> Unit = {},
    onSetVoiceInputEngine: (VoiceInputEngine) -> Unit = {},
    onSelectDeviceVoice: (String) -> Unit = {},
    onSetVoiceTuning: (Float, Float) -> Unit = { _, _ -> },
    onAuditionVoice: () -> Unit = {},
    voiceTestStatus: String? = null,
    onSetSystemOverlayEnabled: (Boolean) -> Unit = {},
    onOpenOverlayPermission: () -> Unit = {},
    onLoadDeviceVoices: () -> Unit = {},
    onReplayIntro: () -> Unit = {},
    selectedModelId: String = "gemini-4-hydrogen",
    selectedProviderId: ProviderId = ProviderId.GEMINI,
    catalog: List<CatalogModel> = emptyList(),
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI, ProviderId.POLLINATIONS),
    onSelectModel: (CatalogModel) -> Unit = {},
    workspaces: List<WorkspaceEntity> = emptyList(),
    onSelectWorkspace: (String) -> Unit = {},
    onCreateWorkspace: (name: String, systemInstructions: String) -> Unit = { _, _ -> },
    onDeleteWorkspace: (String) -> Unit = {},
    onSetDeveloperMode: (Boolean) -> Unit = {},
    onSetAutoApproveActions: (Boolean) -> Unit = {},
    githubDevicePrompt: GithubDeviceCodePrompt? = null,
    githubDeviceStatus: String? = null,
    onStartGithubDeviceFlow: (String) -> Unit = {},
    onCancelGithubDeviceFlow: () -> Unit = {},
    onOpenAccountPage: () -> Unit = {},
    projectConstitutionText: String = "",
    projectMemories: List<ProjectMemoryEntity> = emptyList(),
    projectCachedFiles: List<FileCacheEntity> = emptyList(),
    projectPatches: List<PatchRecordEntity> = emptyList(),
    onOpenProjectMemory: () -> Unit = {},
    onSaveProjectConstitution: (String) -> Unit = {},
    onResetProjectConstitution: () -> Unit = {},
    onDeleteProjectMemory: (ProjectMemoryEntity) -> Unit = {},
    onConsolidateProjectMemory: () -> Unit = {},
    onClearProjectMemory: () -> Unit = {},
    onOpenDuskWorkspace: () -> Unit = {},
    webAccounts: List<WebAccountRecord> = emptyList(),
    activeWebAccount: WebAccountRecord? = null,
    mediaCacheUsedBytes: Long = 0L,
    mediaSavedUsedBytes: Long = 0L,
    diagnosticsMetrics: DiagnosticsMetrics = DiagnosticsMetrics(),
    diagnosticsEvents: List<String> = emptyList(),
    rawFrameSamples: List<String> = emptyList(),
    rawFrameCaptureEnabled: Boolean = false,
    crashReportText: String = "",
    isWebSessionSafeMode: Boolean = false,
    onSetGeminiConnectionMode: (GeminiConnectionMode) -> Unit = {},
    onSelectWebAccount: (String) -> Unit = {},
    onSaveWebAccountCookies: (existingId: String?, label: String, cookieHeader: String) -> Unit = { _, _, _ -> },
    onRenameWebAccount: (accountId: String, newLabel: String) -> Unit = { _, _ -> },
    onTestWebAccount: (accountId: String) -> Unit = {},
    onDisconnectWebAccount: (accountId: String) -> Unit = {},
    onRemoveWebAccount: (accountId: String) -> Unit = {},
    onSetRateLimitPolicy: (RateLimitSwitchPolicy) -> Unit = {},
    onSetMediaDelivery: (MediaDeliveryPreference) -> Unit = {},
    onSetMediaCacheCapMb: (Int) -> Unit = {},
    onClearMediaCache: () -> Unit = {},
    onSetPollinationsFallback: (Boolean) -> Unit = {},
    onToggleRawFrames: (Boolean) -> Unit = {},
    onBuildCopyableDiagnostics: () -> String = { crashReportText },
    onClearDiagnostics: () -> Unit = {},
    onClearCrashSafeMode: () -> Unit = {},
    onRefreshWebVault: () -> Unit = {},
    onSetLeftHandedCallTray: (Boolean) -> Unit = {},
    onSetReducedMotion: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    var subRoute by rememberSaveable { mutableStateOf(SettingsSubRoute.MAIN) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showWorkspacesDialog by remember { mutableStateOf(false) }
    var showProjectMemorySheet by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }

    val wallpaperPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxDim / sample > 512) sample *= 2
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                }
                if (bmp != null) {
                    val seed = WallpaperThemeExtractor.extractSeedColorsFromBitmap(bmp)
                    bmp.recycle()
                    onSetCustomWallpaperColors(seed.first, seed.second)
                    onSetDynamicColor(true)
                    Toast.makeText(context, "Applied palette from photo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        onLoadDeviceVoices()
    }

    val activeWorkspace = remember(workspaces, preferences.activeWorkspaceId) {
        workspaces.firstOrNull { it.id == preferences.activeWorkspaceId } ?: workspaces.firstOrNull()
    }

    when (subRoute) {
        SettingsSubRoute.GEMINI_CONNECTION -> {
            GeminiConnectionSubScreen(
                preferences = preferences,
                webAccounts = webAccounts,
                activeWebAccount = activeWebAccount,
                mediaCacheUsedBytes = mediaCacheUsedBytes,
                mediaSavedUsedBytes = mediaSavedUsedBytes,
                onBack = { subRoute = SettingsSubRoute.MAIN },
                onSetConnectionMode = onSetGeminiConnectionMode,
                onSelectWebAccount = onSelectWebAccount,
                onSaveWebAccountCookies = onSaveWebAccountCookies,
                onRenameWebAccount = onRenameWebAccount,
                onTestWebAccount = onTestWebAccount,
                onDisconnectWebAccount = onDisconnectWebAccount,
                onRemoveWebAccount = onRemoveWebAccount,
                onSetRateLimitPolicy = onSetRateLimitPolicy,
                onSetMediaDelivery = onSetMediaDelivery,
                onSetMediaCacheCapMb = onSetMediaCacheCapMb,
                onClearMediaCache = onClearMediaCache,
                onOpenModelsKeys = { subRoute = SettingsSubRoute.MODELS_KEYS },
                onOpenGoogleSignIn = onOpenAccountPage,
                onOpenDiagnostics = { subRoute = SettingsSubRoute.DIAGNOSTICS },
                onRefreshVault = onRefreshWebVault
            )
            return
        }
        SettingsSubRoute.CONNECTED_SERVICES -> {
            ConnectedServicesSubScreen(
                currentUser = currentUser,
                isOnline = isOnline,
                workspaceSnapshot = workspaceSnapshot,
                remoteComputeState = remoteComputeState,
                onBack = { subRoute = SettingsSubRoute.MAIN },
                onRequestWorkspaceConsent = onRequestWorkspaceConsent,
                onOpenComputeBridge = { subRoute = SettingsSubRoute.COMPUTE_BRIDGE },
                onOpenAccountPage = onOpenAccountPage
            )
            return
        }
        SettingsSubRoute.BACKUP_SYNC -> {
            BackupSyncSubScreen(
                currentUser = currentUser,
                isOnline = isOnline,
                syncStatus = syncStatus,
                onBack = { subRoute = SettingsSubRoute.MAIN },
                onTriggerCloudSync = onTriggerCloudSync,
                onBackupWorkspacesToDrive = onBackupWorkspacesToDrive,
                onExportWorkspacesJson = onExportWorkspacesJson,
                onImportWorkspacesJson = onImportWorkspacesJson,
                onWorkspaceActionFeedback = onWorkspaceActionFeedback
            )
            return
        }
        SettingsSubRoute.VOICE -> {
            VoiceSettingsSubScreen(
                preferences = preferences,
                keyStatuses = keyStatuses,
                voiceLabel = voiceLabel,
                availableVoices = availableVoices,
                canDrawSystemOverlay = canDrawSystemOverlay,
                voiceTestStatus = voiceTestStatus,
                onBack = { subRoute = SettingsSubRoute.MAIN },
                onSetVoiceMode = onSetVoiceMode,
                onSetGeminiVoice = onSetGeminiVoice,
                onSetVoiceInputEngine = onSetVoiceInputEngine,
                onSelectDeviceVoice = onSelectDeviceVoice,
                onSetVoiceTuning = onSetVoiceTuning,
                onAuditionVoice = onAuditionVoice,
                onSetSystemOverlayEnabled = onSetSystemOverlayEnabled,
                onOpenOverlayPermission = onOpenOverlayPermission,
                onSetLeftHandedCallTray = onSetLeftHandedCallTray,
                onSetReducedMotion = onSetReducedMotion
            )
            return
        }
        SettingsSubRoute.DUSK_STORAGE -> {
            DuskStorageSubScreen(
                preferences = preferences,
                canUndoCleanup = canUndoCleanup,
                lastCleanupNotice = lastCleanupNotice,
                onBack = { subRoute = SettingsSubRoute.MAIN },
                onOpenDuskWorkspace = onOpenDuskWorkspace,
                onSetUnstarredRetentionDays = onSetUnstarredRetentionDays,
                onSetShowUnstarredDrafts = onSetShowUnstarredDrafts,
                onCleanUnstarredNow = onCleanUnstarredNow,
                onUndoCleanup = onUndoCleanup,
                onDismissCleanupNotice = onDismissCleanupNotice
            )
            return
        }
        SettingsSubRoute.COLOURS_ICON -> {
            ColoursIconSubScreen(
                preferences = preferences,
                onBack = { subRoute = SettingsSubRoute.MAIN },
                onSetThemeProfile = onSetThemeProfile,
                onSetIconCostume = onSetIconCostume,
                onSetExtendedVisuals = onSetExtendedVisuals,
                onSetDynamicColor = onSetDynamicColor,
                onSetUseGoogleAvatarAccent = onSetUseGoogleAvatarAccent,
                onPickThemePhoto = {
                    wallpaperPhotoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onResetThemePhoto = {
                    onSetCustomWallpaperColors(0L, 0L)
                    Toast.makeText(context, "Restored wallpaper colours", Toast.LENGTH_SHORT).show()
                },
                onReplayIntro = onReplayIntro
            )
            return
        }
        SettingsSubRoute.MODELS_KEYS -> {
            ModelsKeysSubScreen(
                preferences = preferences,
                keyStatuses = keyStatuses,
                selectedModelId = selectedModelId,
                selectedProviderId = selectedProviderId,
                onBack = { subRoute = SettingsSubRoute.MAIN },
                onOpenModelPicker = { showModelPicker = true },
                onOpenProviderSetup = onOpenProviderSetup,
                onSaveApiKey = onSaveApiKey,
                onClearApiKey = onClearApiKey,
                onSetPaidApproval = onSetPaidApproval,
                onSetPollinationsFallback = onSetPollinationsFallback
            )
            // Keep dialogs below active for ModelPickerBottomSheet
        }
        SettingsSubRoute.DIAGNOSTICS -> {
            DiagnosticsSubScreen(
                metrics = diagnosticsMetrics,
                recentEvents = diagnosticsEvents,
                rawFrameSamples = rawFrameSamples,
                rawFrameCaptureEnabled = rawFrameCaptureEnabled,
                crashReportText = crashReportText,
                onBack = { subRoute = SettingsSubRoute.MAIN },
                onToggleRawFrames = onToggleRawFrames,
                onBuildCopyableReport = onBuildCopyableDiagnostics,
                onClearDiagnostics = onClearDiagnostics,
                onOpenRenderTestPage = { subRoute = SettingsSubRoute.RENDER_TEST_PAGE }
            )
            return
        }
        SettingsSubRoute.APP_SIGNING -> {
            AppSigningSubScreen(onBack = { subRoute = SettingsSubRoute.MAIN })
            return
        }
        SettingsSubRoute.COMPUTE_BRIDGE -> {
            ComputeBridgeSubScreen(
                preferences = preferences,
                isOnline = isOnline,
                remoteComputeState = remoteComputeState,
                actionMessage = workspaceActionMessage,
                githubDevicePrompt = githubDevicePrompt,
                githubDeviceStatus = githubDeviceStatus,
                onBack = { subRoute = SettingsSubRoute.MAIN },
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
                onStartGithubDeviceFlow = onStartGithubDeviceFlow,
                onCancelGithubDeviceFlow = onCancelGithubDeviceFlow
            )
            return
        }
        SettingsSubRoute.RENDER_TEST_PAGE -> {
            MarkdownRenderingTestPage(onBack = { subRoute = SettingsSubRoute.DIAGNOSTICS })
            return
        }
        SettingsSubRoute.MAIN -> {}
    }

    if (subRoute == SettingsSubRoute.MAIN) {
        val accountEmail = currentUser?.email?.takeIf { it.isNotBlank() }
            ?: preferences.cachedGoogleEmail.takeIf { it.isNotBlank() }
            ?: "Not signed in"
        val accountBadge = when {
            !isOnline -> "Offline" to AioBadgeTone.WARNING
            currentUser != null -> "Synced" to AioBadgeTone.POSITIVE
            else -> "Local" to AioBadgeTone.NEUTRAL
        }

        val geminiSummary = when (preferences.geminiConnectionMode) {
            GeminiConnectionMode.WEB_SESSION -> formatWebAccountStatusText(activeWebAccount)
            GeminiConnectionMode.GEMINI_API -> "Official API key"
            GeminiConnectionMode.GOOGLE_ACCOUNT -> "Google account"
        }
        val (geminiBadge, geminiBadgeTone) = when (preferences.geminiConnectionMode) {
            GeminiConnectionMode.WEB_SESSION -> {
                val pct = activeWebAccount?.usageSnapshot?.currentPercent
                val label = if (pct != null) "Web · $pct%" else if (activeWebAccount == null) "Not set up" else "Web"
                val tone = when (activeWebAccount?.state) {
                    WebAccountState.ACTIVE -> AioBadgeTone.POSITIVE
                    WebAccountState.LIMITED -> AioBadgeTone.WARNING
                    WebAccountState.EXPIRED, WebAccountState.NEEDS_REAUTH -> AioBadgeTone.DANGER
                    else -> AioBadgeTone.NEUTRAL
                }
                label to tone
            }
            else -> preferences.geminiConnectionMode.label to AioBadgeTone.NEUTRAL
        }

        val themeOptions = listOf(
            ThemePreference.LIGHT to "Light",
            ThemePreference.DARK to "Dark",
            ThemePreference.SYSTEM to "System"
        )
        val selectedThemeIdx = themeOptions.indexOfFirst { it.first == preferences.themePreference }.coerceAtLeast(2)

        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.statusBars)
                .testTag("settings_screen")
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(horizontal = AioSpacing.lg, vertical = AioSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(AioSpacing.lg)
            ) {
                item(key = "settings_header_account") {
                    Column(verticalArrangement = Arrangement.spacedBy(AioSpacing.md)) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 24.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenAccountPage() }
                                .testTag("settings_top_account_row")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(AioSpacing.lg),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AioSpacing.md)
                            ) {
                                GoogleAccountObsidianAvatar(
                                    currentUser = currentUser,
                                    preferences = preferences,
                                    size = 42.dp
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "AIO Account",
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = accountEmail,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                AioStatusBadge(
                                    text = accountBadge.first,
                                    tone = accountBadge.second
                                )
                            }
                        }
                    }
                }

                if (isWebSessionSafeMode) {
                    item(key = "settings_safe_mode_banner") {
                        AioSettingsGroup(title = "Safe mode active") {
                            Column(
                                modifier = Modifier.padding(AioSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(AioSpacing.sm)
                            ) {
                                Text(
                                    text = "AIO paused automatic web-session startup after repeated crashes.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(AioSpacing.sm)) {
                                    AioPrimaryButton(
                                        text = "Copy crash report",
                                        onClick = {
                                            clipboard.setText(AnnotatedString(onBuildCopyableDiagnostics()))
                                            Toast.makeText(context, "Copied crash report", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.testTag("safe_mode_copy_crash_btn")
                                    )
                                    AioSecondaryButton(
                                        text = "Resume normal",
                                        onClick = onClearCrashSafeMode,
                                        modifier = Modifier.testTag("safe_mode_clear_btn")
                                    )
                                }
                            }
                        }
                    }
                }

                // Group 1: Account
                item(key = "group_account") {
                    AioSettingsGroup(title = "Account") {
                        AioSettingsRow(
                            title = "Sign-in and profile",
                            subtitle = accountEmail,
                            icon = Icons.Outlined.PersonOutline,
                            onClick = onOpenAccountPage,
                            testTag = "settings_account_connections_card"
                        )
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Gemini connection",
                            subtitle = geminiSummary,
                            badgeText = geminiBadge,
                            badgeTone = geminiBadgeTone,
                            icon = Icons.Outlined.AutoAwesome,
                            onClick = { subRoute = SettingsSubRoute.GEMINI_CONNECTION },
                            testTag = "settings_gemini_connection_row"
                        )
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Connected services",
                            subtitle = "Google services, GitHub Codespaces, Colab",
                            icon = Icons.Outlined.Hub,
                            onClick = { subRoute = SettingsSubRoute.CONNECTED_SERVICES },
                            testTag = "settings_connected_services_row"
                        )
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Backup and sync",
                            subtitle = when (syncStatus) {
                                is SyncStatusUi.Success -> "Synced"
                                is SyncStatusUi.Error -> "Sync issue"
                                else -> "Drive, local JSON backup & Firestore"
                            },
                            icon = Icons.Outlined.Backup,
                            onClick = { subRoute = SettingsSubRoute.BACKUP_SYNC },
                            testTag = "settings_backup_sync_row"
                        )
                    }
                }

                // Group 2: AI
                item(key = "group_ai") {
                    AioSettingsGroup(title = "AI") {
                        AioSettingsRow(
                            title = "Default model",
                            value = selectedModelId,
                            icon = Icons.Outlined.Psychology,
                            onClick = { showModelPicker = true },
                            testTag = "settings_default_model_row"
                        )
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Voice",
                            value = voiceLabel,
                            icon = Icons.Outlined.GraphicEq,
                            onClick = { subRoute = SettingsSubRoute.VOICE },
                            testTag = "settings_voice_row"
                        )
                        AioGroupDivider()
                        AioSettingsToggleRow(
                            title = "Auto-approve actions",
                            subtitle = "Run edits and checks without asking each time",
                            icon = Icons.Outlined.CheckCircle,
                            checked = preferences.autoApproveActions,
                            onCheckedChange = onSetAutoApproveActions,
                            switchTestTag = "settings_auto_approve_switch"
                        )
                    }
                }

                // Group 3: Workspace
                item(key = "group_workspace") {
                    AioSettingsGroup(title = "Workspace") {
                        AioSettingsRow(
                            title = "Active project",
                            value = activeWorkspace?.name ?: "Default",
                            icon = Icons.Outlined.FolderOpen,
                            onClick = { showWorkspacesDialog = true },
                            testTag = "settings_workspace_manage_btn"
                        )
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Files and terminal",
                            subtitle = "Dusk workspace and storage cleanup",
                            icon = Icons.Outlined.Terminal,
                            onClick = { subRoute = SettingsSubRoute.DUSK_STORAGE },
                            testTag = "settings_files_terminal_row"
                        )
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Project memory and patch log",
                            subtitle = "${projectMemories.size} memories · ${projectPatches.size} diffs",
                            icon = Icons.Outlined.History,
                            onClick = {
                                onOpenProjectMemory()
                                showProjectMemorySheet = true
                            },
                            testTag = "settings_open_project_memory_btn"
                        )
                    }
                }

                // Group 4: Appearance
                item(key = "group_appearance") {
                    AioSettingsGroup(title = "Appearance") {
                        Column(
                            modifier = Modifier.padding(AioSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(AioSpacing.sm)
                        ) {
                            Text(
                                text = "Theme",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                            AioSegmentedRow(
                                options = themeOptions.map { it.second },
                                selectedIndex = selectedThemeIdx,
                                onSelect = { idx -> onSetTheme(themeOptions[idx].first) },
                                testTagPrefix = "theme_chip"
                            )
                        }
                        AioGroupDivider()
                        AioSettingsRow(
                            title = "Colours and icon",
                            subtitle = preferences.themeProfile.label,
                            icon = Icons.Outlined.Palette,
                            onClick = { subRoute = SettingsSubRoute.COLOURS_ICON },
                            testTag = "settings_colours_icon_row"
                        )
                    }
                }

                // Group 5: Advanced
                item(key = "group_advanced") {
                    AioSettingsGroup(title = "Advanced") {
                        AioSettingsToggleRow(
                            title = "Developer mode",
                            subtitle = "Unlock API keys, diagnostics, signing info, and bridges",
                            icon = Icons.Outlined.Code,
                            checked = preferences.developerMode,
                            onCheckedChange = onSetDeveloperMode,
                            switchTestTag = "settings_developer_mode_switch"
                        )
                        if (preferences.developerMode) {
                            AioGroupDivider()
                            AioSettingsRow(
                                title = "Models and keys",
                                icon = Icons.Outlined.Key,
                                onClick = { subRoute = SettingsSubRoute.MODELS_KEYS },
                                testTag = "settings_models_keys_row"
                            )
                            AioGroupDivider()
                            AioSettingsRow(
                                title = "Diagnostics",
                                subtitle = "Metrics, raw frames, and rendering test page",
                                icon = Icons.Outlined.BugReport,
                                onClick = { subRoute = SettingsSubRoute.DIAGNOSTICS },
                                testTag = "settings_diagnostics_row"
                            )
                            AioGroupDivider()
                            AioSettingsRow(
                                title = "App signing",
                                icon = Icons.Outlined.VerifiedUser,
                                onClick = { subRoute = SettingsSubRoute.APP_SIGNING },
                                testTag = "settings_app_signing_row"
                            )
                            AioGroupDivider()
                            AioSettingsRow(
                                title = "Compute bridge",
                                subtitle = remoteComputeState.bridgeHealth.statusLabel,
                                icon = Icons.Outlined.CloudSync,
                                onClick = { subRoute = SettingsSubRoute.COMPUTE_BRIDGE },
                                testTag = "settings_compute_bridge_row"
                            )
                        }
                    }
                }

                // Bottom quiet danger row
                if (currentUser != null) {
                    item(key = "settings_bottom_signout") {
                        AioSettingsGroup {
                            AioSettingsRow(
                                title = "Sign out",
                                icon = Icons.AutoMirrored.Outlined.Logout,
                                destructive = true,
                                showChevron = false,
                                onClick = { confirmSignOut = true },
                                testTag = "settings_sign_out_row"
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmSignOut) {
        AioConfirmDialog(
            title = "Sign out of Google account?",
            message = "Your local web-session vault and projects stay on this device.",
            confirmLabel = "Sign out",
            destructive = true,
            onConfirm = {
                confirmSignOut = false
                signOutGoogle(credentialManager, scope, context = context) {
                    onSignOutClearCache()
                }
            },
            onDismiss = { confirmSignOut = false }
        )
    }

    if (showModelPicker) {
        ModelPickerBottomSheet(
            catalog = catalog,
            selectedModelId = selectedModelId,
            selectedProviderId = selectedProviderId,
            connectedProviderIds = connectedProviderIds,
            onSelectModel = onSelectModel,
            onDismiss = { showModelPicker = false }
        )
    }

    if (showWorkspacesDialog) {
        var newProjectName by remember { mutableStateOf("") }
        var newProjectPrompt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showWorkspacesDialog = false },
            title = { Text("Projects", fontFamily = SpaceGroteskFamily) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    workspaces.forEach { ws ->
                        val isActive = ws.id == preferences.activeWorkspaceId
                        Surface(
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (isActive) 1.3.dp else 1.dp,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectWorkspace(ws.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ws.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ws.systemInstructions.isNotBlank()) {
                                        Text(
                                            text = ws.systemInstructions,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (workspaces.size > 1 && !isActive) {
                                    IconButton(
                                        onClick = { onDeleteWorkspace(ws.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteSweep,
                                            contentDescription = "Delete ${ws.name}",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else if (isActive) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = "Active project",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it },
                        label = { Text("New project name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newProjectPrompt,
                        onValueChange = { newProjectPrompt = it },
                        label = { Text("Instructions (optional)") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newProjectName.isNotBlank()) {
                            onCreateWorkspace(newProjectName.trim(), newProjectPrompt.trim())
                            newProjectName = ""
                            newProjectPrompt = ""
                        } else {
                            showWorkspacesDialog = false
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (newProjectName.isNotBlank()) "Create" else "Done")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showWorkspacesDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Close") }
            }
        )
    }

    if (showProjectMemorySheet) {
        val activeWorkspaceId = preferences.activeWorkspaceId.ifBlank { "ws_aio_dev" }
        ProjectMemorySheet(
            workspaceId = activeWorkspaceId,
            constitutionText = projectConstitutionText,
            memories = projectMemories,
            cachedFiles = projectCachedFiles,
            patches = projectPatches,
            isDark = LocalAioVisualTokens.current.isDark,
            onSaveConstitution = onSaveProjectConstitution,
            onResetConstitution = onResetProjectConstitution,
            onDeleteMemory = onDeleteProjectMemory,
            onConsolidateNow = onConsolidateProjectMemory,
            onClearAllMemory = onClearProjectMemory,
            onDismiss = { showProjectMemorySheet = false }
        )
    }
}
