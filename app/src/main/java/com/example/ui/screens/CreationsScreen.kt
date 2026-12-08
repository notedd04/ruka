package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideogameAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.GameWindowActivity
import com.example.data.local.CreativeAssetEntity
import com.example.data.local.DevFileEntity
import com.example.data.local.MessageEntity
import com.example.engine.AioFormat
import com.example.engine.ArkCategory
import com.example.engine.ArkEngineBuilder
import com.example.engine.CreationLibraryHelper
import com.example.engine.StudioTier
import com.example.ui.components.CreationThumbnailStore
import com.example.ui.components.ProceduralCoverArt
import com.example.ui.components.extractPaletteFromHtml
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date

private enum class CreationFilter(val label: String) {
    ALL("All"),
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

    data class Interactive(
        override val stableKey: String,
        override val title: String,
        override val subtitle: String,
        override val timestampMillis: Long,
        override val filterBucket: CreationFilter,
        val categoryLabel: String,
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
    }

    data class CodeFile(
        override val stableKey: String,
        override val title: String,
        override val subtitle: String,
        override val timestampMillis: Long,
        val devFile: DevFileEntity
    ) : UnifiedCreationItem {
        override val filterBucket: CreationFilter = CreationFilter.CODE
    }
}

private fun bucketForCategory(category: ArkCategory): CreationFilter = when (category) {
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

private fun isRunnableFile(file: DevFileEntity): Boolean {
    val ext = file.path.substringAfterLast('.', "").lowercase()
    val lang = file.language.lowercase()
    return ext in setOf("aio", "html", "htm", "svg") ||
        lang in setOf("aio", "aio-ark", "html", "htm", "svg") ||
        AioFormat.isAioSource(file.content) ||
        file.content.contains("<!doctype html", ignoreCase = true) ||
        file.content.contains("<html", ignoreCase = true)
}

@Composable
fun CreationsScreen(
    devFiles: List<DevFileEntity>,
    creationMessages: List<MessageEntity>,
    creativeAssets: List<CreativeAssetEntity>,
    playingAudioPath: String?,
    onTogglePlayAudio: (String) -> Unit,
    onNewCreationPrompt: (String) -> Unit,
    onOpenInChatToImprove: (title: String, prompt: String) -> Unit,
    onEditInCodeStudio: (DevFileEntity) -> Unit,
    onSaveAndEditChatCreation: (title: String, language: String, rawSource: String) -> Unit,
    onOpenMediaForge: () -> Unit,
    onOpenCodeStudio: () -> Unit,
    onDeleteDevFile: (String) -> Unit,
    onDeleteCreativeAsset: (String) -> Unit,
    onOpenToolsSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedFilter by rememberSaveable { mutableStateOf(CreationFilter.ALL) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var resumeTick by remember { mutableIntStateOf(0) }
    var lightboxAsset by remember { mutableStateOf<CreativeAssetEntity?>(null) }
    var confirmDeleteDevFile by remember { mutableStateOf<DevFileEntity?>(null) }
    var confirmDeleteMedia by remember { mutableStateOf<CreativeAssetEntity?>(null) }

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
        key1 = devFiles,
        key2 = creationMessages,
        key3 = creativeAssets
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
                    out += UnifiedCreationItem.Interactive(
                        stableKey = "dev_${file.id}",
                        title = project.title.ifBlank { baseName },
                        subtitle = project.category.label,
                        timestampMillis = file.updatedAtMillis,
                        filterBucket = bucketForCategory(project.category),
                        categoryLabel = project.category.label,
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
                    out += UnifiedCreationItem.Interactive(
                        stableKey = "msg_${msg.id}_${idx}_${extracted.contentHash}",
                        title = project.title.ifBlank { "AIO Creation" },
                        subtitle = "${project.category.label} · From chat",
                        timestampMillis = msg.createdAtMillis,
                        filterBucket = bucketForCategory(project.category),
                        categoryLabel = project.category.label,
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

            out.sortedByDescending { it.timestampMillis }
        }
    }

    val filteredItems = remember(allItems, selectedFilter, searchQuery) {
        val q = searchQuery.trim()
        allItems.filter { item ->
            val matchesBucket = selectedFilter == CreationFilter.ALL || item.filterBucket == selectedFilter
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
            .background(if (tokens.isDark) Color(0xFF000000) else MaterialTheme.colorScheme.background)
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
                IconButton(
                    onClick = onOpenToolsSheet,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creations_tools_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Apps,
                        contentDescription = "All tools",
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

        // Single horizontal filter pill strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CreationFilter.entries.forEach { bucket ->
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
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("creations_new_btn")
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Build", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = onOpenMediaForge,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("creations_media_btn")
                        ) {
                            Icon(Icons.Outlined.Palette, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Media", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = onOpenCodeStudio,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("creations_code_btn")
                        ) {
                            Icon(Icons.Outlined.Code, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Editor", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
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
                            is UnifiedCreationItem.Interactive -> InteractiveCreationCard(
                                item = item,
                                resumeTick = resumeTick,
                                onLaunch = { launchInteractive(item) },
                                onImproveInChat = {
                                    onOpenInChatToImprove(
                                        item.title,
                                        "Improve \"${item.title}\" — polish visuals, responsiveness, sound, and fix any bugs while returning the complete working creation."
                                    )
                                },
                                onEditCode = {
                                    val existing = item.devFile
                                    if (existing != null) {
                                        onEditInCodeStudio(existing)
                                    } else {
                                        onSaveAndEditChatCreation(item.title, item.language, item.rawSource)
                                    }
                                },
                                onShare = { shareText("${item.title}.html", item.htmlContent) },
                                onDelete = item.devFile?.let { f -> { confirmDeleteDevFile = f } }
                            )
                            is UnifiedCreationItem.Media -> MediaCreationCard(
                                item = item,
                                isPlaying = playingAudioPath != null && playingAudioPath == item.asset.filePath,
                                onTogglePlay = { onTogglePlayAudio(item.asset.filePath) },
                                onOpenImage = { lightboxAsset = item.asset },
                                onSharePrompt = { shareText(item.title, item.asset.prompt.ifBlank { item.title }) },
                                onDelete = { confirmDeleteMedia = item.asset }
                            )
                            is UnifiedCreationItem.CodeFile -> CodeFileCreationRow(
                                item = item,
                                onOpen = { onEditInCodeStudio(item.devFile) },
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
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { lightboxAsset = null }) { Text("Close") }
                    }
                }
            }
        }
    }

    confirmDeleteDevFile?.let { file ->
        AlertDialog(
            onDismissRequest = { confirmDeleteDevFile = null },
            title = { Text("Delete saved creation?") },
            text = { Text("Removes \"${file.path.substringAfterLast('/')}\" from your saved files. Original chat messages are kept.") },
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
}

@Composable
private fun InteractiveCreationCard(
    item: UnifiedCreationItem.Interactive,
    resumeTick: Int,
    onLaunch: () -> Unit,
    onImproveInChat: () -> Unit,
    onEditCode: () -> Unit,
    onShare: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val context = LocalContext.current
    val tokens = LocalAioVisualTokens.current
    val palette = remember(item.contentHash, item.title, tokens.glowPrimary, tokens.glowSecondary) {
        extractPaletteFromHtml(item.htmlContent, item.title.hashCode(), tokens.glowPrimary, tokens.glowSecondary)
    }
    var thumb by remember(item.contentHash) { mutableStateOf<ImageBitmap?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(item.contentHash, resumeTick) {
        val loaded = withContext(Dispatchers.IO) {
            val f = CreationThumbnailStore.thumbFile(context, item.contentHash)
            if (f.exists() && f.length() > 512L) {
                runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
            } else null
        }
        if (loaded != null) thumb = loaded
    }

    val dateLabel = remember(item.timestampMillis) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.timestampMillis))
    }
    val sizeKb = remember(item.htmlContent) {
        (item.htmlContent.toByteArray(Charsets.UTF_8).size / 1024).coerceAtLeast(1)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (tokens.isDark) Color(0xFF0C101A) else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (tokens.isDark) 0.55f else 0.85f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("creations_card_${item.contentHash}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    .clickable(onClick = onLaunch)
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
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Subtle bottom readability gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.55f to Color.Transparent,
                                1.0f to Color(0xD9070A12)
                            )
                        )
                )

                // Quiet top-left category pill
                Surface(
                    color = Color(0xB3090D18),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val dotColor = when (item.tier) {
                            StudioTier.STUDIO -> Color(0xFF34D399)
                            StudioTier.POLISHED -> palette.accentPrimary
                            StudioTier.WORKING -> Color(0xFFFBBF24)
                            StudioTier.PROTOTYPE -> Color(0xFFF87171)
                            null -> if (bmp != null) Color(0xFF34D399) else palette.accentPrimary
                        }
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = item.categoryLabel,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.90f),
                            maxLines = 1
                        )
                    }
                }

                if (bmp != null) {
                    Surface(
                        color = Color(0xA6090D18),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "LIVE PREVIEW",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.sp,
                            color = Color(0xFF6EE7B7),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        fontFamily = SpaceGroteskFamily,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$dateLabel · $sizeKb KB${if (item.fromChatHistory) " · Chat" else ""}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val ctaBg = MaterialTheme.colorScheme.primary
                val ctaFg = if (ctaBg.luminance() > 0.56f) Color(0xFF060912) else MaterialTheme.colorScheme.onPrimary
                Button(
                    onClick = onLaunch,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ctaBg, contentColor = ctaFg),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("creations_play_${item.contentHash}")
                ) {
                    Icon(
                        imageVector = if (item.isPlayableGame) Icons.Default.PlayArrow else Icons.Outlined.OpenInFull,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (item.isPlayableGame) "Play" else "Open",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "More options for ${item.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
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
}

@Composable
private fun MediaCreationCard(
    item: UnifiedCreationItem.Media,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onOpenImage: () -> Unit,
    onSharePrompt: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    val isImage = item.asset.mediaType.equals("IMAGE", ignoreCase = true)
    val isAudio = item.asset.mediaType.equals("AUDIO", ignoreCase = true) ||
        item.asset.mediaType.equals("MUSIC", ignoreCase = true)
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

    val dateLabel = remember(item.timestampMillis) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.timestampMillis))
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (tokens.isDark) Color(0xFF0C101A) else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isImage && bmp != null) {
                Image(
                    bitmap = bmp!!,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                        .clickable(onClick = onOpenImage)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isImage || bmp == null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isAudio) Icons.Outlined.Audiotrack else Icons.Outlined.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.asset.mediaType} · $dateLabel",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (isAudio) {
                    FilledTonalButton(
                        onClick = onTogglePlay,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPlaying) "Pause" else "Play", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Asset options")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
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
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 28.dp),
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
