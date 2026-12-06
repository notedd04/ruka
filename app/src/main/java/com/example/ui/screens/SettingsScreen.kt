package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.VideogameAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.ai.ProviderId
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.core.security.onGoogleSignInClicked
import com.example.core.security.signOutGoogle
import com.example.ai.GeminiFirebaseAdapter
import com.example.data.local.AppPreferences
import com.example.data.local.DevFileEntity
import com.example.data.local.VoiceInputEngine
import com.example.data.local.VoiceNaturalnessMode
import com.example.data.local.WorkspaceEntity
import com.example.engine.NaturalVoiceOption
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LauncherCostumeEmblem
import com.example.ui.components.NeumorphicGlassIconBadge
import com.example.ui.components.SegmentedPillRow
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.theme.IconCostume
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LauncherIconCostume
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.ThemeProfile
import com.example.viewmodel.SyncStatusUi
import com.google.firebase.auth.FirebaseUser
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    keyStatuses: List<KeySourceStatus>,
    currentUser: FirebaseUser?,
    syncStatus: SyncStatusUi,
    voiceLabel: String = "Device Neural",
    availableVoices: List<NaturalVoiceOption> = emptyList(),
    canDrawSystemOverlay: Boolean = false,
    onSetTheme: (ThemePreference) -> Unit,
    onSetThemeProfile: (ThemeProfile) -> Unit,
    onSetIconCostume: (IconCostume) -> Unit = {},
    onSetLauncherIconCostume: (LauncherIconCostume) -> Unit = {},
    onSetDynamicColor: (Boolean) -> Unit,
    onSetExtendedVisuals: (Boolean) -> Unit = {},
    onOpenProviderSetup: (ProviderId) -> Unit = {},
    onSetPaidApproval: (Boolean) -> Unit,
    onSetRemoteUrl: (String) -> Unit,
    onSaveApiKey: (SecretProviderKey, String) -> Unit,
    onClearApiKey: (SecretProviderKey) -> Unit,
    onTriggerCloudSync: () -> Unit,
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
    onOpenModelLibrary: () -> Unit = {},
    workspaces: List<WorkspaceEntity> = emptyList(),
    devFiles: List<DevFileEntity> = emptyList(),
    onSelectWorkspace: (String) -> Unit = {},
    onOpenArkStudio: () -> Unit = {},
    onOpenWorkspaces: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0: General, 1: Providers, 2: Workspace
    var authError by remember { mutableStateOf<String?>(null) }
    var editingKey by remember { mutableStateOf<SecretProviderKey?>(null) }
    var keyDraft by remember { mutableStateOf("") }
    var remoteUrlDraft by remember(preferences.remoteCompanionUrl) { mutableStateOf(preferences.remoteCompanionUrl) }

    val configuredKeyCount = remember(keyStatuses) { keyStatuses.count { it.isConfigured } }
    val activeWorkspace = remember(workspaces, preferences.activeWorkspaceId) {
        workspaces.firstOrNull { it.id == preferences.activeWorkspaceId } ?: workspaces.firstOrNull()
    }
    val orderedFiles = remember(devFiles, preferences.activeWorkspaceId) {
        devFiles.sortedWith(
            compareByDescending<DevFileEntity> { it.workspaceId == preferences.activeWorkspaceId }
                .thenByDescending { it.updatedAtMillis }
        )
    }

    LaunchedEffect(Unit) {
        onLoadDeviceVoices()
    }

    Column(modifier = modifier.fillMaxSize()) {
        SegmentedPillRow(
            items = listOf(
                "general" to "General",
                "providers" to "Providers",
                "workspace" to "Workspace"
            ),
            selectedIndex = activeTab,
            onSelect = { activeTab = it },
            testTagPrefix = "settings_tab"
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
        if (activeTab == 0) {
        item {
            VibrantStudioHeroBanner(
                title = "General & Privacy",
                subtitle = if (currentUser != null) "Backed up as ${currentUser.email ?: currentUser.displayName ?: "Google Account"}"
                else "All chats and keys stay encrypted locally on this device.",
                badge = "AIO MOBILE",
                studioIconKind = StudioIconKind.SETTINGS,
                style = StudioGradientStyle.AURORA
            )
        }

        // Persisted Active Model Card
        item {
            val tokens = LocalAioVisualTokens.current
            StudioCard(highlighted = true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "PERSISTED DEFAULT MODEL",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = tokens.highlightRim
                        )
                        Text(
                            text = selectedModelId,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = SpaceGroteskFamily
                        )
                        Text(
                            text = "${selectedProviderId.displayName} · Synced across restarts & all studios",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenModelLibrary,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("settings_change_model_btn")
                    ) {
                        Text("Change")
                    }
                }
            }
        }

        // Whole-App Theme & Icon Costume Studio
        item {
            val tokens = LocalAioVisualTokens.current
            StudioCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Theme & Icon Studio",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = SpaceGroteskFamily
                            )
                            Text(
                                text = preferences.themeProfile.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { pref ->
                            FilterChip(
                                selected = preferences.themePreference == pref,
                                onClick = { onSetTheme(pref) },
                                label = { Text(pref.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                modifier = Modifier.testTag("theme_chip_${pref.name.lowercase()}")
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "WHOLE-APP ATMOSPHERE PROFILES",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = tokens.highlightRim
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(ThemeProfile.entries, key = { it.name }) { profile ->
                                val isSelected = preferences.themeProfile == profile
                                val borderBrush = if (isSelected) {
                                    Brush.linearGradient(listOf(profile.previewSecondary, profile.previewPrimary))
                                } else {
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.outlineVariant,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                        )
                                    )
                                }
                                Surface(
                                    color = profile.previewBackdrop,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(if (isSelected) 1.8.dp else 1.dp, borderBrush),
                                    modifier = Modifier
                                        .width(148.dp)
                                        .height(106.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onSetThemeProfile(profile) }
                                        .testTag("theme_profile_${profile.name.lowercase()}")
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            drawCircle(
                                                brush = Brush.radialGradient(
                                                    colors = listOf(profile.previewPrimary.copy(alpha = 0.42f), Color.Transparent),
                                                    center = Offset(size.width * 0.82f, size.height * 0.22f),
                                                    radius = size.maxDimension * 0.65f
                                                ),
                                                center = Offset(size.width * 0.82f, size.height * 0.22f),
                                                radius = size.maxDimension * 0.65f
                                            )
                                            drawCircle(
                                                brush = Brush.radialGradient(
                                                    colors = listOf(profile.previewSecondary.copy(alpha = 0.28f), Color.Transparent),
                                                    center = Offset(size.width * 0.16f, size.height * 0.84f),
                                                    radius = size.maxDimension * 0.55f
                                                ),
                                                center = Offset(size.width * 0.16f, size.height * 0.84f),
                                                radius = size.maxDimension * 0.55f
                                            )
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(11.dp),
                                            verticalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(12.dp)
                                                            .clip(CircleShape)
                                                            .background(profile.previewPrimary)
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .size(12.dp)
                                                            .clip(CircleShape)
                                                            .background(profile.previewSecondary)
                                                    )
                                                }
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.CheckCircle,
                                                        contentDescription = "Selected theme profile",
                                                        tint = profile.previewSecondary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(
                                                    text = profile.label,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFFF8FAFC),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = profile.tagline,
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 10.sp,
                                                    color = profile.previewSecondary.copy(alpha = 0.90f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "IN-APP ICON COSTUME",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = tokens.highlightRim
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(IconCostume.entries, key = { it.name }) { costume ->
                                val isSelected = preferences.iconCostume == costume
                                Surface(
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
                                    else tokens.glassSurfaceElevated,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 1.6.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else tokens.glassBorderTop
                                    ),
                                    modifier = Modifier
                                        .width(138.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onSetIconCostume(costume) }
                                        .testTag("icon_costume_${costume.name.lowercase()}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(11.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            NeumorphicGlassIconBadge(
                                                size = 42.dp,
                                                cornerRadius = 13.dp,
                                                highlighted = isSelected,
                                                costume = costume,
                                                studioIconKind = StudioIconKind.HUB,
                                                iconSize = 21.dp
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Outlined.CheckCircle,
                                                    contentDescription = "Selected icon costume",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = costume.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = costume.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "HOME SCREEN APP ICON COSTUME",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = tokens.highlightRim
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(LauncherIconCostume.entries, key = { it.name }) { launcher ->
                                val isSelected = preferences.launcherIconCostume == launcher
                                Surface(
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else tokens.glassSurfaceElevated,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 1.6.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else tokens.glassBorderTop
                                    ),
                                    modifier = Modifier
                                        .width(158.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onSetLauncherIconCostume(launcher) }
                                        .testTag("launcher_costume_${launcher.name.lowercase()}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(11.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            LauncherCostumeEmblem(
                                                costume = launcher,
                                                modifier = Modifier.size(42.dp)
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Outlined.CheckCircle,
                                                    contentDescription = "Active home screen icon",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = launcher.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isSelected) "Active on Home" else launcher.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "More Visuals (Glass & Glow)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    color = if (preferences.extendedVisuals) tokens.glowPrimary.copy(alpha = 0.18f)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = if (preferences.extendedVisuals) "ACTIVE" else "MATTE",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        color = if (preferences.extendedVisuals) tokens.highlightRim else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Frosted translucent glass surfaces, drifting orbital aura, specular rims & outer glow",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.extendedVisuals,
                            onCheckedChange = onSetExtendedVisuals,
                            modifier = Modifier.testTag("settings_extended_visuals_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Adaptive Wallpaper Colors", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Match system palette on Android 12+ (Cobalt default)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.dynamicColor,
                            onCheckedChange = onSetDynamicColor,
                            modifier = Modifier.testTag("settings_dynamic_color_switch")
                        )
                    }
                    OutlinedButton(
                        onClick = onReplayIntro,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("settings_replay_intro_btn")
                    ) {
                        Icon(Icons.Outlined.PlayCircle, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Replay Welcome Animation")
                    }
                }
            }
        }

        // Natural Voice & System-Wide Floating Orb
        item {
            StudioCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AioStudioIcon(
                            kind = StudioIconKind.VOICE_WAVE,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text("Voice & Floating Orb", style = MaterialTheme.typography.titleMedium)
                    }

                    Text(
                        text = preferences.voiceNaturalnessMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VoiceNaturalnessMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.voiceNaturalnessMode == mode,
                                onClick = { onSetVoiceMode(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("voice_mode_chip_${mode.name.lowercase()}")
                            )
                        }
                    }

                    if (preferences.voiceNaturalnessMode == VoiceNaturalnessMode.GEMINI_NATURAL) {
                        val geminiConfigured = remember(keyStatuses) {
                            keyStatuses.firstOrNull { it.providerKey == SecretProviderKey.GEMINI }?.isConfigured == true
                        }
                        Text(
                            text = if (geminiConfigured) {
                                "Gemini key connected — AIO speaks with native expressive Gemini Flash TTS."
                            } else {
                                "Connect a Gemini key (AIza… or AQ.…) in Providers for natural voice, or AIO falls back offline."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (geminiConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                        )
                        Text(
                            text = "AIO Voice Persona",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeminiFirebaseAdapter.GEMINI_VOICE_OPTIONS.forEach { persona ->
                                val selected = preferences.geminiVoiceName.equals(persona.id, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSetGeminiVoice(persona.id) },
                                    label = {
                                        Text(
                                            text = "${persona.label} · ${persona.tone}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("gemini_voice_chip_${persona.id.lowercase()}")
                                )
                            }
                        }
                    }

                    if (preferences.voiceNaturalnessMode == VoiceNaturalnessMode.OPENAI_TTS) {
                        val openaiConfigured = remember(keyStatuses) {
                            keyStatuses.firstOrNull { it.providerKey == SecretProviderKey.OPENAI }?.isConfigured == true
                        }
                        Text(
                            text = if (openaiConfigured) {
                                "OpenAI key connected — using OpenAI TTS-1 cloud voice."
                            } else {
                                "Add an OpenAI key in Providers tab to activate OpenAI TTS-1."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (openaiConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                        )
                    }

                    if (preferences.voiceNaturalnessMode == VoiceNaturalnessMode.AUTO_NEURAL_DEVICE) {
                        Text(
                            text = "Active phone voice: $voiceLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (availableVoices.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                availableVoices.take(4).forEachIndexed { idx, opt ->
                                    FilterChip(
                                        selected = opt.label == voiceLabel,
                                        onClick = { onSelectDeviceVoice(opt.name) },
                                        label = {
                                            Text(
                                                text = if (idx == 0) "Auto · ${opt.label}" else opt.label,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        modifier = Modifier.testTag("device_voice_option_$idx")
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Speech Speed: ${"%.2f".format(preferences.voiceSpeechRate)}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        androidx.compose.material3.Slider(
                            value = preferences.voiceSpeechRate,
                            onValueChange = { onSetVoiceTuning(it, preferences.voicePitch) },
                            valueRange = 0.70f..1.45f
                        )
                        Text(
                            text = "Voice Pitch: ${"%.2f".format(preferences.voicePitch)}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        androidx.compose.material3.Slider(
                            value = preferences.voicePitch,
                            onValueChange = { onSetVoiceTuning(preferences.voiceSpeechRate, it) },
                            valueRange = 0.75f..1.30f
                        )
                    }

                    Text(
                        text = "Voice Call Speech Input",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = preferences.voiceInputEngine.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VoiceInputEngine.entries.forEach { engine ->
                            FilterChip(
                                selected = preferences.voiceInputEngine == engine,
                                onClick = { onSetVoiceInputEngine(engine) },
                                label = { Text(engine.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("voice_input_chip_${engine.name.lowercase()}")
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onAuditionVoice,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("settings_test_aio_voice_btn")
                        ) {
                            Icon(Icons.Outlined.PlayCircle, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test AIO Voice")
                        }
                        if (!voiceTestStatus.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = voiceTestStatus,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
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
                            Text("Float Orb Outside App", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Keep a draggable voice orb on your home screen when a call is minimized.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.systemOverlayEnabled,
                            onCheckedChange = onSetSystemOverlayEnabled,
                            modifier = Modifier.testTag("settings_system_overlay_switch")
                        )
                    }

                    val overlayTokens = LocalAioVisualTokens.current
                    Surface(
                        color = overlayTokens.glassSurfaceElevated,
                        border = BorderStroke(1.dp, overlayTokens.glassBorderTop),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AioStudioIcon(
                                    kind = StudioIconKind.OVERLAY_ORB,
                                    tint = if (canDrawSystemOverlay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = if (canDrawSystemOverlay) "Draw Over Apps: Allowed" else "Draw Over Apps: Required",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = if (canDrawSystemOverlay) "Ready for home screen & other apps." else "Allow once in Android Settings.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenOverlayPermission,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("settings_overlay_permission_btn")
                            ) {
                                Text(if (canDrawSystemOverlay) "Manage" else "Allow")
                            }
                        }
                    }
                }
            }
        }

        // Optional Google Sign-In & Backup
        item {
            StudioCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Google Backup & Sync", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (currentUser != null) "Signed in as ${currentUser.email ?: currentUser.displayName ?: currentUser.uid}"
                        else "Everything stays saved privately on this device. Optionally sign in with Google to back up your chats and projects across devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    authError?.let { ErrorBanner(message = it, onDismiss = { authError = null }) }

                    if (currentUser == null) {
                        Button(
                            onClick = {
                                authError = null
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onAuthSuccess = { onTriggerCloudSync() },
                                    onAuthError = { msg -> authError = msg }
                                )
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("settings_google_signin_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Login, stringResource(R.string.cd_google_sign_in), Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sign in with Google")
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onTriggerCloudSync,
                                enabled = syncStatus !is SyncStatusUi.Syncing,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("settings_sync_now_btn")
                            ) {
                                if (syncStatus is SyncStatusUi.Syncing) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.CloudSync, null, Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Sync Now")
                            }
                            OutlinedButton(
                                onClick = {
                                    signOutGoogle(credentialManager, scope)
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("settings_signout_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Logout, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sign Out")
                            }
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
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Last synced: $timeLabel",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Rule: Newest edit wins",
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "Pushed ${report.uploadedCount} new · Pulled ${report.downloadedCount} remote · Updated ${report.updatedCount} existing",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (report.breakdown.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            report.breakdown.forEach { cat ->
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                    shape = RoundedCornerShape(999.dp)
                                                ) {
                                                    Text(
                                                        text = "${cat.category}: ↑${cat.pushed} ↓${cat.pulled} ↻${cat.updated}",
                                                        fontFamily = JetBrainsMonoFamily,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        is SyncStatusUi.Error -> ErrorBanner(message = syncStatus.message)
                        else -> {}
                    }
                }
            }
        }

        } // end General tab

        if (activeTab == 1) {
        item {
            VibrantStudioHeroBanner(
                title = "AI Providers",
                subtitle = "$configuredKeyCount vault keys active · Gemini & Pollinations ready without extra keys.",
                badge = "ENCRYPTED VAULT",
                studioIconKind = StudioIconKind.KEY_SHIELD,
                style = StudioGradientStyle.INDIGO
            )
        }

        // Provider Setup & Encrypted Keys
        item {
            val providerTokens = LocalAioVisualTokens.current
            StudioCard {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AioStudioIcon(
                            kind = StudioIconKind.KEY_SHIELD,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text("Providers & API Keys", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Gemini auto-discovers via Firebase AI Logic and Pollinations runs keyless for free. Connect OpenRouter (:free & hosted) or BYOK keys stored with AndroidKeyStore AES-256-GCM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            OutlinedButton(
                                onClick = { onOpenProviderSetup(pid) },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("settings_setup_provider_${pid.id}")
                            ) {
                                Text("Setup ${pid.displayName}")
                            }
                        }
                    }
                    keyStatuses.forEach { st ->
                        Surface(
                            color = providerTokens.glassSurfaceElevated,
                            border = BorderStroke(1.dp, providerTokens.glassBorderTop),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(st.providerKey.label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${st.sourceLabel} · ${st.maskedPreview}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (st.isConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            editingKey = st.providerKey
                                            keyDraft = ""
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.testTag("edit_key_${st.providerKey.name.lowercase()}")
                                    ) {
                                        Icon(Icons.Outlined.Key, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (st.hasVaultKey) "Update" else "Add")
                                    }
                                    if (st.hasVaultKey) {
                                        TextButton(onClick = { onClearApiKey(st.providerKey) }) { Text("Clear") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Spending Safety & Remote Companion
        item {
            StudioCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Paid Model Confirmation", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Always ask before using a paid model.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.requirePaidApproval,
                            onCheckedChange = onSetPaidApproval,
                            modifier = Modifier.testTag("settings_paid_guardrail_switch")
                        )
                    }

                    OutlinedTextField(
                        value = remoteUrlDraft,
                        onValueChange = { remoteUrlDraft = it },
                        label = { Text("Optional Desktop Companion URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onSetRemoteUrl(remoteUrlDraft) },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("Save URL")
                    }
                }
            }
        }
        } // end Providers tab

        if (activeTab == 2) {
            item {
                VibrantStudioHeroBanner(
                    title = activeWorkspace?.name ?: "Workspace & Apps",
                    subtitle = "${orderedFiles.size} saved apps & files across ${workspaces.size.coerceAtLeast(1)} workspaces. HTML5 & Pointscape games launch directly in Ark Studio.",
                    badge = "ARK WORKSPACE",
                    studioIconKind = StudioIconKind.ARK,
                    style = StudioGradientStyle.OCEAN
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenArkStudio,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_workspace_open_ark_btn")
                    ) {
                        Icon(Icons.Outlined.VideogameAsset, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Ark Studio")
                    }
                    OutlinedButton(
                        onClick = onOpenWorkspaces,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_workspace_manage_btn")
                    ) {
                        Icon(Icons.Outlined.FolderCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Manage Projects")
                    }
                }
            }

            item {
                val wsTokens = LocalAioVisualTokens.current
                StudioCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Apps & Games Created with AIO",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = SpaceGroteskFamily
                            )
                            Text(
                                text = "${orderedFiles.size}",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (orderedFiles.isEmpty()) {
                            EmptyStudioState(
                                icon = Icons.Outlined.Code,
                                title = "No Apps Saved Yet",
                                subtitle = "Ask AIO in Chat to build a game or micro-app, or create an HTML5 / Pointscape 3D file in Ark Studio."
                            )
                        } else {
                            orderedFiles.forEach { file ->
                                val wsName = workspaces.firstOrNull { it.id == file.workspaceId }?.name ?: "Default"
                                val isRunnable = file.language.equals("html", ignoreCase = true) ||
                                    file.path.endsWith(".html", ignoreCase = true) ||
                                    file.language.equals("typescript", ignoreCase = true) ||
                                    file.path.endsWith(".ts", ignoreCase = true)
                                val updatedLabel = remember(file.updatedAtMillis) {
                                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(file.updatedAtMillis))
                                }
                                Surface(
                                    color = wsTokens.glassSurfaceElevated,
                                    border = BorderStroke(1.dp, wsTokens.glassBorderTop),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            if (file.workspaceId != preferences.activeWorkspaceId) {
                                                onSelectWorkspace(file.workspaceId)
                                            }
                                            onOpenArkStudio()
                                        }
                                        .testTag("settings_workspace_file_${file.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (isRunnable) Icons.Outlined.VideogameAsset else Icons.Outlined.Code,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = file.path,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "$wsName · ${file.language.uppercase()} · ${(file.content.length / 1024f).let { kb -> if (kb < 1f) "${file.content.length} B" else "${"%.1f".format(kb)} KB" }} · $updatedLabel",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                if (file.workspaceId != preferences.activeWorkspaceId) {
                                                    onSelectWorkspace(file.workspaceId)
                                                }
                                                onOpenArkStudio()
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isRunnable) "Play" else "Open", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                val wsTokens = LocalAioVisualTokens.current
                StudioCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Workspaces",
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = SpaceGroteskFamily
                        )
                        workspaces.forEach { ws ->
                            val isActive = ws.id == preferences.activeWorkspaceId
                            val fileCount = devFiles.count { it.workspaceId == ws.id }
                            Surface(
                                color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                                else wsTokens.glassSurfaceElevated,
                                border = BorderStroke(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) MaterialTheme.colorScheme.primary else wsTokens.glassBorderTop
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onSelectWorkspace(ws.id) }
                                    .testTag("settings_workspace_row_${ws.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = ws.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                        if (ws.description.isNotBlank()) {
                                            Text(
                                                text = ws.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "$fileCount ${if (fileCount == 1) "file" else "files"}",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isActive) {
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
                    }
                }
            }
        } // end Workspace tab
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
                        text = "Encrypted with AndroidKeyStore AES-256-GCM on this device only. Never compiled into the APK or committed to Git.",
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
                    modifier = Modifier.testTag("save_vault_key_btn")
                ) { Text("Encrypt & Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingKey = null }) { Text("Cancel") }
            }
        )
    }
}
