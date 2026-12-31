package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.CatalogModel
import com.example.ai.ProviderId
import com.example.core.AioContainer
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.core.security.WorkspaceAuthSnapshot
import com.example.data.local.AppPreferences
import com.example.data.local.FileCacheEntity
import com.example.data.local.GeminiConnectionMode
import com.example.data.local.PatchRecordEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.local.VoiceInputEngine
import com.example.data.local.VoiceNaturalnessMode
import com.example.data.local.WorkspaceEntity
import com.example.engine.GithubDeviceCodePrompt
import com.example.engine.NaturalVoiceOption
import com.example.engine.OffloadedTaskState
import com.example.engine.RemoteComputeState
import com.example.gemini.protocol.WebAccountState
import com.example.ui.components.CalmBadgeTone
import com.example.ui.components.CalmRowDivider
import com.example.ui.components.CalmSettingsGroup
import com.example.ui.components.CalmSettingsRow
import com.example.ui.components.CalmStatusBadge
import com.example.ui.components.ModelPickerBottomSheet
import com.example.ui.components.ProjectMemorySheet
import com.example.ui.theme.EditorialSerifFamily
import com.example.ui.theme.IconCostume
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.ThemeProfile
import com.example.viewmodel.SyncStatusUi
import com.google.firebase.auth.FirebaseUser

