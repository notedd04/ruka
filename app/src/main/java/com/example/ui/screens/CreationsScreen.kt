package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.VideogameAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.GameWindowActivity
import com.example.R
import com.example.data.local.CreationCheckpointEntity
import com.example.data.local.CreativeAssetEntity
import com.example.data.local.DevFileEntity
import com.example.data.local.MessageEntity
import com.example.engine.AioFormat
import com.example.engine.ArkCategory
import com.example.engine.ArkEngineBuilder
import com.example.engine.AudioPlaybackState
import com.example.engine.CreationLibraryHelper
import com.example.engine.CreationRetentionManager
import com.example.engine.PendingRetentionCleanup
import com.example.engine.StudioTier
import com.example.ui.components.AppInstallWizardDialog
import com.example.ui.components.ArtifactCategory
import com.example.ui.components.ArtifactClassifier
import com.example.ui.components.ArtifactFallbackHandler
import com.example.ui.components.ArtifactViewRoute
import com.example.ui.components.ArtifactViewerResolver
import com.example.ui.components.CreationThumbnailStore
import com.example.ui.components.LocalExtendedVisuals
import com.example.ui.components.ProceduralCoverArt
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.ThumbnailLifecycleState
import com.example.ui.components.ThumbnailRenderer
import com.example.ui.components.TwinklingSparkleOverlay
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.components.extractPaletteFromHtml
import com.example.ui.components.subtleCardShine
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.aioFluidCardAura
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private enum class CreationFilter(val label: String) {
    ALL("All"),
    STARRED("Starred"),
    GAMES("Games"),
    APPS("Apps"),
    SITES_DOCS("Sites & Docs"),
    MEDIA("Media"),
    CODE("Code")
}

private sealed interface UnifiedCreationItem {
    val stableKey: String
    val title: String
    val subtitle: String
    val timestampMillis: Long
    val filterBucket: CreationFilter
    val starred: Boolean

    data class Interactive(
        override val stableKey: String,
        override val title: String,
        override val subtitle: String,
        override val timestampMillis: Long,
        override val filterBucket: CreationFilter,
        override val starred: Boolean,
        val categoryLabel: String,
        val artifactCategory: ArtifactCategory = ArtifactCategory.GENERAL_AIO,
        val isPlayableGame: Boolean,
        val contentHash: String,
        val htmlContent: String,
        val rawSource: String,
        val language: String,
        val tier: StudioTier?,
        val score: Int?,
        val devFile: DevFileEntity?,
        val fromChatHistory: Boolean
    ) : UnifiedCreationItem

    data class Media(
        override val stableKey: String,
        override val title: String,
        override val subtitle: String,
        override val timestampMillis: Long,
        val asset: CreativeAssetEntity
    ) : UnifiedCreationItem {
        override val filterBucket: CreationFilter = CreationFilter.MEDIA
        override val starred: Boolean = asset.isStarred
    }

    data class CodeFile(
        override val stableKey: String,
        override val title: String,
        override val subtitle: String,
        override val timestampMillis: Long,
        val devFile: DevFileEntity
    ) : UnifiedCreationItem {
        override val filterBucket: CreationFilter = CreationFilter.CODE
        override val starred: Boolean = devFile.isStarred
    }
}

private fun bucketForCategory(
    category: ArkCategory,
    artifactCategory: ArtifactCategory = ArtifactCategory.GENERAL_AIO
): CreationFilter {
    when (artifactCategory) {
        ArtifactCategory.WEBSITE,
        ArtifactCategory.DOCUMENT,
        ArtifactCategory.DIAGRAM -> return CreationFilter.SITES_DOCS
        ArtifactCategory.GAME,
        ArtifactCategory.THREE_D_MODEL -> return CreationFilter.GAMES
        else -> Unit
    }
    return when (category) {
        ArkCategory.GAME,
        ArkCategory.OPEN_WORLD,
        ArkCategory.VISUAL_NOVEL,
        ArkCategory.SIMULATION -> CreationFilter.GAMES
        ArkCategory.DOCUMENT,
        ArkCategory.PRESENTATION,
        ArkCategory.WEBSITE,
        ArkCategory.DIAGRAM,
        ArkCategory.DATA_VISUAL -> CreationFilter.SITES_DOCS
        ArkCategory.MINI_APP,
        ArkCategory.MUSIC_PLAYER,
        ArkCategory.AI_PLAYGROUND,
        ArkCategory.UTILITY_DASHBOARD,
        ArkCategory.PRODUCTION_APP,
        ArkCategory.QUIZ_FORM,
        ArkCategory.MOTION_GRAPHIC,
        ArkCategory.GEOMETRY -> CreationFilter.APPS
    }
}

private fun isRunnableFile(file: DevFileEntity): Boolean {
    val ext = file.path.substringAfterLast('.', "").lowercase()
    val lang = file.language.lowercase()
    return ext in setOf("aio", "html", "htm", "svg") ||
        lang in setOf("aio", "aio-ark", "html", "htm", "svg") ||
        AioFormat.isAioSource(file.content) ||
        file.content.contains("<!doctype html", ignoreCase = true) ||
        file.content.contains("<html", ignoreCase = true)
}

private data class SourceEditorState(
    val title: String,
    val language: String,
    val content: String,
    val devFile: DevFileEntity?
)

