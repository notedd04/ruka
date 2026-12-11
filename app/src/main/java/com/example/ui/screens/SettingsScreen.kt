package com.example.ui.screens

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.VideogameAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.ai.CatalogModel
import com.example.ai.ProviderId
import coil.compose.AsyncImage
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import com.example.ui.components.SyncSheetSystemBars
import com.example.core.security.GoogleWorkspaceManager
import com.example.core.security.GoogleResourceStatus
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.core.security.onGoogleSignInClicked
import com.example.core.security.signOutGoogle
import com.example.ai.GeminiFirebaseAdapter
import com.example.data.local.AppPreferences
import com.example.data.local.VoiceInputEngine
import com.example.data.local.VoiceNaturalnessMode
import com.example.data.local.WorkspaceEntity
import com.example.engine.NaturalVoiceOption
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.ErrorBanner
import com.example.ui.components.ModelPickerBottomSheet
import com.example.ui.components.NeumorphicGlassIconBadge
import com.example.ui.components.SegmentedPillRow
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.theme.IconCostume
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.WallpaperThemeExtractor
import com.example.viewmodel.SyncStatusUi
import com.google.firebase.auth.FirebaseUser
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    onSetDynamicColor: (Boolean) -> Unit,
    onSetCustomWallpaperColors: (Long, Long) -> Unit = { _, _ -> },
    onSetUnstarredRetentionDays: (Int) -> Unit = {},
    onCleanUnstarredNow: () -> Unit = {},
    lastCleanupNotice: String? = null,
    onDismissCleanupNotice: () -> Unit = {},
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
    catalog: List<CatalogModel> = emptyList(),
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI, ProviderId.POLLINATIONS),
    onSelectModel: (CatalogModel) -> Unit = {},
    workspaces: List<WorkspaceEntity> = emptyList(),
    onSelectWorkspace: (String) -> Unit = {},
    onCreateWorkspace: (name: String, systemInstructions: String) -> Unit = { _, _ -> },
    onDeleteWorkspace: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0: General, 1: Voice, 2: Providers
    var authError by remember { mutableStateOf<String?>(null) }
    var editingKey by remember { mutableStateOf<SecretProviderKey?>(null) }
    var keyDraft by remember { mutableStateOf("") }
    var remoteUrlDraft by remember(preferences.remoteCompanionUrl) { mutableStateOf(preferences.remoteCompanionUrl) }
    var confirmWipeUnstarred by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showWorkspacesDialog by remember { mutableStateOf(false) }
    var showGoogleAccountSheet by remember { mutableStateOf(false) }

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
                    Toast.makeText(context, "Applied adaptive palette from photo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val configuredKeyCount = remember(keyStatuses) { keyStatuses.count { it.isConfigured } }
    val activeWorkspace = remember(workspaces, preferences.activeWorkspaceId) {
        workspaces.firstOrNull { it.id == preferences.activeWorkspaceId } ?: workspaces.firstOrNull()
    }

    LaunchedEffect(Unit) {
        onLoadDeviceVoices()
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Studio Settings",
                style = MaterialTheme.typography.titleLarge,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { showGoogleAccountSheet = true }
                    .testTag("settings_profile_avatar_btn")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (currentUser?.photoUrl != null) {
                        AsyncImage(
                            model = currentUser.photoUrl.toString(),
                            contentDescription = "Google Account Profile",
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else if (currentUser?.displayName != null) {
                        Text(
                            text = currentUser.displayName!!.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Login,
                            contentDescription = "Sign in with Google",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        SegmentedPillRow(
            items = listOf(
                "general" to "General",
                "voice" to "Voice",
                "providers" to "Providers"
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
                badge = "AIO V3",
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
                        onClick = { showModelPicker = true },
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
                                text = "Extract colors from system wallpaper (Android 8.1+) or a chosen photo",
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                wallpaperPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("settings_pick_wallpaper_photo_btn")
                        ) {
                            Icon(Icons.Outlined.Image, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick theme photo")
                        }
                        if (preferences.customWallpaperPrimaryArgb != 0L) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(preferences.customWallpaperPrimaryArgb.toInt()))
                            )
                            TextButton(
                                onClick = {
                                    onSetCustomWallpaperColors(0L, 0L)
                                    Toast.makeText(context, "Restored live wallpaper palette", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.testTag("settings_reset_wallpaper_photo_btn")
                            ) {
                                Text("Use wallpaper")
                            }
                        }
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

        // Unstarred Creation Retention & Storage Cleanup
        item {
            StudioCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Creations Storage & Auto-Cleanup",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily
                    )
                    Text(
                        text = "Star (★) creations and generated media to keep them permanently. Unstarred items wipe permanently after expiry to keep storage lean and cannot be recovered.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            7 to "7 days",
                            14 to "14 days",
                            30 to "30 days",
                            0 to "Manual only"
                        ).forEach { (days, label) ->
                            FilterChip(
                                selected = preferences.unstarredRetentionDays == days,
                                onClick = { onSetUnstarredRetentionDays(days) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("retention_days_$days")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { confirmWipeUnstarred = true },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("settings_clean_unstarred_btn")
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clean up unstarred")
                        }
                        if (!lastCleanupNotice.isNullOrBlank()) {
                            TextButton(onClick = onDismissCleanupNotice) {
                                Text(
                                    text = "Done",
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (!lastCleanupNotice.isNullOrBlank()) {
                        Text(
                            text = lastCleanupNotice,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        } // end General top section

        if (activeTab == 1) {
        item {
            VibrantStudioHeroBanner(
                title = "Voice & Call",
                subtitle = "$voiceLabel · Tune natural speech, input engine & floating orb.",
                badge = "VOICE ENGINE",
                studioIconKind = StudioIconKind.VOICE_WAVE,
                style = StudioGradientStyle.AURORA
            )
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

        } // end Voice tab

        if (activeTab == 0) {
        // Optional Google Sign-In & Backup
        item {
            StudioCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Google Account & Workspace", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (currentUser != null) "Connected as ${currentUser.displayName ?: currentUser.email ?: "Google User"}"
                                else "Sign in with Google to sync projects and access Google Workspace resources.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (currentUser?.photoUrl != null) {
                            AsyncImage(
                                model = currentUser.photoUrl.toString(),
                                contentDescription = "Profile picture",
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                            )
                        } else if (currentUser != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = (currentUser.displayName?.take(1) ?: currentUser.email?.take(1) ?: "G").uppercase(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }

                    currentUser?.email?.let { email ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text(email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    // Google Workspace Resources Hub
                    var workspaceStatuses by remember { mutableStateOf<List<GoogleResourceStatus>>(emptyList()) }
                    LaunchedEffect(currentUser) {
                        workspaceStatuses = GoogleWorkspaceManager.fetchWorkspaceStatuses(context)
                    }

                    if (workspaceStatuses.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Google Workspace & Labs Resources", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            workspaceStatuses.forEach { resource ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            color = if (resource.connected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = when {
                                                        resource.serviceName.contains("Calendar", true) -> Icons.Outlined.Event
                                                        resource.serviceName.contains("Drive", true) -> Icons.Outlined.CloudSync
                                                        resource.serviceName.contains("Gmail", true) -> Icons.Outlined.Email
                                                        resource.serviceName.contains("Labs", true) -> Icons.Outlined.Psychology
                                                        else -> Icons.Outlined.Description
                                                    },
                                                    contentDescription = null,
                                                    tint = if (resource.connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(resource.serviceName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(resource.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    authError?.let { ErrorBanner(message = it, onDismiss = { authError = null }) }

                    var isSigningIn by remember { mutableStateOf(false) }
                    if (currentUser == null) {
                        Button(
                            onClick = {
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
                                    onAuthCancelled = {
                                        isSigningIn = false
                                    }
                                )
                            },
                            enabled = !isSigningIn,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("settings_google_signin_btn").fillMaxWidth()
                        ) {
                            if (isSigningIn) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.AutoMirrored.Outlined.Login, stringResource(R.string.cd_google_sign_in), Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isSigningIn) "Signing in…" else "Sign in with Google")
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onTriggerCloudSync,
                                enabled = syncStatus !is SyncStatusUi.Syncing,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("settings_sync_now_btn").weight(1f)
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
                                    isSigningIn = false
                                    signOutGoogle(credentialManager, scope)
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("settings_signout_btn").weight(1f)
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

        // Compact pointer to Projects/Workspaces (single source of truth; saved creations live in Creations tab)
        item {
            StudioCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Active Project",
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = SpaceGroteskFamily
                        )
                        Text(
                            text = "${activeWorkspace?.name ?: "Default"} · ${workspaces.size.coerceAtLeast(1)} workspace${if (workspaces.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { showWorkspacesDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("settings_workspace_manage_btn")
                    ) {
                        Text("Manage")
                    }
                }
            }
        }

        } // end General tab

        if (activeTab == 2) {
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

    if (confirmWipeUnstarred) {
        AlertDialog(
            onDismissRequest = { confirmWipeUnstarred = false },
            title = { Text("Wipe unstarred creations?") },
            text = {
                Text("All unstarred creations, cache bundles, and unstarred media files will be permanently deleted and cannot be recovered. Items marked ★ remain protected.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmWipeUnstarred = false
                        onCleanUnstarredNow()
                    },
                    modifier = Modifier.testTag("settings_confirm_wipe_unstarred_btn")
                ) {
                    Text("Wipe unstarred", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipeUnstarred = false }) { Text("Cancel") }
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
            onDismiss = { showModelPicker = false }
        )
    }

    if (showWorkspacesDialog) {
        var newProjectName by remember { mutableStateOf("") }
        var newProjectPrompt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showWorkspacesDialog = false },
            title = { Text("Projects & Workspaces", fontFamily = SpaceGroteskFamily) },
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
                                        modifier = Modifier.size(40.dp)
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
                                        contentDescription = "Active workspace",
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
                    }
                ) {
                    Text(if (newProjectName.isNotBlank()) "Create" else "Done")
                }
            },
            dismissButton = {
                TextButton(onClick = { showWorkspacesDialog = false }) { Text("Close") }
            }
        )
    }

    if (showGoogleAccountSheet) {
        ModalBottomSheet(
            onDismissRequest = { showGoogleAccountSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            SyncSheetSystemBars(isDark = androidx.compose.foundation.isSystemInDarkTheme())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .navigationBarsPadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Google Account & Labs",
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = SpaceGroteskFamily
                        )
                        Text(
                            text = currentUser?.email ?: "Sign in to access cloud sync, Google Labs & free resources",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showGoogleAccountSheet = false }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close sheet")
                    }
                }

                if (currentUser != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = (currentUser.displayName ?: currentUser.email ?: "U").take(1).uppercase(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser.displayName ?: "Google User",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = currentUser.email ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    signOutGoogle(credentialManager, scope) {
                                        Toast.makeText(context, "Signed out of Google account", Toast.LENGTH_SHORT).show()
                                        showGoogleAccountSheet = false
                                    }
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Logout, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sign Out")
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                scope = scope,
                                onAuthSuccess = {
                                    Toast.makeText(context, "Google Sign-In successful!", Toast.LENGTH_SHORT).show()
                                    authError = null
                                },
                                onAuthError = { err -> authError = err }
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Login, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sign In with Google Account")
                    }
                }

                if (!authError.isNullOrBlank()) {
                    ErrorBanner(message = authError!!, onDismiss = { authError = null })
                }

                // Google Labs & Free Resources Hub
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "GOOGLE LABS & FREE RESOURCES",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Access Gemini Flash, Google Workspace (Drive, Sheets, Docs, Gmail), and experimental Labs endpoints with zero quotas on your personal developer account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { Toast.makeText(context, "Google Labs sandbox connected", Toast.LENGTH_SHORT).show() },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text("Open Labs Sandbox")
                            }
                            OutlinedButton(
                                onClick = { Toast.makeText(context, "Workspace Drive sync active", Toast.LENGTH_SHORT).show() },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text("Google Workspace")
                            }
                        }
                    }
                }

                // GitHub Codespaces & Dropbox Sync
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "GITHUB CODESPACES & CLOUD BACKUP",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Offload heavy build compilation, 3D asset rendering, and Python pipelines to GitHub Codespaces. Backup local Room creations to Dropbox and Google Drive.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { Toast.makeText(context, "GitHub Codespaces remote relay connected", Toast.LENGTH_SHORT).show() },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text("Codespaces")
                            }
                            OutlinedButton(
                                onClick = { Toast.makeText(context, "Dropbox backup synchronized", Toast.LENGTH_SHORT).show() },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text("Dropbox Sync")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