/**
 * AIO v6 Calm Grouped Settings Screen (Spec v2 Sections 10.1 & 10.2).
 * Retires General / Voice / Models & Keys tabs in favor of one clean account row,
 * 5 calm grouped sections, progressive disclosure under Developer mode, and
 * dedicated sub-screens.
 */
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
    onLoadDeviceVoices: () -> Unit = {},
    onDeleteAccountAndData: suspend () -> Result<String> = { Result.failure(IllegalStateException("Unavailable")) },
    onReplayIntro: () -> Unit = {},
    selectedModelId: String = "gemini-4-hydrogen",
    selectedProviderId: ProviderId = ProviderId.GEMINI,
    catalog: List<CatalogModel> = emptyList(),
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI),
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContainer = remember(context) { AioContainer.getInstance(context) }
    val webAccounts by appContainer.webSessionVault.accounts.collectAsState()

    var subRoute by rememberSaveable { mutableStateOf(SettingsSubRoute.HOME) }
    var editingKey by remember { mutableStateOf<SecretProviderKey?>(null) }
    var keyDraft by remember { mutableStateOf("") }
    var showModelPicker by remember { mutableStateOf(false) }
    var showWorkspacesDialog by remember { mutableStateOf(false) }
    var showProjectMemorySheet by remember { mutableStateOf(false) }

    val activeWorkspace = remember(workspaces, preferences.activeWorkspaceId) {
        workspaces.firstOrNull { it.id == preferences.activeWorkspaceId } ?: workspaces.firstOrNull()
    }
    val selectedModelDisplay = remember(catalog, selectedModelId, selectedProviderId) {
        catalog.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }?.displayName
            ?: selectedModelId
    }
    val geminiConnectionBadge = remember(preferences.geminiConnectionMode, webAccounts, preferences.activeWebAccountId) {
        when (preferences.geminiConnectionMode) {
            GeminiConnectionMode.GEMINI_API -> "API"
            GeminiConnectionMode.GOOGLE_ACCOUNT -> "Firebase AI"
            GeminiConnectionMode.WEB_SESSION -> {
                val acct = webAccounts.firstOrNull { it.id == preferences.activeWebAccountId } ?: webAccounts.firstOrNull()
                when {
                    acct == null -> "Not set up"
                    acct.usageSnapshot.currentPercent != null -> "Web · ${acct.usageSnapshot.currentPercent}%"
                    acct.state == WebAccountState.ACTIVE -> "Web · Ready"
                    acct.state == WebAccountState.LIMITED -> "Limited"
                    else -> "Reconnect"
                }
            }
        }
    }
    val geminiConnectionTone = when {
        preferences.geminiConnectionMode != GeminiConnectionMode.WEB_SESSION -> CalmBadgeTone.NEUTRAL
        geminiConnectionBadge == "Reconnect" -> CalmBadgeTone.ERROR
        geminiConnectionBadge == "Limited" -> CalmBadgeTone.WARNING
        geminiConnectionBadge == "Not set up" -> CalmBadgeTone.NEUTRAL
        else -> CalmBadgeTone.ACCENT
    }

    LaunchedEffect(Unit) { onLoadDeviceVoices() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("settings_screen")
    ) {
        when (subRoute) {
            SettingsSubRoute.HOME -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Settings",
                        fontFamily = EditorialSerifFamily,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Normal),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!isOnline) {
                        CalmStatusBadge(text = "Offline", tone = CalmBadgeTone.ERROR)
                    }
                }
                CalmSettingsHomeList(
                    preferences = preferences,
                    currentUser = currentUser,
                    isOnline = isOnline,
                    selectedModelLabel = selectedModelDisplay,
                    activeWorkspaceName = activeWorkspace?.name ?: "Default",
                    geminiConnectionBadge = geminiConnectionBadge,
                    geminiConnectionTone = geminiConnectionTone,
                    onOpenRoute = { route ->
                        if (route == SettingsSubRoute.SIGN_IN) onOpenAccountPage()
                        else subRoute = route
                    },
                    onOpenModelPicker = { showModelPicker = true },
                    onOpenWorkspacePicker = { showWorkspacesDialog = true },
                    onOpenDuskWorkspace = onOpenDuskWorkspace,
                    onOpenProjectMemory = {
                        onOpenProjectMemory()
                        showProjectMemorySheet = true
                    },
                    onSetAutoApprove = onSetAutoApproveActions,
                    onSetTheme = onSetTheme,
                    onSetDeveloperMode = onSetDeveloperMode,
                    onSignOutConfirmed = onSignOutClearCache,
                    onDeleteAccountConfirmed = onDeleteAccountAndData,
                    modifier = Modifier
                        .weight(1f)
                        .align(Alignment.CenterHorizontally)
                )
            }

            SettingsSubRoute.SIGN_IN -> {
                LaunchedEffect(Unit) {
                    onOpenAccountPage()
                    subRoute = SettingsSubRoute.HOME
                }
            }

            SettingsSubRoute.GEMINI_CONNECTION -> {
                GeminiConnectionSubScreen(
                    preferences = preferences,
                    onBack = { subRoute = SettingsSubRoute.HOME },
                    onOpenModelsKeys = { subRoute = SettingsSubRoute.MODELS_KEYS },
                    onOpenDiagnostics = { subRoute = SettingsSubRoute.DIAGNOSTICS },
                    onOpenAccountSignIn = onOpenAccountPage
                )
            }

            SettingsSubRoute.CONNECTED_SERVICES -> {
                ConnectedServicesSubScreen(
                    workspaceSnapshot = workspaceSnapshot,
                    githubConnected = remoteComputeState.githubConnected,
                    onBack = { subRoute = SettingsSubRoute.HOME },
                    onRequestGoogleScopes = { onRequestWorkspaceConsent(null) },
                    onOpenComputeBridge = { subRoute = SettingsSubRoute.COMPUTE_BRIDGE }
                )
            }

            SettingsSubRoute.BACKUP_SYNC -> {
                BackupSyncSubScreen(
                    onBack = { subRoute = SettingsSubRoute.HOME },
                    onBackupToDrive = onBackupWorkspacesToDrive,
                    onSyncNow = onTriggerCloudSync,
                    onExportJson = {
                        val exported = onExportWorkspacesJson()
                        onWorkspaceActionFeedback("Backup ready (${exported.length} chars)")
                        Toast.makeText(context, "Prepared JSON backup", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            SettingsSubRoute.VOICE -> {
                CalmSettingsSubScaffold(
                    title = "Voice",
                    onBack = { subRoute = SettingsSubRoute.HOME }
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 680.dp)
                            .align(Alignment.CenterHorizontally),
                        contentPadding = PaddingValues(bottom = 80.dp)
                    ) {
                        item {
                            CalmSettingsGroup(header = "Voice output") {
                                VoiceNaturalnessMode.entries.forEachIndexed { idx, mode ->
                                    if (idx > 0) CalmRowDivider()
                                    CalmSettingsRow(
                                        title = mode.label,
                                        subtitle = mode.description,
                                        trailing = {
                                            RadioButton(
                                                selected = preferences.voiceNaturalnessMode == mode,
                                                onClick = { onSetVoiceMode(mode) }
                                            )
                                        },
                                        onClick = { onSetVoiceMode(mode) }
                                    )
                                }
                            }
                        }
                        item {
                            CalmSettingsGroup(header = "Voice input") {
                                VoiceInputEngine.entries.forEachIndexed { idx, engine ->
                                    if (idx > 0) CalmRowDivider()
                                    CalmSettingsRow(
                                        title = engine.label,
                                        subtitle = engine.description,
                                        trailing = {
                                            RadioButton(
                                                selected = preferences.voiceInputEngine == engine,
                                                onClick = { onSetVoiceInputEngine(engine) }
                                            )
                                        },
                                        onClick = { onSetVoiceInputEngine(engine) }
                                    )
                                }
                            }
                        }
                        item {
                            CalmSettingsGroup(header = "Preview") {
                                CalmSettingsRow(
                                    title = "Test voice",
                                    subtitle = voiceTestStatus ?: "Plays a quick sample in $voiceLabel",
                                    icon = Icons.Outlined.PlayArrow,
                                    onClick = onAuditionVoice
                                )
                            }
                        }
                    }
                }
            }

            SettingsSubRoute.COLOURS_ICON -> {
                ColoursAndIconSubScreen(
                    preferences = preferences,
                    onBack = { subRoute = SettingsSubRoute.HOME },
                    onSetThemeProfile = onSetThemeProfile,
                    onSetDynamicColor = onSetDynamicColor,
                    onSetExtendedVisuals = onSetExtendedVisuals
                )
            }

            SettingsSubRoute.MODELS_KEYS -> {
                ModelsKeysSubScreen(
                    keyStatuses = keyStatuses,
                    onBack = { subRoute = SettingsSubRoute.HOME },
                    onEditKey = { key ->
                        keyDraft = ""
                        editingKey = key
                    }
                )
            }

            SettingsSubRoute.DIAGNOSTICS -> {
                DiagnosticsSubScreen(
                    preferences = preferences,
                    onBack = { subRoute = SettingsSubRoute.HOME }
                )
            }

            SettingsSubRoute.APP_SIGNING -> {
                AppSigningSubScreen(onBack = { subRoute = SettingsSubRoute.HOME })
            }

            SettingsSubRoute.COMPUTE_BRIDGE -> {
                ComputeBridgeSubScreen(
                    remoteUrl = preferences.remoteCompanionUrl,
                    onBack = { subRoute = SettingsSubRoute.HOME },
                    onPing = onPingRemoteBridge
                )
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
                        text = "Encrypted with AndroidKeyStore AES-256-GCM on this device only.",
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
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("save_vault_key_btn")
                ) { Text("Encrypt & Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingKey = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    if (showModelPicker) {
        ModelPickerBottomSheet(
            catalog = catalog,
            selectedModelId = selectedModelId,
            selectedProviderId = selectedProviderId,
            connectedProviderIds = connectedProviderIds,
            onSelectModel = onSelectModel,
            onDismiss = { showModelPicker = false },
            geminiConnectionMode = preferences.geminiConnectionMode
        )
    }

    if (showWorkspacesDialog) {
        var newProjectName by remember { mutableStateOf("") }
        var newProjectPrompt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showWorkspacesDialog = false },
            title = { Text("Projects & Workspaces") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    workspaces.forEach { ws ->
                        val isActive = ws.id == preferences.activeWorkspaceId
                        Surface(
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = 1.dp,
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
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else if (isActive) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = "Active workspace",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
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
                        label = { Text("System instructions (optional)") },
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
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(if (newProjectName.isNotBlank()) "Create" else "Done")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showWorkspacesDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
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