@Composable
fun CreationsScreen(
    devFiles: List<DevFileEntity>,
    creationMessages: List<MessageEntity>,
    creativeAssets: List<CreativeAssetEntity>,
    starredCreationIds: Set<String> = emptySet(),
    isOnline: Boolean = true,
    isSignedIn: Boolean = false,
    onBackupToDrive: (() -> Unit)? = null,
    unstarredRetentionDays: Int = 14,
    lastCleanupNotice: String? = null,
    pendingRetentionCleanup: PendingRetentionCleanup? = null,
    playingAudioPath: String?,
    onTogglePlayAudio: (String) -> Unit,
    audioPlaybackState: AudioPlaybackState = AudioPlaybackState(),
    onSeekAudio: (Int) -> Unit = {},
    checkpointsByCreationId: Map<String, List<CreationCheckpointEntity>> = emptyMap(),
    onRestoreCheckpoint: (CreationCheckpointEntity) -> Unit = {},
    onToggleStarInteractive: (title: String, language: String, rawSource: String, contentHash: String) -> Unit = { _, _, _, _ -> },
    onToggleStarAsset: (String) -> Unit = {},
    onToggleStarDevFile: (String) -> Unit = {},
    onConfirmPendingCleanup: () -> Unit = {},
    onKeepAllPendingCleanup: () -> Unit = {},
    onDismissPendingCleanup: () -> Unit = {},
    onCleanAllUnstarredNow: () -> Unit = {},
    onDismissCleanupNotice: () -> Unit = {},
    onNewCreationPrompt: (String) -> Unit,
    onOpenInChatToImprove: (title: String, language: String, rawSource: String, prompt: String) -> Unit,
    onSaveCodeChanges: (existingFile: DevFileEntity?, title: String, language: String, updatedContent: String) -> Unit,
    onOpenMediaForge: () -> Unit,
    onDeleteDevFile: (String) -> Unit,
    onDeleteCreativeAsset: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val thumbRevision by CreationThumbnailStore.thumbnailRevision.collectAsStateWithLifecycle()

    var selectedFilter by rememberSaveable { mutableStateOf(CreationFilter.ALL) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var resumeTick by remember { mutableIntStateOf(0) }
    var lightboxAsset by remember { mutableStateOf<CreativeAssetEntity?>(null) }
    var audioPlayerAsset by remember { mutableStateOf<CreativeAssetEntity?>(null) }
    var videoPlayerAsset by remember { mutableStateOf<CreativeAssetEntity?>(null) }
    var documentReaderAsset by remember { mutableStateOf<CreativeAssetEntity?>(null) }
    var historyItem by remember { mutableStateOf<UnifiedCreationItem.Interactive?>(null) }
    var sourceEditorState by remember { mutableStateOf<SourceEditorState?>(null) }
    var installWizardItem by remember { mutableStateOf<UnifiedCreationItem.Interactive?>(null) }
    var confirmDeleteDevFile by remember { mutableStateOf<DevFileEntity?>(null) }
    var confirmDeleteMedia by remember { mutableStateOf<CreativeAssetEntity?>(null) }
    var confirmCleanupAll by remember { mutableStateOf(false) }
    var showReviewExpiredDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Index and compile creation metadata off the main thread so tab switches never stutter
    val allItems by produceState<List<UnifiedCreationItem>>(
        initialValue = emptyList(),
        keys = arrayOf(devFiles, creationMessages, creativeAssets, starredCreationIds)
    ) {
        value = withContext(Dispatchers.Default) {
            val out = mutableListOf<UnifiedCreationItem>()
            val seenHashes = HashSet<String>()

            // 1. Saved dev files (auto-saved chat creations + Code Studio files)
            devFiles.sortedByDescending { it.updatedAtMillis }.forEach { file ->
                if (isRunnableFile(file)) {
                    val baseName = file.path.substringAfterLast('/')
                        .substringBeforeLast('.')
                        .replace('_', ' ')
                        .trim()
                        .ifBlank { "Untitled App" }
                    val langHint = file.language.ifBlank { file.path.substringAfterLast('.', "html") }
                    val project = runCatching {
                        ArkEngineBuilder.buildHtmlBundle(
                            kindRaw = "auto",
                            title = baseName,
                            subtitle = "",
                            rawCode = file.content,
                            langHint = langHint
                        )
                    }.getOrNull() ?: return@forEach
                    val hash = CreationThumbnailStore.contentHash(project.htmlContent)
                    if (!seenHashes.add(hash)) return@forEach
                    val playable = project.category == ArkCategory.GAME ||
                        project.category == ArkCategory.OPEN_WORLD ||
                        project.category == ArkCategory.SIMULATION
                    val starred = file.isStarred || ("creation_$hash" in starredCreationIds)
                    val classifiedCat = ArtifactClassifier.classify(
                        title = project.title.ifBlank { baseName },
                        arkCategory = project.category,
                        fileNameOrExt = file.path,
                        partialSource = project.htmlContent
                    ).category
                    out += UnifiedCreationItem.Interactive(
                        stableKey = "dev_${file.id}",
                        title = project.title.ifBlank { baseName },
                        subtitle = project.category.label,
                        timestampMillis = file.updatedAtMillis,
                        filterBucket = bucketForCategory(project.category, classifiedCat),
                        starred = starred,
                        categoryLabel = project.category.label,
                        artifactCategory = classifiedCat,
                        isPlayableGame = playable,
                        contentHash = hash,
                        htmlContent = project.htmlContent,
                        rawSource = file.content,
                        language = langHint,
                        tier = project.studioBar?.tier,
                        score = project.studioBar?.score,
                        devFile = file,
                        fromChatHistory = false
                    )
                } else {
                    val sizeKb = (file.content.length / 1024f).let { kb ->
                        if (kb < 1f) "${file.content.length} B" else "${"%.1f".format(kb)} KB"
                    }
                    out += UnifiedCreationItem.CodeFile(
                        stableKey = "code_${file.id}",
                        title = file.path.substringAfterLast('/'),
                        subtitle = "${file.language.uppercase()} · $sizeKb · ${file.path}",
                        timestampMillis = file.updatedAtMillis,
                        devFile = file
                    )
                }
            }

            // 2. Backfill historical creations authored inside older chats (deduplicated by compiled HTML hash)
            creationMessages.forEach { msg ->
                val extractedList = runCatching {
                    CreationLibraryHelper.extractCreationsFromMarkdown(msg.content)
                }.getOrDefault(emptyList())
                extractedList.forEachIndexed { idx, extracted ->
                    if (!seenHashes.add(extracted.contentHash)) return@forEachIndexed
                    val project = extracted.project
                    val playable = project.category == ArkCategory.GAME ||
                        project.category == ArkCategory.OPEN_WORLD ||
                        project.category == ArkCategory.SIMULATION
                    val starred = "creation_${extracted.contentHash}" in starredCreationIds
                    val classifiedCat = ArtifactClassifier.classify(
                        title = project.title,
                        arkCategory = project.category,
                        partialSource = project.htmlContent
                    ).category
                    out += UnifiedCreationItem.Interactive(
                        stableKey = "msg_${msg.id}_${idx}_${extracted.contentHash}",
                        title = project.title.ifBlank { "AIO Creation" },
                        subtitle = "${project.category.label} · From chat",
                        timestampMillis = msg.createdAtMillis,
                        filterBucket = bucketForCategory(project.category, classifiedCat),
                        starred = starred,
                        categoryLabel = project.category.label,
                        artifactCategory = classifiedCat,
                        isPlayableGame = playable,
                        contentHash = extracted.contentHash,
                        htmlContent = project.htmlContent,
                        rawSource = extracted.rawSource,
                        language = extracted.storageLanguage,
                        tier = project.studioBar?.tier,
                        score = project.studioBar?.score,
                        devFile = null,
                        fromChatHistory = true
                    )
                }
            }

            // 3. Generated images, audio, and video assets
            creativeAssets.forEach { asset ->
                out += UnifiedCreationItem.Media(
                    stableKey = "media_${asset.id}",
                    title = asset.title.ifBlank { asset.mediaType.lowercase().replaceFirstChar { it.uppercase() } },
                    subtitle = asset.prompt.ifBlank { asset.modelId },
                    timestampMillis = asset.createdAtMillis,
                    asset = asset
                )
            }

            out.sortedWith(compareByDescending<UnifiedCreationItem> { it.starred }.thenByDescending { it.timestampMillis })
        }
    }

    val filteredItems = remember(allItems, selectedFilter, searchQuery) {
        val q = searchQuery.trim()
        allItems.filter { item ->
            val matchesBucket = when (selectedFilter) {
                CreationFilter.ALL -> true
                CreationFilter.STARRED -> item.starred
                else -> item.filterBucket == selectedFilter
            }
            val matchesQuery = q.isEmpty() ||
                item.title.contains(q, ignoreCase = true) ||
                item.subtitle.contains(q, ignoreCase = true)
            matchesBucket && matchesQuery
        }
    }

    fun launchInteractive(item: UnifiedCreationItem.Interactive) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        runCatching {
            val htmlFile = CreationThumbnailStore.htmlFile(context, item.contentHash)
            val thumbFile = CreationThumbnailStore.thumbFile(context, item.contentHash)
            FileOutputStream(htmlFile).use { it.write(item.htmlContent.toByteArray(Charsets.UTF_8)) }
            val intent = Intent(context, GameWindowActivity::class.java).apply {
                data = Uri.parse("aio://app/${item.contentHash}")
                putExtra("EXTRA_GAME_PATH", htmlFile.absolutePath)
                putExtra("EXTRA_GAME_TITLE", item.title)
                putExtra("EXTRA_THUMB_PATH", thumbFile.absolutePath)
                putExtra("EXTRA_APP_HASH", item.contentHash)
                putExtra("EXTRA_ARTIFACT_CATEGORY", item.artifactCategory.name)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NEW_DOCUMENT or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                )
            }
            context.startActivity(intent)
        }
    }

    fun shareText(title: String, payload: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, payload)
        }
        runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share $title")) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("creations_screen")
    ) {
        // Calm, restrained top header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Creations",
                    fontFamily = SpaceGroteskFamily,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val countLabel = if (allItems.isEmpty()) {
                    "Games, apps, sites & media in one place"
                } else {
                    "${allItems.size} saved ${if (allItems.size == 1) "item" else "items"}"
                }
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isSignedIn && onBackupToDrive != null) {
                    IconButton(
                        onClick = onBackupToDrive,
                        enabled = isOnline,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("creations_drive_backup_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudUpload,
                            contentDescription = "Back up creations to Google Drive",
                            tint = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creations_search_toggle")
                ) {
                    Icon(
                        imageVector = if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                        contentDescription = if (searchOpen) "Close search" else "Search creations",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        AnimatedVisibility(visible = searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search games, apps, media, code...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .testTag("creations_search_input")
            )
        }

        // Single horizontal filter pill strip (LazyRow prevents right-edge clipping of "Sites & Docs")
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(CreationFilter.entries, key = { it.name }) { bucket ->
                val selected = selectedFilter == bucket
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { selectedFilter = bucket }
                        .testTag("creations_filter_${bucket.name.lowercase()}")
                ) {
                    Text(
                        text = bucket.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Studio Obsidian Showcase Header
                item(key = "creations_hero_showcase") {
                    VibrantStudioHeroBanner(
                        title = "Creations",
                        subtitle = "Launchable apps, sites, documents, audio, and saved builds",
                        badge = if (allItems.isEmpty()) "Ready" else "${allItems.size} saved",
                        studioIconKind = StudioIconKind.ARK,
                        style = StudioGradientStyle.AURORA
                    )
                }

                // Compact quick-action bar
                item(key = "quick_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onNewCreationPrompt("")
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("creations_new_btn")
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Build", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = {
                                onNewCreationPrompt("Build a 3D Three.js interactive game with dynamic lighting, procedural PBR materials, responsive mobile touch joystick controls, WebAudio SFX, HUD score, and start/restart flow.")
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.12f)
                                .height(48.dp)
                                .testTag("creations_3d_btn")
                        ) {
                            Icon(Icons.Outlined.VideogameAsset, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("3D Game", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = onOpenMediaForge,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("creations_media_btn")
                        ) {
                            Icon(Icons.Outlined.Palette, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Media", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                // Storage & Favourites retention strip
                item(key = "retention_warning_strip") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (unstarredRetentionDays > 0) {
                                        "Star favorites to save forever · Auto-cleanup ${unstarredRetentionDays}d"
                                    } else {
                                        "Star favorites to protect · Manual cleanup"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { confirmCleanupAll = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("creations_cleanup_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteSweep,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clean up", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                            }
                            if (pendingRetentionCleanup != null && !pendingRetentionCleanup.isEmpty) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.40f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "${pendingRetentionCleanup.totalItems} unstarred item${if (pendingRetentionCleanup.totalItems == 1) "" else "s"} older than ${pendingRetentionCleanup.retentionDays}d (${CreationRetentionManager.formatBytes(pendingRetentionCleanup.estimatedBytes)}) ready for cleanup. Star to keep forever or Export before deleting.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { showReviewExpiredDialog = true },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("creations_review_expired_btn")
                                        ) {
                                            Text("Review", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                            if (!lastCleanupNotice.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = lastCleanupNotice,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = onDismissCleanupNotice,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Dismiss notice",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (filteredItems.isEmpty()) {
                    item(key = "empty_state") {
                        CreationsEmptyState(
                            hasSearchOrFilter = searchQuery.isNotBlank() || selectedFilter != CreationFilter.ALL,
                            onResetFilter = {
                                searchQuery = ""
                                selectedFilter = CreationFilter.ALL
                            },
                            onStartGame = {
                                onNewCreationPrompt("Build a fast, playable arcade game with crisp touch controls, sound effects, score counter, and restart screen.")
                            },
                            onStartApp = {
                                onNewCreationPrompt("Build a clean, practical focus timer & daily task micro-app that saves data locally.")
                            },
                            onOpenMedia = onOpenMediaForge
                        )
                    }
                } else {
                    items(filteredItems, key = { it.stableKey }) { item ->
                        when (item) {
                            is UnifiedCreationItem.Interactive -> {
                                val keyId = item.devFile?.id ?: "creation_${item.contentHash}"
                                val itemCheckpoints = checkpointsByCreationId[keyId].orEmpty()
                                InteractiveCreationCard(
                                    item = item,
                                    resumeTick = resumeTick,
                                    thumbRevision = thumbRevision,
                                    checkpointCount = itemCheckpoints.size,
                                    onLaunch = { launchInteractive(item) },
                                    onToggleStar = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleStarInteractive(item.title, item.language, item.rawSource, item.contentHash)
                                    },
                                    onImproveInChat = {
                                        onOpenInChatToImprove(
                                            item.title,
                                            item.language,
                                            item.rawSource,
                                            "Improve \"${item.title}\" — polish visuals, responsiveness, sound, and fix any bugs while preserving everything that already works."
                                        )
                                    },
                                    onEditCode = {
                                        sourceEditorState = SourceEditorState(
                                            title = item.title,
                                            language = item.language,
                                            content = item.rawSource,
                                            devFile = item.devFile
                                        )
                                    },
                                    onShowHistory = { historyItem = item },
                                    onInstallApp = { installWizardItem = item },
                                    onShare = { shareText("${item.title}.html", item.htmlContent) },
                                    onDelete = item.devFile?.let { f -> { confirmDeleteDevFile = f } }
                                )
                            }
                            is UnifiedCreationItem.Media -> {
                                val route = ArtifactViewerResolver.resolveRoute(
                                    mimeType = "",
                                    fileNameOrExt = item.asset.filePath,
                                    mediaType = item.asset.mediaType
                                )
                                MediaCreationCard(
                                    item = item,
                                    isPlaying = playingAudioPath != null && playingAudioPath == item.asset.filePath,
                                    onOpen = {
                                        when (route) {
                                            ArtifactViewRoute.ImageLightbox -> lightboxAsset = item.asset
                                            ArtifactViewRoute.AudioPlayer -> {
                                                audioPlayerAsset = item.asset
                                                if (playingAudioPath != item.asset.filePath) {
                                                    onTogglePlayAudio(item.asset.filePath)
                                                }
                                            }
                                            ArtifactViewRoute.VideoPlayer -> videoPlayerAsset = item.asset
                                            ArtifactViewRoute.DocumentReader -> documentReaderAsset = item.asset
                                            ArtifactViewRoute.ExternalSystemChooser,
                                            ArtifactViewRoute.InteractiveWebApp -> ArtifactFallbackHandler.openExternalOrShare(
                                                context = context,
                                                filePath = item.asset.filePath,
                                                title = item.title
                                            )
                                        }
                                    },
                                    onTogglePlay = { onTogglePlayAudio(item.asset.filePath) },
                                    onToggleStar = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleStarAsset(item.asset.id)
                                    },
                                    onShareFile = {
                                        ArtifactFallbackHandler.openExternalOrShare(
                                            context = context,
                                            filePath = item.asset.filePath,
                                            title = item.title
                                        )
                                    },
                                    onSharePrompt = { shareText(item.title, item.asset.prompt.ifBlank { item.title }) },
                                    onDelete = { confirmDeleteMedia = item.asset }
                                )
                            }
                            is UnifiedCreationItem.CodeFile -> CodeFileCreationRow(
                                item = item,
                                onOpen = {
                                    sourceEditorState = SourceEditorState(
                                        title = item.title,
                                        language = item.devFile.language,
                                        content = item.devFile.content,
                                        devFile = item.devFile
                                    )
                                },
                                onShare = { shareText(item.title, item.devFile.content) },
                                onDelete = { confirmDeleteDevFile = item.devFile }
                            )
                        }
                    }
                }
            }
        }
    }

    // Lightbox dialog for generated images
    lightboxAsset?.let { asset ->
        Dialog(onDismissRequest = { lightboxAsset = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    var bmp by remember(asset.filePath) { mutableStateOf<ImageBitmap?>(null) }
                    LaunchedEffect(asset.filePath) {
                        bmp = withContext(Dispatchers.IO) {
                            val f = File(asset.filePath)
                            if (f.exists()) runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull() else null
                        }
                    }
                    bmp?.let { img ->
                        Image(
                            bitmap = img,
                            contentDescription = asset.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                    Text(
                        text = asset.title.ifBlank { "Generated Image" },
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily
                    )
                    if (asset.prompt.isNotBlank()) {
                        Text(
                            text = asset.prompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = {
                            ArtifactFallbackHandler.openExternalOrShare(context, asset.filePath, asset.title)
                        }) {
                            Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share / Open")
                        }
                        TextButton(onClick = { lightboxAsset = null }) { Text("Close") }
                    }
                }
            }
        }
    }

    // Interactive Audio Player dialog with seek bar, elapsed/duration readouts, and system share
    audioPlayerAsset?.let { asset ->
        val isThisPlaying = audioPlaybackState.filePath == asset.filePath && audioPlaybackState.isPlaying
        val isThisActive = audioPlaybackState.filePath == asset.filePath
        val durationMs = if (isThisActive && audioPlaybackState.durationMs > 0) audioPlaybackState.durationMs else 1
        val posMs = if (isThisActive) audioPlaybackState.positionMs.coerceIn(0, durationMs) else 0
        Dialog(onDismissRequest = { audioPlayerAsset = null }) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(14.dp))
                            .subtleCardShine(seedKey = asset.id)
                    ) {
                        ThumbnailRenderer(
                            category = ArtifactCategory.MUSIC_AUDIO,
                            lifecycleState = ThumbnailLifecycleState.FINAL,
                            seedKey = asset.title,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Text(
                        text = asset.title.ifBlank { "Generated Audio" },
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Slider(
                        value = posMs.toFloat() / durationMs.toFloat(),
                        onValueChange = { frac ->
                            if (isThisActive) {
                                onSeekAudio((frac * durationMs).toInt())
                            }
                        },
                        enabled = isThisActive
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatDurationMs(posMs) + " / " + formatDurationMs(durationMs),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(onClick = { onTogglePlayAudio(asset.filePath) }) {
                            Icon(
                                imageVector = if (isThisPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (isThisPlaying) "Pause" else "Play",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isThisPlaying) "Pause" else "Play")
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = {
                            ArtifactFallbackHandler.openExternalOrShare(context, asset.filePath, asset.title, "audio/*")
                        }) {
                            Text("Share Audio")
                        }
                        TextButton(onClick = { audioPlayerAsset = null }) { Text("Close") }
                    }
                }
            }
        }
    }

    // Native Video Player dialog with VideoView + MediaController + external fallback
    videoPlayerAsset?.let { asset ->
        Dialog(onDismissRequest = { videoPlayerAsset = null }) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val file = remember(asset.filePath) { File(asset.filePath) }
                    if (file.exists()) {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    setVideoPath(file.absolutePath)
                                    val mc = MediaController(ctx)
                                    mc.setAnchorView(this)
                                    setMediaController(mc)
                                    setOnPreparedListener { it.isLooping = true; start() }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            ThumbnailRenderer(
                                category = ArtifactCategory.VIDEO,
                                lifecycleState = ThumbnailLifecycleState.FALLBACK,
                                seedKey = asset.title,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Text(
                        text = asset.title.ifBlank { "Video" },
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = {
                            ArtifactFallbackHandler.openExternalOrShare(context, asset.filePath, asset.title, "video/*")
                        }) {
                            Text("Open in Video App")
                        }
                        TextButton(onClick = { videoPlayerAsset = null }) { Text("Close") }
                    }
                }
            }
        }
    }

    // Document / Transcript Reader modal
    documentReaderAsset?.let { asset ->
        val docText by produceState(initialValue = asset.prompt, key1 = asset.filePath) {
            value = withContext(Dispatchers.IO) {
                val f = File(asset.filePath)
                if (f.exists() && f.isFile) runCatching { f.readText() }.getOrDefault(asset.prompt)
                else asset.prompt
            }
        }
        AlertDialog(
            onDismissRequest = { documentReaderAsset = null },
            title = {
                Text(
                    text = asset.title.ifBlank { "Document" },
                    fontFamily = SpaceGroteskFamily,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = docText.ifBlank { "No readable text available." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { shareText(asset.title, docText) }) {
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { documentReaderAsset = null }) { Text("Close") }
            }
        )
    }

    // Version History & Rollback dialog for saved creations
    historyItem?.let { target ->
        val keyId = target.devFile?.id ?: "creation_${target.contentHash}"
        val versions = checkpointsByCreationId[keyId].orEmpty()
        AlertDialog(
            onDismissRequest = { historyItem = null },
            title = {
                Text(
                    text = "History · ${target.title}",
                    fontFamily = SpaceGroteskFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (versions.isEmpty()) {
                        Text(
                            text = "Future edits and repairs to this creation will appear here as rollback checkpoints.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        versions.forEach { cp ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "v${cp.versionNumber} · ${cp.note.ifBlank { cp.title }}",
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${cp.rawSource.length / 1024} KB · ${cp.language.uppercase()}",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            onRestoreCheckpoint(cp)
                                            historyItem = null
                                        }
                                    ) {
                                        Text("Restore")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { historyItem = null }) { Text("Done") }
            }
        )
    }

    if (showReviewExpiredDialog && pendingRetentionCleanup != null && !pendingRetentionCleanup.isEmpty) {
        val pending = pendingRetentionCleanup
        AlertDialog(
            onDismissRequest = { showReviewExpiredDialog = false },
            title = {
                Text(
                    text = "Review ${pending.totalItems} Unstarred Item${if (pending.totalItems == 1) "" else "s"}",
                    fontFamily = SpaceGroteskFamily
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "These unstarred creations are older than ${pending.retentionDays} days (${CreationRetentionManager.formatBytes(pending.estimatedBytes)}). Deleting is permanent and unrecoverable — Star any item to keep it forever, or Export it before deleting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    pending.expiredCreations.forEach { file ->
                        val title = file.path.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').ifBlank { "Creation" }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${file.language.uppercase()} · ${CreationRetentionManager.formatBytes(file.content.length.toLong())}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { shareText(file.path.substringAfterLast('/'), file.content) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = "Export $title", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onToggleStarDevFile(file.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.StarBorder, contentDescription = "Star $title to keep", tint = Color(0xFFFBBF24), modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                    pending.expiredMedia.forEach { asset ->
                        val title = asset.title.ifBlank { asset.mediaType }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(asset.mediaType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(
                                    onClick = { ArtifactFallbackHandler.openExternalOrShare(context, asset.filePath, title) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = "Export $title", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onToggleStarAsset(asset.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.StarBorder, contentDescription = "Star $title to keep", tint = Color(0xFFFBBF24), modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            onKeepAllPendingCleanup()
                            showReviewExpiredDialog = false
                        },
                        modifier = Modifier.testTag("creations_keep_all_expired_btn")
                    ) {
                        Text("Star All")
                    }
                    TextButton(
                        onClick = {
                            onConfirmPendingCleanup()
                            showReviewExpiredDialog = false
                        },
                        modifier = Modifier.testTag("creations_delete_expired_btn")
                    ) {
                        Text("Delete Unstarred", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showReviewExpiredDialog = false
                    onDismissPendingCleanup()
                }) { Text("Later") }
            }
        )
    }

    if (confirmCleanupAll) {
        AlertDialog(
            onDismissRequest = { confirmCleanupAll = false },
            title = { Text("Wipe unstarred creations?") },
            text = {
                Text("Unstarred creations and unstarred media files will be permanently deleted and cannot be recovered. Starred items remain saved in your library.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCleanupAll = false
                        onCleanAllUnstarredNow()
                    },
                    modifier = Modifier.testTag("creations_confirm_cleanup_btn")
                ) {
                    Text("Wipe unstarred", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanupAll = false }) { Text("Cancel") }
            }
        )
    }

    confirmDeleteDevFile?.let { file ->
        AlertDialog(
            onDismissRequest = { confirmDeleteDevFile = null },
            title = { Text("Delete saved creation?") },
            text = { Text("Removes \"${file.path.substringAfterLast('/')}\" permanently from your library.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteDevFile(file.id)
                    confirmDeleteDevFile = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDevFile = null }) { Text("Cancel") }
            }
        )
    }

    confirmDeleteMedia?.let { asset ->
        AlertDialog(
            onDismissRequest = { confirmDeleteMedia = null },
            title = { Text("Delete media asset?") },
            text = { Text("Permanently removes \"${asset.title.ifBlank { "this asset" }}\" from your device.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteCreativeAsset(asset.id)
                    confirmDeleteMedia = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteMedia = null }) { Text("Cancel") }
            }
        )
    }

    sourceEditorState?.let { editing ->
        var draftCode by remember(editing) { mutableStateOf(editing.content) }
        Dialog(
            onDismissRequest = { sourceEditorState = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = editing.title,
                                fontFamily = SpaceGroteskFamily,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${editing.language.uppercase()} · ${draftCode.lines().size} lines",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { sourceEditorState = null },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close editor")
                        }
                    }

                    OutlinedTextField(
                        value = draftCode,
                        onValueChange = { draftCode = it },
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("creations_inline_code_editor")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val title = editing.title
                                val lang = editing.language
                                sourceEditorState = null
                                onOpenInChatToImprove(
                                    title,
                                    lang,
                                    draftCode,
                                    "Improve \"$title\" — upgrade visuals, controls, audio, and fix any issues while preserving existing features."
                                )
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Improve")
                        }
                        Button(
                            onClick = {
                                onSaveCodeChanges(editing.devFile, editing.title, editing.language, draftCode)
                                Toast.makeText(context, "Saved changes", Toast.LENGTH_SHORT).show()
                                sourceEditorState = null
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("creations_save_code_btn")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }

    installWizardItem?.let { target ->
        AppInstallWizardDialog(
            initialTitle = target.title,
            contentHash = target.contentHash,
            compiledHtml = target.htmlContent,
            sourceThumbFile = CreationThumbnailStore.thumbFile(context, target.contentHash),
            onResultToast = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() },
            onDismiss = { installWizardItem = null }
        )
    }
}

/**
 * Pure zero-UI creation card for Creations gallery: large edge-to-edge 16:10 thumbnail
 * plus a single Star button in the top-right corner. Tap opens fullscreen; long-press reveals actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InteractiveCreationCard(
    item: UnifiedCreationItem.Interactive,
    resumeTick: Int,
    thumbRevision: Int,
    checkpointCount: Int = 0,
    onLaunch: () -> Unit,
    onToggleStar: () -> Unit,
    onImproveInChat: () -> Unit,
    onEditCode: () -> Unit,
    onShowHistory: () -> Unit,
    onInstallApp: () -> Unit,
    onShare: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current
    val palette = remember(item.contentHash, item.title, tokens.glowPrimary, tokens.glowSecondary) {
        extractPaletteFromHtml(item.htmlContent, item.title.hashCode(), tokens.glowPrimary, tokens.glowSecondary)
    }
    var thumb by remember(item.contentHash) { mutableStateOf<ImageBitmap?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbFile = remember(item.contentHash) { CreationThumbnailStore.thumbFile(context, item.contentHash) }

    LaunchedEffect(item.contentHash, resumeTick, thumbRevision) {
        val loaded = withContext(Dispatchers.IO) {
            if (thumbFile.exists() && thumbFile.length() > 512L) {
                runCatching { BitmapFactory.decodeFile(thumbFile.absolutePath)?.asImageBitmap() }.getOrNull()
            } else null
        }
        if (loaded != null) thumb = loaded
    }

    val cardShape = RoundedCornerShape(22.dp)
    val extendedVisuals = LocalExtendedVisuals.current
    Surface(
        shape = cardShape,
        color = palette.bgDeep,
        border = if (extendedVisuals) null else BorderStroke(
            1.dp,
            if (tokens.isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        shadowElevation = if (tokens.isDark) 8.dp else 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .aioFluidCardAura(
                cornerRadius = 22.dp,
                accentOverride = palette.accentPrimary,
                secondaryOverride = palette.accentSecondary,
                enabled = extendedVisuals,
                highlightLowerEdge = true
            )
            .testTag("creations_card_${item.contentHash}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(cardShape)
                .subtleCardShine(seedKey = item.contentHash)
                .semantics {
                    contentDescription = "Open ${item.title}. Long press for more options."
                }
                .combinedClickable(
                    onClick = onLaunch,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuExpanded = true
                    }
                )
        ) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = "${item.title} preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                ProceduralCoverArt(
                    title = item.title,
                    genre = item.categoryLabel,
                    palette = palette,
                    partialSource = item.htmlContent,
                    animated = true,
                    modifier = Modifier.fillMaxSize()
                )
                TwinklingSparkleOverlay(
                    active = true,
                    seedKey = item.contentHash,
                    accent = palette.accentPrimary,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Quick-install standalone APK / icon studio button (top-start)
            IconButton(
                onClick = onInstallApp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(48.dp)
                    .testTag("creations_install_${item.contentHash}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x7A070B14))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.InstallMobile,
                        contentDescription = "Install ${item.title} as standalone APK or shortcut",
                        tint = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Single top-right Star button (48dp touch target)
            IconButton(
                onClick = onToggleStar,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(48.dp)
                    .testTag("creations_star_${item.contentHash}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (item.starred) Color(0xCC181205) else Color(0x7A070B14))
                ) {
                    Icon(
                        imageVector = if (item.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (item.starred) "Remove star from ${item.title}" else "Star ${item.title} to keep permanently",
                        tint = if (item.starred) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 52.dp, end = 12.dp)
            ) {
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (item.starred) "Remove star" else "Star · Keep permanently") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (item.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = null,
                                tint = if (item.starred) Color(0xFFFBBF24) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleStar()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Install App · Sign APK") },
                        leadingIcon = { Icon(Icons.Outlined.InstallMobile, null) },
                        onClick = {
                            menuExpanded = false
                            onInstallApp()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Improve in Chat") },
                        leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null) },
                        onClick = {
                            menuExpanded = false
                            onImproveInChat()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit Code") },
                        leadingIcon = { Icon(Icons.Outlined.Code, null) },
                        onClick = {
                            menuExpanded = false
                            onEditCode()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (checkpointCount > 0) "Version history ($checkpointCount)" else "Version history") },
                        leadingIcon = { Icon(Icons.Outlined.History, null) },
                        onClick = {
                            menuExpanded = false
                            onShowHistory()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share HTML") },
                        leadingIcon = { Icon(Icons.Outlined.Share, null) },
                        onClick = {
                            menuExpanded = false
                            onShare()
                        }
                    )
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format(java.util.Locale.US, "%d:%02d", mins, secs)
}

/**
 * Zero-UI thumbnail card for generated Images, Videos, Audio, Documents, and external files:
 * large edge-to-edge 16:10 visual + single top-right Star button; tap opens dedicated viewer or external fallback.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCreationCard(
    item: UnifiedCreationItem.Media,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleStar: () -> Unit,
    onShareFile: () -> Unit,
    onSharePrompt: () -> Unit,
    onDelete: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current
    val isImage = item.asset.mediaType.equals("IMAGE", ignoreCase = true)
    val isAudio = item.asset.mediaType.equals("AUDIO", ignoreCase = true) ||
        item.asset.mediaType.equals("MUSIC", ignoreCase = true)
    val classification = remember(item.asset.id, item.asset.mediaType, item.asset.filePath, item.title) {
        ArtifactClassifier.classify(
            title = item.title,
            rawKind = item.asset.mediaType,
            fileNameOrExt = item.asset.filePath
        )
    }
    var bmp by remember(item.asset.filePath) { mutableStateOf<ImageBitmap?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }

    if (isImage) {
        LaunchedEffect(item.asset.filePath) {
            bmp = withContext(Dispatchers.IO) {
                val f = File(item.asset.filePath)
                if (f.exists()) runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull() else null
            }
        }
    }

    val palette = remember(item.asset.id, item.title, tokens.glowPrimary, tokens.glowSecondary) {
        extractPaletteFromHtml("", item.title.hashCode(), tokens.glowPrimary, tokens.glowSecondary)
    }

    val cardShape = RoundedCornerShape(22.dp)
    val extendedVisuals = LocalExtendedVisuals.current
    Surface(
        shape = cardShape,
        color = palette.bgDeep,
        border = if (extendedVisuals) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .aioFluidCardAura(
                cornerRadius = 22.dp,
                accentOverride = palette.accentPrimary,
                secondaryOverride = palette.accentSecondary,
                enabled = extendedVisuals,
                highlightLowerEdge = true
            )
            .testTag("creations_media_card_${item.asset.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(cardShape)
                .subtleCardShine(seedKey = item.asset.id)
                .semantics {
                    contentDescription = if (isAudio) "Open audio player for ${item.title}" else "Open ${item.title}"
                }
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuExpanded = true
                    }
                )
        ) {
            val loadedBmp = bmp
            if (isImage && loadedBmp != null) {
                Image(
                    bitmap = loadedBmp,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                ThumbnailRenderer(
                    category = classification.category,
                    lifecycleState = if (classification.isExternalOrUnsupported) ThumbnailLifecycleState.FALLBACK else ThumbnailLifecycleState.FINAL,
                    seedKey = item.title,
                    formatTag = classification.subtitle,
                    animated = !classification.isExternalOrUnsupported,
                    modifier = Modifier.fillMaxSize()
                )
            }

            IconButton(
                onClick = onToggleStar,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(48.dp)
                    .testTag("creations_media_star_${item.asset.id}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (item.starred) Color(0xCC181205) else Color(0x7A070B14))
                ) {
                    Icon(
                        imageVector = if (item.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (item.starred) "Remove star" else "Star to keep permanently",
                        tint = if (item.starred) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 52.dp, end = 12.dp)
            ) {
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(if (item.starred) "Remove star" else "Star · Keep permanently") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (item.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = null,
                                tint = if (item.starred) Color(0xFFFBBF24) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleStar()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isAudio) "Open Player" else "Open Viewer") },
                        leadingIcon = { Icon(if (isAudio) Icons.Outlined.Audiotrack else Icons.Outlined.OpenInNew, null) },
                        onClick = {
                            menuExpanded = false
                            onOpen()
                        }
                    )
                    if (isAudio) {
                        DropdownMenuItem(
                            text = { Text(if (isPlaying) "Stop Audio" else "Quick Play") },
                            leadingIcon = { Icon(if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null) },
                            onClick = {
                                menuExpanded = false
                                onTogglePlay()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Open / Share File") },
                        leadingIcon = { Icon(Icons.Outlined.Description, null) },
                        onClick = {
                            menuExpanded = false
                            onShareFile()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share Prompt") },
                        leadingIcon = { Icon(Icons.Outlined.Share, null) },
                        onClick = {
                            menuExpanded = false
                            onSharePrompt()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeFileCreationRow(
    item: UnifiedCreationItem.CodeFile,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (tokens.isDark) Color(0xFF0C101A) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "File options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Edit Code") },
                        leadingIcon = { Icon(Icons.Outlined.Code, null) },
                        onClick = {
                            menuExpanded = false
                            onOpen()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Outlined.Share, null) },
                        onClick = {
                            menuExpanded = false
                            onShare()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CreationsEmptyState(
    hasSearchOrFilter: Boolean,
    onResetFilter: () -> Unit,
    onStartGame: () -> Unit,
    onStartApp: () -> Unit,
    onOpenMedia: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    val surfaceBg = if (tokens.isDark) Color(0xFF0A0E18) else MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = surfaceBg,
        border = BorderStroke(
            1.dp,
            if (tokens.isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (hasSearchOrFilter) Icons.Outlined.Search else Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
                Text(
                    text = if (hasSearchOrFilter) "No matching creations" else "Nothing saved yet",
                    fontFamily = SpaceGroteskFamily,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (hasSearchOrFilter) {
                        "Try a different filter or search term."
                    } else {
                        "Everything AIO builds in Chat or Studio — games, apps, websites, decks, images & audio — appears here automatically."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
            if (hasSearchOrFilter) {
                OutlinedButton(onClick = onResetFilter, shape = RoundedCornerShape(12.dp)) {
                    Text("Show All")
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onStartGame,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("creations_empty_game_btn")
                    ) {
                        Icon(Icons.Outlined.VideogameAsset, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Create a Game")
                    }
                    OutlinedButton(
                        onClick = onStartApp,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("creations_empty_app_btn")
                    ) {
                        Icon(Icons.Outlined.Apps, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Create an App")
                    }
                    OutlinedButton(
                        onClick = onOpenMedia,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("creations_empty_media_btn")
                    ) {
                        Icon(Icons.Outlined.Image, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Generate Image or Voice")
                    }
                }
            }
        }
        }
    }
}
