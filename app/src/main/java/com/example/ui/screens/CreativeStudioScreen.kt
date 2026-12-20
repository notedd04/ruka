package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.Button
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.R
import com.example.core.security.SecretProviderKey
import com.example.data.local.CreativeAssetEntity
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.ErrorBanner
import com.example.ui.components.SegmentedPillRow
import com.example.ui.components.ShimmerWaveLoader
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.StudioDarkBackground
import com.example.ui.theme.aioGlow
import com.example.viewmodel.CreativeImageEngine
import com.example.viewmodel.CreativeOpState
import com.example.viewmodel.CreativeVoiceEngine
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreativeStudioScreen(
    opState: CreativeOpState,
    assets: List<CreativeAssetEntity>,
    isRecordingMic: Boolean,
    playingFilePath: String? = null,
    isOnline: Boolean = true,
    onGenerateOrEditImage: (prompt: String, engine: CreativeImageEngine, resolution: String, aspectRatio: String, source: Bitmap?) -> Unit,
    onSynthesizeTts: (text: String, styleLabel: String, voiceEngine: CreativeVoiceEngine) -> Unit,
    onTogglePlayAudio: (filePath: String) -> Unit = {},
    onStartMic: () -> Unit,
    onStopAndTranscribeMic: () -> Unit,
    onSaveTranscript: (String) -> Unit = {},
    onDeleteAsset: (String) -> Unit,
    onUseImageInChat: ((prompt: String, savedPath: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val headerTokens = LocalAioVisualTokens.current
    var activeTab by remember { mutableIntStateOf(0) } // 0: Image, 1: Voice & Audio, 2: Vault

    // Image state
    var imagePrompt by remember { mutableStateOf("") }
    var selectedStylePreset by remember { mutableStateOf<String?>(null) }
    var selectedImageEngine by remember { mutableStateOf(CreativeImageEngine.POLLINATIONS_FLUX) }
    var selectedRes by remember { mutableStateOf("1K") }
    var selectedImageAspect by remember { mutableStateOf("1:1") }
    var sourceImageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var lightboxFilePath by remember { mutableStateOf<String?>(null) }
    var lightboxTitle by remember { mutableStateOf("") }

    // Voice & TTS state
    var ttsInput by remember { mutableStateOf("") }
    var ttsStyle by remember { mutableStateOf("Natural") }
    var selectedVoiceEngine by remember { mutableStateOf(CreativeVoiceEngine.GEMINI_NEURAL) }
    var transcriptSavedNotice by remember { mutableStateOf(false) }

    // Vault filter state
    var vaultFilter by remember { mutableStateOf("ALL") }

    val imagePickerForEdit = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    sourceImageBitmap = BitmapFactory.decodeStream(it)
                }
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onStartMic()
    }

    val stylePresets = remember {
        listOf(
            "Concept Art" to "digital concept art, atmospheric lighting",
            "Isometric 3D" to "clean isometric 3D render, studio lighting",
            "Photoreal" to "photorealistic 35mm lens, crisp depth of field",
            "Minimal UI" to "sleek minimalist product design, graphite and cobalt",
            "Ink & Line" to "architectural ink line art, crisp contrast"
        )
    }

    fun remixImageFromPath(filePath: String) {
        runCatching {
            val bmp = BitmapFactory.decodeFile(filePath)
            if (bmp != null) {
                sourceImageBitmap = bmp
                activeTab = 0
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("media_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Media",
                    fontFamily = SpaceGroteskFamily,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isOnline) {
                        "2D concepts, textures, neural voice & asset vault"
                    } else {
                        "Offline mode — local Vault & Device TTS remain active"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isOnline) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        SegmentedPillRow(
            items = listOf(
                "image" to "Image Forge",
                "audio" to "Voice & Audio",
                "vault" to "Vault (${assets.size})"
            ),
            selectedIndex = activeTab,
            onSelect = { activeTab = it },
            testTagPrefix = "creative_tab"
        )

        when (opState) {
            is CreativeOpState.Loading -> {
                ShimmerWaveLoader(
                    label = opState.label,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            is CreativeOpState.Error -> {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ErrorBanner(message = opState.message)
                }
            }
            else -> {}
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isWide = maxWidth >= 600.dp

            when (activeTab) {
                0 -> {
                    val tokens = LocalAioVisualTokens.current
                    val effectiveEngine = if (
                        sourceImageBitmap != null &&
                        selectedImageEngine == CreativeImageEngine.POLLINATIONS_FLUX
                    ) {
                        CreativeImageEngine.GEMINI_FAST
                    } else selectedImageEngine
                    val forgeControls: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            VibrantStudioHeroBanner(
                                title = "Image Forge",
                                subtitle = when (effectiveEngine) {
                                    CreativeImageEngine.POLLINATIONS_FLUX -> "Keyless free Flux image generation · No API key required"
                                    CreativeImageEngine.GEMINI_PRO -> "Firebase AI Logic Pro 4K · High-res artwork & photo remixing"
                                    CreativeImageEngine.GEMINI_FAST -> "Firebase AI Logic · Image generation & photo remixing (project billing)"
                                },
                                badge = effectiveEngine.badge,
                                studioIconKind = StudioIconKind.CREATIVE,
                                style = StudioGradientStyle.AURORA
                            )

                            StudioCard {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    OutlinedTextField(
                                        value = imagePrompt,
                                        onValueChange = { imagePrompt = it },
                                        label = { Text("Describe artwork or edit instructions") },
                                        minLines = 3,
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("creative_image_prompt_input")
                                    )

                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Style Cue", style = MaterialTheme.typography.labelMedium)
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            stylePresets.forEach { (label, _) ->
                                                val selected = selectedStylePreset == label
                                                FilterChip(
                                                    selected = selected,
                                                    onClick = {
                                                        selectedStylePreset = if (selected) null else label
                                                    },
                                                    label = { Text(label) },
                                                    modifier = Modifier.testTag("creative_style_${label.lowercase().replace(' ', '_')}")
                                                )
                                            }
                                        }
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Generation Engine", style = MaterialTheme.typography.labelMedium)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            CreativeImageEngine.entries.forEach { engineOption ->
                                                val disabledForEdit = sourceImageBitmap != null &&
                                                    engineOption == CreativeImageEngine.POLLINATIONS_FLUX
                                                FilterChip(
                                                    selected = effectiveEngine == engineOption,
                                                    onClick = { if (!disabledForEdit) selectedImageEngine = engineOption },
                                                    enabled = !disabledForEdit,
                                                    shape = RoundedCornerShape(999.dp),
                                                    label = { Text(engineOption.label) },
                                                    modifier = Modifier.testTag("creative_engine_${engineOption.name.lowercase()}")
                                                )
                                            }
                                        }
                                    }

                                    if (effectiveEngine == CreativeImageEngine.POLLINATIONS_FLUX) {
                                        Surface(
                                            color = tokens.glassSurfaceElevated,
                                            border = BorderStroke(1.dp, tokens.glassBorderTop),
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Keyless Flux synthesis runs free without sign-in. Attach a reference photo below to automatically switch to Gemini photo remixing.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                            )
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Aspect Ratio", style = MaterialTheme.typography.labelMedium)
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                listOf("1:1", "16:9", "9:16", "4:3", "3:4").forEach { ar ->
                                                    FilterChip(
                                                        selected = selectedImageAspect == ar,
                                                        onClick = { selectedImageAspect = ar },
                                                        label = { Text(ar) }
                                                    )
                                                }
                                            }
                                        }

                                        if (effectiveEngine == CreativeImageEngine.GEMINI_PRO) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text("Resolution", style = MaterialTheme.typography.labelMedium)
                                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    listOf("1K", "2K", "4K").forEach { res ->
                                                        FilterChip(
                                                            selected = selectedRes == res,
                                                            onClick = { selectedRes = res },
                                                            label = { Text(res) }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedButton(
                                            onClick = {
                                                imagePickerForEdit.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .heightIn(min = 36.dp)
                                                .testTag("creative_pick_edit_photo_btn")
                                        ) {
                                            Text(if (sourceImageBitmap == null) "Reference Photo" else "Change Photo")
                                        }
                                        if (sourceImageBitmap != null) {
                                            OutlinedButton(
                                                onClick = { sourceImageBitmap = null },
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.heightIn(min = 36.dp)
                                            ) { Text("Clear") }
                                        }
                                    }

                                    sourceImageBitmap?.let { bmp ->
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Source image to edit",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(150.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            val cue = stylePresets.firstOrNull { it.first == selectedStylePreset }?.second
                                            val finalPrompt = if (cue != null) "${imagePrompt.trim()}, $cue" else imagePrompt.trim()
                                            onGenerateOrEditImage(
                                                finalPrompt,
                                                effectiveEngine,
                                                if (effectiveEngine == CreativeImageEngine.GEMINI_PRO) selectedRes else "1K",
                                                selectedImageAspect,
                                                sourceImageBitmap
                                            )
                                        },
                                        enabled = imagePrompt.isNotBlank() && opState !is CreativeOpState.Loading && isOnline,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("creative_generate_image_btn")
                                    ) {
                                        Icon(Icons.Outlined.Brush, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            when {
                                                !isOnline -> "Offline — Requires Internet"
                                                sourceImageBitmap != null -> "Edit Image"
                                                else -> "Generate Image"
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val outputPreview: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (opState is CreativeOpState.ImageReady) {
                                StudioCard(
                                    highlighted = true,
                                    modifier = Modifier.aioGlow(
                                        enabled = true,
                                        cornerRadius = 22.dp,
                                        glowSpread = 22.dp,
                                        intensity = 0.28f
                                    )
                                ) {
                                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Created with ${opState.modelId}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            IconButton(
                                                onClick = {
                                                    lightboxFilePath = opState.savedPath
                                                    lightboxTitle = opState.modelId
                                                },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Outlined.ZoomIn, contentDescription = "Inspect full image")
                                            }
                                        }
                                        Image(
                                            bitmap = opState.bitmap.asImageBitmap(),
                                            contentDescription = "Generated output image",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(280.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    lightboxFilePath = opState.savedPath
                                                    lightboxTitle = opState.modelId
                                                }
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { remixImageFromPath(opState.savedPath) },
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 36.dp)
                                                    .testTag("creative_remix_latest_btn")
                                            ) {
                                                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Remix")
                                            }
                                            OutlinedButton(
                                                onClick = { shareAssetFile(context, File(opState.savedPath), "image/png", "Share Generated Image") },
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 36.dp)
                                                    .testTag("creative_share_latest_btn")
                                            ) {
                                                Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Share")
                                            }
                                            if (onUseImageInChat != null) {
                                                Button(
                                                    onClick = { onUseImageInChat(imagePrompt.trim(), opState.savedPath) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("creative_use_in_chat_btn")
                                                ) {
                                                    Text("Build 3D / App")
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                EmptyStudioState(
                                    icon = Icons.Outlined.Brush,
                                    title = "Live Output Canvas",
                                    subtitle = "Describe a scene or attach a reference photo, then tap Generate to inspect, remix, and share."
                                )
                            }
                        }
                    }

                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                item { forgeControls() }
                            }
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                item { outputPreview() }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            item { forgeControls() }
                            if (opState is CreativeOpState.ImageReady) {
                                item { outputPreview() }
                            }
                        }
                    }
                }

                1 -> {
                    val ttsCard: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            VibrantStudioHeroBanner(
                                title = "Voice & Acoustic Lab",
                                subtitle = "Gemini Flash TTS voices, OpenAI TTS-1, and instant offline Device Neural narration",
                                badge = selectedVoiceEngine.label.uppercase(),
                                icon = Icons.Outlined.GraphicEq,
                                style = StudioGradientStyle.PRISM
                            )
                            StudioCard {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Neural Text-to-Speech", style = MaterialTheme.typography.titleMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CreativeVoiceEngine.entries.forEach { engineOption ->
                                        FilterChip(
                                            selected = selectedVoiceEngine == engineOption,
                                            onClick = { selectedVoiceEngine = engineOption },
                                            label = { Text(engineOption.label) },
                                            modifier = Modifier.testTag("creative_voice_engine_${engineOption.name.lowercase()}")
                                        )
                                    }
                                }
                                if (selectedVoiceEngine == CreativeVoiceEngine.GEMINI_NEURAL) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf("Natural", "Warm Storyteller", "Crisp Technical", "Energetic").forEach { style ->
                                            FilterChip(
                                                selected = ttsStyle == style,
                                                onClick = { ttsStyle = style },
                                                label = { Text(style) },
                                                modifier = Modifier.testTag("creative_tts_style_${style.lowercase().replace(' ', '_')}")
                                            )
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = ttsInput,
                                    onValueChange = { ttsInput = it },
                                    label = { Text("Narration Script") },
                                    minLines = 3,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("creative_tts_input")
                                )
                                val ttsNeedsNetwork = selectedVoiceEngine != CreativeVoiceEngine.DEVICE_NEURAL
                                Button(
                                    onClick = {
                                        onSynthesizeTts(
                                            ttsInput,
                                            ttsStyle,
                                            selectedVoiceEngine
                                        )
                                    },
                                    enabled = ttsInput.isNotBlank() &&
                                        opState !is CreativeOpState.Loading &&
                                        (!ttsNeedsNetwork || isOnline),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("creative_tts_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.VolumeUp, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (ttsNeedsNetwork && !isOnline) {
                                            "Offline — Switch to Device TTS"
                                        } else {
                                            "Synthesize Speech"
                                        }
                                    )
                                }

                                if (opState is CreativeOpState.AudioReady) {
                                    val isPlaying = playingFilePath == opState.filePath
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.GraphicEq,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (isPlaying) "Playing Clip" else "Clip Ready · Saved to Vault",
                                                    style = MaterialTheme.typography.titleSmall
                                                )
                                                Text(
                                                    text = File(opState.filePath).name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = { onTogglePlayAudio(opState.filePath) },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("creative_latest_audio_play_btn")
                                            ) {
                                                Icon(
                                                    imageVector = if (isPlaying) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                                    contentDescription = if (isPlaying) "Stop playback" else "Play audio"
                                                )
                                            }
                                            IconButton(
                                                onClick = { shareAssetFile(context, File(opState.filePath), "audio/wav", "Share Speech Clip") },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Outlined.Share, contentDescription = "Share audio")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    val transcribeCard: @Composable () -> Unit = {
                        StudioCard {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Speech Transcription", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Model: Gemini Multimodal Audio",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Button(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                            PackageManager.PERMISSION_GRANTED
                                        if (!granted) {
                                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        } else if (isRecordingMic) {
                                            transcriptSavedNotice = false
                                            onStopAndTranscribeMic()
                                        } else {
                                            transcriptSavedNotice = false
                                            onStartMic()
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("creative_mic_transcribe_btn")
                                ) {
                                    Icon(if (isRecordingMic) Icons.Outlined.Stop else Icons.Outlined.Mic, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isRecordingMic) "Stop & Transcribe" else "Record Microphone")
                                }
                                if (opState is CreativeOpState.TranscriptReady) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                text = opState.text,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        clipboard.setText(AnnotatedString(opState.text))
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.heightIn(min = 36.dp)
                                                ) {
                                                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                                    Spacer(Modifier.width(5.dp))
                                                    Text("Copy")
                                                }
                                                OutlinedButton(
                                                    onClick = { ttsInput = opState.text },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.heightIn(min = 36.dp)
                                                ) {
                                                    Icon(Icons.AutoMirrored.Outlined.VolumeUp, null, Modifier.size(16.dp))
                                                    Spacer(Modifier.width(5.dp))
                                                    Text("Send to TTS")
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        onSaveTranscript(opState.text)
                                                        transcriptSavedNotice = true
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 36.dp)
                                                        .testTag("creative_save_transcript_btn")
                                                ) {
                                                    Icon(Icons.Outlined.BookmarkAdd, null, Modifier.size(16.dp))
                                                    Spacer(Modifier.width(5.dp))
                                                    Text(if (transcriptSavedNotice) "Saved" else "Save to Vault")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                item {
                                    VibrantStudioHeroBanner(
                                        title = "Neural Voice & Audio",
                                        subtitle = "Natural Gemini speech synthesis and real-time microphone transcription.",
                                        badge = "SPEECH STUDIO",
                                        studioIconKind = StudioIconKind.VOICE_WAVE,
                                        style = StudioGradientStyle.AURORA
                                    )
                                }
                                item { ttsCard() }
                            }
                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                item { transcribeCard() }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            item {
                                VibrantStudioHeroBanner(
                                    title = "Neural Voice & Audio",
                                    subtitle = "Natural Gemini speech synthesis and real-time microphone transcription.",
                                    badge = "SPEECH STUDIO",
                                    studioIconKind = StudioIconKind.VOICE_WAVE,
                                    style = StudioGradientStyle.AURORA
                                )
                            }
                            item { ttsCard() }
                            item { transcribeCard() }
                        }
                    }
                }

                else -> {
                    val filteredAssets = remember(assets, vaultFilter) {
                        if (vaultFilter == "ALL") assets else assets.filter { it.mediaType.equals(vaultFilter, ignoreCase = true) }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    "ALL" to "All (${assets.size})",
                                    "IMAGE" to "Images",
                                    "AUDIO" to "Audio",
                                    "TRANSCRIPT" to "Transcripts"
                                ).forEach { (key, label) ->
                                    FilterChip(
                                        selected = vaultFilter == key,
                                        onClick = { vaultFilter = key },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag("vault_filter_${key.lowercase()}")
                                    )
                                }
                            }
                        }
                        if (filteredAssets.isEmpty()) {
                            item {
                                EmptyStudioState(
                                    icon = Icons.Outlined.Collections,
                                    title = if (assets.isEmpty()) "Asset Vault is Empty" else "No Matching Assets",
                                    subtitle = "Generated images, speech clips, and saved transcripts appear here for replay, remix, and export."
                                )
                            }
                        }
                        items(filteredAssets, key = { it.id }) { asset ->
                            val isPlaying = playingFilePath == asset.filePath
                            StudioCard(highlighted = isPlaying) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${asset.mediaType} · ${asset.title}", style = MaterialTheme.typography.titleSmall)
                                            Text(asset.modelId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    val file = File(asset.filePath)
                                                    val mime = when (asset.mediaType) {
                                                        "IMAGE" -> "image/png"
                                                        "AUDIO" -> "audio/wav"
                                                        else -> "text/plain"
                                                    }
                                                    if (file.exists()) {
                                                        shareAssetFile(context, file, mime, "Share ${asset.title}")
                                                    } else if (asset.mediaType == "TRANSCRIPT") {
                                                        val send = Intent(Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(Intent.EXTRA_TEXT, asset.prompt)
                                                        }
                                                        runCatching { context.startActivity(Intent.createChooser(send, "Share Transcript")) }
                                                    }
                                                },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Outlined.Share, "Share asset")
                                            }
                                            IconButton(
                                                onClick = { onDeleteAsset(asset.id) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Outlined.Delete, "Delete asset")
                                            }
                                        }
                                    }
                                    when {
                                        asset.mediaType == "IMAGE" && File(asset.filePath).exists() -> {
                                            AsyncImage(
                                                model = File(asset.filePath),
                                                contentDescription = asset.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(190.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        lightboxFilePath = asset.filePath
                                                        lightboxTitle = asset.title
                                                    }
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = { remixImageFromPath(asset.filePath) },
                                                    shape = RoundedCornerShape(999.dp)
                                                ) {
                                                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp))
                                                    Spacer(Modifier.width(5.dp))
                                                    Text("Remix")
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        lightboxFilePath = asset.filePath
                                                        lightboxTitle = asset.title
                                                    },
                                                    shape = RoundedCornerShape(999.dp)
                                                ) {
                                                    Icon(Icons.Outlined.ZoomIn, null, Modifier.size(16.dp))
                                                    Spacer(Modifier.width(5.dp))
                                                    Text("Inspect")
                                                }
                                            }
                                        }
                                        asset.mediaType == "AUDIO" -> {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Button(
                                                        onClick = { onTogglePlayAudio(asset.filePath) },
                                                        shape = RoundedCornerShape(999.dp),
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("vault_play_audio_${asset.id}")
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isPlaying) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                                            contentDescription = if (isPlaying) "Stop" else "Play",
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(Modifier.width(4.dp))
                                                        Text(if (isPlaying) "Stop" else "Play")
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = asset.prompt,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = File(asset.filePath).name,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontFamily = JetBrainsMonoFamily,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        else -> {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(asset.prompt, style = MaterialTheme.typography.bodySmall)
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedButton(
                                                            onClick = { clipboard.setText(AnnotatedString(asset.prompt)) },
                                                            shape = RoundedCornerShape(999.dp)
                                                        ) {
                                                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text("Copy")
                                                        }
                                                        OutlinedButton(
                                                            onClick = {
                                                                ttsInput = asset.prompt
                                                                activeTab = 1
                                                            },
                                                            shape = RoundedCornerShape(999.dp)
                                                        ) {
                                                            Icon(Icons.AutoMirrored.Outlined.VolumeUp, null, Modifier.size(16.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text("Speak in TTS")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    lightboxFilePath?.let { path ->
        Dialog(
            onDismissRequest = { lightboxFilePath = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = lightboxTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = SpaceGroteskFamily,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { lightboxFilePath = null },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Close Inspector", tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }

                        AsyncImage(
                            model = File(path),
                            contentDescription = lightboxTitle,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    lightboxFilePath = null
                                    remixImageFromPath(path)
                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 36.dp)
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Remix Image")
                            }
                            Button(
                                onClick = { shareAssetFile(context, File(path), "image/png", "Share Image") },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun shareAssetFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
    if (!file.exists()) return
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
