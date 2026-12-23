package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.VideogameAsset
import com.example.engine.DuskBackgroundBuildStatus
import com.example.engine.FindingSeverity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.GameWindowActivity
import com.example.R
import com.example.data.local.CreationCheckpointEntity
import com.example.data.local.CreativeAssetEntity
import com.example.data.local.DeletedCreationTombstoneEntity
import com.example.data.local.DevFileEntity
import com.example.data.local.MessageEntity
import com.example.engine.AioFormat
import com.example.engine.CreationCategory
import com.example.engine.LegacyHtmlNormalizer
import com.example.engine.AudioPlaybackState
import com.example.engine.CreationLibraryHelper
import com.example.engine.CreationRetentionManager
import com.example.engine.PendingRetentionCleanup
import com.example.engine.StudioTier
import com.example.engine.VfsManifest
import com.example.ui.components.AppInstallWizardDialog
import com.example.ui.components.ArtifactCategory
import com.example.ui.components.ArtifactClassifier
import com.example.ui.components.ArtifactFallbackHandler
import com.example.ui.components.ArtifactViewRoute
import com.example.ui.components.ArtifactViewerResolver
import com.example.ui.components.CreationThumbnailStore
import com.example.ui.components.ProceduralCoverArt
import com.example.ui.components.ThumbnailLifecycleState
import com.example.ui.components.ThumbnailRenderer
import com.example.ui.components.extractPaletteFromHtml
import com.example.ui.components.subtleCardShine
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
        val fromChatHistory: Boolean,
        val projectId: String = "",
        val conversationId: String = "",
        val storageBackend: String = "",
        val movedToProjectId: String = "",
        val movedNote: String = "",
        val isManifestOnly: Boolean = false,
        val manifestRevision: Int = 1,
        val manifestSlug: String = "",
        val thumbFilePath: String = ""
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
    category: CreationCategory,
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
        CreationCategory.GAME,
        CreationCategory.OPEN_WORLD,
        CreationCategory.VISUAL_NOVEL,
        CreationCategory.SIMULATION -> CreationFilter.GAMES
        CreationCategory.DOCUMENT,
        CreationCategory.PRESENTATION,
        CreationCategory.WEBSITE,
        CreationCategory.DIAGRAM,
        CreationCategory.DATA_VISUAL -> CreationFilter.SITES_DOCS
        CreationCategory.MINI_APP,
        CreationCategory.MUSIC_PLAYER,
        CreationCategory.AI_PLAYGROUND,
        CreationCategory.UTILITY_DASHBOARD,
        CreationCategory.PRODUCTION_APP,
        CreationCategory.QUIZ_FORM,
        CreationCategory.MOTION_GRAPHIC,
        CreationCategory.GEOMETRY -> CreationFilter.APPS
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

private data class IndexedCreationsState(
    val items: List<UnifiedCreationItem> = emptyList(),
    val hasCompletedInitialLoad: Boolean = false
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
    canUndoCleanup: Boolean = false,
    onUndoCleanup: () -> Unit = {},
    showUnstarredDrafts: Boolean = false,
    onDismissCleanupNotice: () -> Unit = {},
    onNewCreationPrompt: (String) -> Unit,
    onOpenInChatToImprove: (title: String, language: String, rawSource: String, prompt: String) -> Unit,
    onSaveCodeChanges: (existingFile: DevFileEntity?, title: String, language: String, updatedContent: String) -> Unit,
    onOpenMediaForge: () -> Unit,
    onDeleteDevFile: (String) -> Unit,
    onDeleteCreativeAsset: (String) -> Unit,
    activeTombstones: List<DeletedCreationTombstoneEntity> = emptyList(),
    duskManifestsByProjectId: Map<String, VfsManifest> = emptyMap(),
    duskBuildStatus: DuskBackgroundBuildStatus? = null,
    onDeleteHistoricalCreation: (title: String, contentHash: String, projectId: String, conversationId: String) -> Unit = { _, _, _, _ -> },
    onOpenInDusk: (projectId: String) -> Unit = {},
    onRunDuskCheck: ((projectId: String) -> Unit)? = null,
    onBuildApkInCi: (projectId: String, title: String) -> Unit = { _, _ -> },
    modularMigrationNotice: String? = null,
    canUndoModularMigration: Boolean = false,
    onUndoModularMigration: () -> Unit = {},
    onDismissModularMigrationNotice: () -> Unit = {},
    onToggleFavoriteManifest: (String) -> Unit = {},
    onExportProjectAiop: (suspend (String) -> Pair<String, ByteArray>?)? = null,
    onExportProjectZip: (suspend (String) -> Pair<String, ByteArray>?)? = null,
    onResolveBundledHtml: (suspend (projectId: String, title: String) -> String?)? = null,
    onImportProjectAiopBytes: ((ByteArray) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val thumbRevision by CreationThumbnailStore.thumbnailRevision.collectAsStateWithLifecycle()

    var selectedFilter by rememberSaveable { mutableStateOf(CreationFilter.ALL) }
    var viewGridMode by rememberSaveable { mutableStateOf(false) }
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
    var confirmDeleteHistorical by remember { mutableStateOf<UnifiedCreationItem.Interactive?>(null) }
    var confirmDeleteMedia by remember { mutableStateOf<CreativeAssetEntity?>(null) }
    var confirmCleanupAll by remember { mutableStateOf(false) }
    var showReviewExpiredDialog by remember { mutableStateOf(false) }

    var fabMenuExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val importAiopLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && onImportProjectAiopBytes != null) {
            scope.launch(Dispatchers.IO) {
                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    onImportProjectAiopBytes(bytes)
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Could not read .aiop archive.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Preserve previous items across updates; deduplicate strictly by canonical projectId & suppress tombstoned items.
    var indexedState by remember { mutableStateOf(IndexedCreationsState()) }
    LaunchedEffect(
        devFiles,
        creationMessages,
        creativeAssets,
        starredCreationIds,
        showUnstarredDrafts,
        activeTombstones,
        duskManifestsByProjectId
    ) {
        val computed = withContext(Dispatchers.Default) {
            val out = mutableListOf<UnifiedCreationItem>()
            val seenHashes = HashSet<String>()
            val seenProjectKeys = HashSet<String>()

            val tombCreationIds = activeTombstones.map { it.creationId }.toHashSet()
            val tombProjectIds = activeTombstones.mapNotNull { it.projectId.takeIf(String::isNotBlank) }.toHashSet()
            val tombHashes = activeTombstones.mapNotNull { it.sourceHash.takeIf(String::isNotBlank) }.toHashSet()
            val tombConvIds = activeTombstones.mapNotNull { it.conversationId.takeIf(String::isNotBlank) }.toHashSet()

            // 1. Saved dev files (canonical latest revision per projectId)
            devFiles.sortedByDescending { it.updatedAtMillis }.forEach { file ->
                if (file.id in tombCreationIds) return@forEach
                if (file.projectId.isNotBlank() && file.projectId in tombProjectIds) return@forEach
                if (file.identityHash.isNotBlank() && file.identityHash in tombHashes) return@forEach

                val isApprovedOrStarred = file.isStarred || file.approvalState.equals("APPROVED", ignoreCase = true)
                if (!showUnstarredDrafts && !isApprovedOrStarred) return@forEach
                if (isRunnableFile(file)) {
                    val baseName = file.path.substringAfterLast('/')
                        .substringBeforeLast('.')
                        .replace('_', ' ')
                        .trim()
                        .ifBlank { "Untitled App" }
                    val langHint = file.language.ifBlank { file.path.substringAfterLast('.', "html") }
                    val project = runCatching {
                        LegacyHtmlNormalizer.buildLegacyBundle(
                            kindRaw = "auto",
                            title = baseName,
                            subtitle = "",
                            rawCode = file.content,
                            langHint = langHint
                        )
                    }.getOrNull() ?: return@forEach
                    val hash = CreationThumbnailStore.contentHash(project.htmlContent)
                    if (hash in tombHashes || "creation_$hash" in tombCreationIds) return@forEach

                    val projKey = file.projectId.takeIf { it.isNotBlank() }?.let { "proj:$it" }
                        ?: "title:${project.title.lowercase().trim()}:${file.workspaceId}"
                    val titleKey = "title:${project.title.lowercase().trim()}"
                    if (!seenHashes.add(hash)) return@forEach
                    if (!seenProjectKeys.add(projKey)) return@forEach
                    seenProjectKeys.add(titleKey)

                    val manifest = duskManifestsByProjectId[file.projectId]
                    val playable = project.category == CreationCategory.GAME ||
                        project.category == CreationCategory.OPEN_WORLD ||
                        project.category == CreationCategory.SIMULATION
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
                        fromChatHistory = false,
                        projectId = file.projectId,
                        storageBackend = manifest?.storageBackend.orEmpty(),
                        movedToProjectId = manifest?.movedToProjectId.orEmpty(),
                        movedNote = manifest?.movedNote.orEmpty()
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

            // 2. Historical creations authored in chats (newest first, collapsed per project/title, excluding tombstoned)
            creationMessages.sortedByDescending { it.createdAtMillis }.forEach { msg ->
                if (msg.conversationId in tombConvIds) return@forEach
                val derivedProjId = "proj_${msg.conversationId.takeLast(10).replace(Regex("[^A-Za-z0-9_-]"), "_")}"
                if (derivedProjId in tombProjectIds) return@forEach

                val extractedList = runCatching {
                    CreationLibraryHelper.extractCreationsFromMarkdown(msg.content)
                }.getOrDefault(emptyList())
                extractedList.forEachIndexed { idx, extracted ->
                    if (extracted.contentHash in tombHashes || "creation_${extracted.contentHash}" in tombCreationIds) {
                        return@forEachIndexed
                    }
                    val project = extracted.project
                    val projKey = "proj:$derivedProjId"
                    val titleKey = "title:${project.title.lowercase().trim()}"
                    if (!seenHashes.add(extracted.contentHash)) return@forEachIndexed
                    if (!seenProjectKeys.add(projKey) || !seenProjectKeys.add(titleKey)) return@forEachIndexed

                    val manifest = duskManifestsByProjectId[derivedProjId]
                    val playable = project.category == CreationCategory.GAME ||
                        project.category == CreationCategory.OPEN_WORLD ||
                        project.category == CreationCategory.SIMULATION
                    val starred = "creation_${extracted.contentHash}" in starredCreationIds
                    val classifiedCat = ArtifactClassifier.classify(
                        title = project.title,
                        arkCategory = project.category,
                        partialSource = project.htmlContent
                    ).category
                    val thumbAbs = manifest?.let {
                        val pRoot = File(context.filesDir, "dusk/projects/${it.slug}")
                        File(pRoot, it.thumbnailPath.ifBlank { ".aio/thumb.jpg" }).takeIf(File::exists)?.absolutePath
                    }.orEmpty()
                    out += UnifiedCreationItem.Interactive(
                        stableKey = "msg_${msg.id}_${idx}_${extracted.contentHash}",
                        title = project.title.ifBlank { "AIO Project" },
                        subtitle = "${project.category.label} · Chat build",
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
                        fromChatHistory = true,
                        projectId = derivedProjId,
                        conversationId = msg.conversationId,
                        storageBackend = manifest?.storageBackend.orEmpty(),
                        movedToProjectId = manifest?.movedToProjectId.orEmpty(),
                        movedNote = manifest?.movedNote.orEmpty(),
                        manifestRevision = manifest?.currentRevision ?: 1,
                        manifestSlug = manifest?.slug.orEmpty(),
                        thumbFilePath = thumbAbs
                    )
                }
            }

            // 2b. Manifest-driven projects not backed by legacy single-file entries
            duskManifestsByProjectId.values.sortedByDescending { it.updatedAtMillis }.forEach { manifest ->
                if (manifest.projectId in tombProjectIds) return@forEach
                val projKey = "proj:${manifest.projectId}"
                if (!seenProjectKeys.add(projKey)) return@forEach
                val kindLower = manifest.category.lowercase()
                val bucket = when {
                    "game" in kindLower || "3d" in kindLower || "sim" in kindLower -> CreationFilter.GAMES
                    "doc" in kindLower || "site" in kindLower || "web-site" in kindLower -> CreationFilter.SITES_DOCS
                    else -> CreationFilter.APPS
                }
                val isGame = bucket == CreationFilter.GAMES
                val artCat = if (isGame) ArtifactCategory.GAME else ArtifactCategory.GENERAL_AIO
                val pRoot = File(context.filesDir, "dusk/projects/${manifest.slug}")
                val thumbAbs = File(pRoot, manifest.thumbnailPath.ifBlank { ".aio/thumb.jpg" })
                    .takeIf(File::exists)?.absolutePath.orEmpty()
                val movedLabel = when {
                    manifest.status.equals("moved-on", true) || manifest.movedToProjectId.isNotBlank() ->
                        manifest.movedNote.ifBlank { "Moved on to r${manifest.currentRevision}" }
                    else -> ""
                }
                out += UnifiedCreationItem.Interactive(
                    stableKey = "manifest_${manifest.projectId}",
                    title = manifest.title.ifBlank { manifest.slug },
                    subtitle = "/projects/${manifest.slug} · r${manifest.currentRevision}",
                    timestampMillis = manifest.updatedAtMillis,
                    filterBucket = bucket,
                    starred = manifest.favorite,
                    categoryLabel = manifest.category.ifBlank { "project" },
                    artifactCategory = artCat,
                    isPlayableGame = isGame,
                    contentHash = manifest.projectId.hashCode().toUInt().toString(16),
                    htmlContent = "",
                    rawSource = "",
                    language = "project",
                    tier = null,
                    score = null,
                    devFile = null,
                    fromChatHistory = false,
                    projectId = manifest.projectId,
                    storageBackend = manifest.storageBackend,
                    movedToProjectId = manifest.movedToProjectId,
                    movedNote = movedLabel,
                    isManifestOnly = true,
                    manifestRevision = manifest.currentRevision,
                    manifestSlug = manifest.slug,
                    thumbFilePath = thumbAbs
                )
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
        indexedState = IndexedCreationsState(items = computed, hasCompletedInitialLoad = true)
    }

    val allItems = indexedState.items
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
            val thumbFile = item.thumbFilePath.takeIf { it.isNotBlank() }?.let(::File)
                ?: CreationThumbnailStore.thumbFile(context, item.contentHash)
            if (item.htmlContent.isNotBlank()) {
                FileOutputStream(htmlFile).use { it.write(item.htmlContent.toByteArray(Charsets.UTF_8)) }
            }
            val intent = Intent(context, GameWindowActivity::class.java).apply {
                data = if (item.projectId.isNotBlank()) {
                    Uri.parse("aio://project/${item.projectId}")
                } else {
                    Uri.parse("aio://app/${item.contentHash}")
                }
                if (item.htmlContent.isNotBlank()) {
                    putExtra("EXTRA_GAME_PATH", htmlFile.absolutePath)
                }
                if (item.projectId.isNotBlank()) {
                    putExtra("EXTRA_PROJECT_ID", item.projectId)
                }
                putExtra("EXTRA_GAME_TITLE", item.title)
                putExtra("EXTRA_THUMB_PATH", thumbFile.absolutePath)
                putExtra("EXTRA_APP_HASH", item.contentHash)
                putExtra("EXTRA_ARTIFACT_CATEGORY", item.artifactCategory.name)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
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

    fun shareArchive(
        projectId: String,
        exporter: (suspend (String) -> Pair<String, ByteArray>?)?,
        mimeType: String,
        errorText: String
    ) {
        if (exporter == null) return
        scope.launch {
            val pair = exporter(projectId)
            if (pair == null) {
                Toast.makeText(context, errorText, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val (fileName, bytes) = pair
            val outFile = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                File(dir, fileName).apply { writeBytes(bytes) }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(Intent.createChooser(intent, "Share $fileName")) }
        }
    }

    val hairlineThickness = with(LocalDensity.current) { 1f.toDp() }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("creations_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            Box {
                FloatingActionButton(
                    onClick = { fabMenuExpanded = true },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 2.dp,
                        pressedElevation = 4.dp
                    ),
                    modifier = Modifier.testTag("creations_fab_new")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "New project"
                    )
                }
                DropdownMenu(
                    expanded = fabMenuExpanded,
                    onDismissRequest = { fabMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("New Build") },
                        leadingIcon = { Icon(Icons.Outlined.Apps, contentDescription = null) },
                        onClick = {
                            fabMenuExpanded = false
                            onNewCreationPrompt("")
                        },
                        modifier = Modifier.testTag("creations_fab_menu_new_build")
                    )
                    DropdownMenuItem(
                        text = { Text("Media Forge") },
                        leadingIcon = { Icon(Icons.Outlined.Palette, contentDescription = null) },
                        onClick = {
                            fabMenuExpanded = false
                            onOpenMediaForge()
                        },
                        modifier = Modifier.testTag("creations_fab_menu_media_forge")
                    )
                    if (onImportProjectAiopBytes != null) {
                        DropdownMenuItem(
                            text = { Text("Import .aiop") },
                            leadingIcon = { Icon(Icons.Outlined.CloudUpload, contentDescription = null) },
                            onClick = {
                                fabMenuExpanded = false
                                importAiopLauncher.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier.testTag("projects_fab_menu_import_aiop")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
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
                    text = "Projects",
                    fontFamily = SpaceGroteskFamily,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val countLabel = if (allItems.isEmpty()) {
                    "Projects, games, apps, sites & media in one place"
                } else {
                    "${allItems.size} saved ${if (allItems.size == 1) "project" else "projects"}"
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
                val hasExpired = pendingRetentionCleanup != null && !pendingRetentionCleanup.isEmpty
                IconButton(
                    onClick = {
                        if (hasExpired) showReviewExpiredDialog = true else confirmCleanupAll = true
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creations_cleanup_btn")
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = if (hasExpired) "Review expired projects" else "Clean up unstarred projects",
                            tint = if (hasExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (hasExpired) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error)
                            )
                        }
                    }
                }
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
                            contentDescription = "Back up projects to Google Drive",
                            tint = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { viewGridMode = !viewGridMode },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creations_view_mode_toggle")
                ) {
                    Icon(
                        imageVector = if (viewGridMode) Icons.Outlined.ViewAgenda else Icons.Outlined.GridView,
                        contentDescription = if (viewGridMode) "Switch to list view" else "Switch to grid view",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                        contentDescription = if (searchOpen) "Close search" else "Search projects",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        AnimatedVisibility(visible = searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search projects, games, apps, media...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .testTag("creations_search_input")
            )
        }

        // Single horizontal filter pill strip
        val bucketCounts = remember(allItems) {
            CreationFilter.entries.associateWith { bucket ->
                when (bucket) {
                    CreationFilter.ALL -> allItems.size
                    CreationFilter.STARRED -> allItems.count { it.starred }
                    else -> allItems.count { it.filterBucket == bucket }
                }
            }
        }
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(CreationFilter.entries, key = { it.name }) { bucket ->
                val selected = selectedFilter == bucket
                val count = bucketCounts[bucket] ?: 0
                val chipText = if (count > 0) "${bucket.label} ($count)" else bucket.label
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = if (selected) null else BorderStroke(hairlineThickness, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedFilter = bucket }
                        .testTag("creations_filter_${bucket.name.lowercase()}")
                ) {
                    Text(
                        text = chipText,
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

        HorizontalDivider(
            thickness = hairlineThickness,
            color = MaterialTheme.colorScheme.outlineVariant
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (!indexedState.hasCompletedInitialLoad) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!modularMigrationNotice.isNullOrBlank()) {
                    item(key = "modular_migration_notice_banner") {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            border = BorderStroke(hairlineThickness, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = modularMigrationNotice,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (canUndoModularMigration) {
                                    TextButton(
                                        onClick = onUndoModularMigration,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("creations_undo_modular_migration_btn")
                                    ) {
                                        Text(stringResource(R.string.creations_undo_cleanup))
                                    }
                                }
                                IconButton(
                                    onClick = onDismissModularMigrationNotice,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Dismiss migration notice",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                if (!lastCleanupNotice.isNullOrBlank()) {
                    item(key = "cleanup_notice_banner") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(hairlineThickness, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = lastCleanupNotice,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (canUndoCleanup) {
                                    TextButton(
                                        onClick = onUndoCleanup,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("creations_undo_cleanup_btn")
                                    ) {
                                        Text(stringResource(R.string.creations_undo_cleanup))
                                    }
                                }
                                IconButton(
                                    onClick = onDismissCleanupNotice,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Dismiss notice",
                                        modifier = Modifier.size(16.dp)
                                    )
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
                            hairlineThickness = hairlineThickness
                        )
                    }
                } else if (viewGridMode) {
                    val rows = filteredItems.chunked(2)
                    items(rows, key = { pair -> pair.joinToString("_") { it.stableKey } }) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            pair.forEach { item ->
                                Box(modifier = Modifier.weight(1f)) {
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
                                                    when {
                                                        item.isManifestOnly && item.projectId.isNotBlank() ->
                                                            onToggleFavoriteManifest(item.projectId)
                                                        item.devFile != null ->
                                                            onToggleStarDevFile(item.devFile.id)
                                                        else ->
                                                            onToggleStarInteractive(item.title, item.language, item.rawSource, item.contentHash)
                                                    }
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
                                                onInstallApp = {
                                                    if (item.htmlContent.isNotBlank()) {
                                                        installWizardItem = item
                                                    } else if (item.projectId.isNotBlank() && onResolveBundledHtml != null) {
                                                        scope.launch {
                                                            val bundled = onResolveBundledHtml(item.projectId, item.title)
                                                            if (!bundled.isNullOrBlank()) {
                                                                installWizardItem = item.copy(htmlContent = bundled)
                                                            } else {
                                                                Toast.makeText(context, "Could not bundle project HTML for APK install.", Toast.LENGTH_SHORT).show()
                                                            }
                                                        }
                                                    }
                                                },
                                                onShare = {
                                                    if (item.htmlContent.isNotBlank()) {
                                                        shareText("${item.title}.html", item.htmlContent)
                                                    } else if (item.projectId.isNotBlank() && onResolveBundledHtml != null) {
                                                        scope.launch {
                                                            val bundled = onResolveBundledHtml(item.projectId, item.title)
                                                            if (!bundled.isNullOrBlank()) {
                                                                shareText("${item.title}.html", bundled)
                                                            } else {
                                                                Toast.makeText(context, "Could not bundle project HTML to share.", Toast.LENGTH_SHORT).show()
                                                            }
                                                        }
                                                    }
                                                },
                                                canInstallOrShareHtml = item.htmlContent.isNotBlank() || (item.projectId.isNotBlank() && onResolveBundledHtml != null),
                                                onExportAiop = item.projectId.takeIf { it.isNotBlank() && onExportProjectAiop != null }?.let { pid ->
                                                    { shareArchive(pid, onExportProjectAiop, "application/octet-stream", "Could not export .aiop archive.") }
                                                },
                                                onExportZip = item.projectId.takeIf { it.isNotBlank() && onExportProjectZip != null }?.let { pid ->
                                                    { shareArchive(pid, onExportProjectZip, "application/zip", "Could not export .zip archive.") }
                                                },
                                                onRunDuskCheck = item.projectId.takeIf { it.isNotBlank() && onRunDuskCheck != null }?.let { pid ->
                                                    { onRunDuskCheck?.invoke(pid) }
                                                },
                                                projectBuildStatus = duskBuildStatus?.takeIf { item.projectId.isNotBlank() && it.projectId == item.projectId },
                                                onOpenInDusk = item.projectId.takeIf { it.isNotBlank() }?.let { pid -> { onOpenInDusk(pid) } },
                                                onBuildApk = item.projectId.takeIf { it.isNotBlank() }?.let { pid -> { onBuildApkInCi(pid, item.title) } },
                                                onDelete = {
                                                    val df = item.devFile
                                                    if (df != null) {
                                                        confirmDeleteDevFile = df
                                                    } else {
                                                        confirmDeleteHistorical = item
                                                    }
                                                }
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
                                            onToggleStar = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onToggleStarDevFile(item.devFile.id)
                                            },
                                            onShare = { shareText(item.title, item.devFile.content) },
                                            onDelete = { confirmDeleteDevFile = item.devFile }
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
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
                                        when {
                                            item.isManifestOnly && item.projectId.isNotBlank() ->
                                                onToggleFavoriteManifest(item.projectId)
                                            item.devFile != null ->
                                                onToggleStarDevFile(item.devFile.id)
                                            else ->
                                                onToggleStarInteractive(item.title, item.language, item.rawSource, item.contentHash)
                                        }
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
                                    onInstallApp = {
                                        if (item.htmlContent.isNotBlank()) {
                                            installWizardItem = item
                                        } else if (item.projectId.isNotBlank() && onResolveBundledHtml != null) {
                                            scope.launch {
                                                val bundled = onResolveBundledHtml(item.projectId, item.title)
                                                if (!bundled.isNullOrBlank()) {
                                                    installWizardItem = item.copy(htmlContent = bundled)
                                                } else {
                                                    Toast.makeText(context, "Could not bundle project HTML for APK install.", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    },
                                    onShare = {
                                        if (item.htmlContent.isNotBlank()) {
                                            shareText("${item.title}.html", item.htmlContent)
                                        } else if (item.projectId.isNotBlank() && onResolveBundledHtml != null) {
                                            scope.launch {
                                                val bundled = onResolveBundledHtml(item.projectId, item.title)
                                                if (!bundled.isNullOrBlank()) {
                                                    shareText("${item.title}.html", bundled)
                                                } else {
                                                    Toast.makeText(context, "Could not bundle project HTML to share.", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    },
                                    canInstallOrShareHtml = item.htmlContent.isNotBlank() || (item.projectId.isNotBlank() && onResolveBundledHtml != null),
                                    onExportAiop = item.projectId.takeIf { it.isNotBlank() && onExportProjectAiop != null }?.let { pid ->
                                        { shareArchive(pid, onExportProjectAiop, "application/octet-stream", "Could not export .aiop archive.") }
                                    },
                                    onExportZip = item.projectId.takeIf { it.isNotBlank() && onExportProjectZip != null }?.let { pid ->
                                        { shareArchive(pid, onExportProjectZip, "application/zip", "Could not export .zip archive.") }
                                    },
                                    onRunDuskCheck = item.projectId.takeIf { it.isNotBlank() && onRunDuskCheck != null }?.let { pid ->
                                        { onRunDuskCheck?.invoke(pid) }
                                    },
                                    projectBuildStatus = duskBuildStatus?.takeIf { item.projectId.isNotBlank() && it.projectId == item.projectId },
                                    onOpenInDusk = item.projectId.takeIf { it.isNotBlank() }?.let { pid -> { onOpenInDusk(pid) } },
                                    onBuildApk = item.projectId.takeIf { it.isNotBlank() }?.let { pid -> { onBuildApkInCi(pid, item.title) } },
                                    onDelete = {
                                        val df = item.devFile
                                        if (df != null) {
                                            confirmDeleteDevFile = df
                                        } else {
                                            confirmDeleteHistorical = item
                                        }
                                    }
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
                                onToggleStar = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleStarDevFile(item.devFile.id)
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
            title = { Text("Wipe unstarred projects?") },
            text = {
                Text("Unstarred projects and unstarred media files will be removed. You can tap Undo in the banner before dismissing. Starred items remain saved in your library.")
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
            title = { Text("Delete saved project?") },
            text = { Text("Removes \"${file.path.substringAfterLast('/')}\" permanently from your library and Dusk workspace.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteDevFile(file.id)
                        confirmDeleteDevFile = null
                    },
                    modifier = Modifier.testTag("creations_confirm_delete_btn")
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDevFile = null }) { Text("Cancel") }
            }
        )
    }

    confirmDeleteHistorical?.let { hist ->
        AlertDialog(
            onDismissRequest = { confirmDeleteHistorical = null },
            title = { Text("Delete creation?") },
            text = { Text("Removes \"${hist.title}\" permanently from Projects and Dusk workspace.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteHistoricalCreation(hist.title, hist.contentHash, hist.projectId, hist.conversationId)
                        confirmDeleteHistorical = null
                    },
                    modifier = Modifier.testTag("creations_confirm_delete_hist_btn")
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteHistorical = null }) { Text("Cancel") }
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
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
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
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
                            shape = RoundedCornerShape(8.dp),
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
    canInstallOrShareHtml: Boolean = !item.isManifestOnly && item.htmlContent.isNotBlank(),
    onShare: () -> Unit,
    onExportAiop: (() -> Unit)? = null,
    onExportZip: (() -> Unit)? = null,
    onRunDuskCheck: (() -> Unit)? = null,
    projectBuildStatus: DuskBackgroundBuildStatus? = null,
    onOpenInDusk: (() -> Unit)? = null,
    onBuildApk: (() -> Unit)? = null,
    onDelete: (() -> Unit)?
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current
    val creationCategory = remember(item.artifactCategory) {
        when (item.artifactCategory) {
            ArtifactCategory.GAME -> CreationCategory.GAME
            ArtifactCategory.THREE_D_MODEL -> CreationCategory.OPEN_WORLD
            ArtifactCategory.MUSIC_AUDIO -> CreationCategory.MUSIC_PLAYER
            ArtifactCategory.WEBSITE -> CreationCategory.WEBSITE
            ArtifactCategory.DOCUMENT -> CreationCategory.DOCUMENT
            ArtifactCategory.STUDY_MATERIAL -> CreationCategory.QUIZ_FORM
            ArtifactCategory.ANIMATION_MOTION -> CreationCategory.MOTION_GRAPHIC
            ArtifactCategory.DIAGRAM -> CreationCategory.DIAGRAM
            else -> CreationCategory.MINI_APP
        }
    }
    val palette = remember(item.contentHash, creationCategory) {
        extractPaletteFromHtml(item.htmlContent, creationCategory)
    }
    var thumb by remember(item.contentHash, item.thumbFilePath) { mutableStateOf<ImageBitmap?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbFile = remember(item.contentHash, item.thumbFilePath) {
        item.thumbFilePath.takeIf { it.isNotBlank() }?.let(::File)
            ?: CreationThumbnailStore.thumbFile(context, item.contentHash)
    }

    LaunchedEffect(item.contentHash, item.thumbFilePath, resumeTick, thumbRevision) {
        val loaded = withContext(Dispatchers.IO) {
            if (thumbFile.exists() && thumbFile.length() > 512L) {
                runCatching { BitmapFactory.decodeFile(thumbFile.absolutePath)?.asImageBitmap() }.getOrNull()
            } else null
        }
        if (loaded != null) thumb = loaded
    }

    val cardShape = RoundedCornerShape(14.dp)
    val hairlineThickness = with(LocalDensity.current) { 1f.toDp() }
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(hairlineThickness, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("creations_card_${item.contentHash}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(cardShape)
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
                    category = creationCategory,
                    palette = palette,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Clear play affordance for games / 3D / motion so representation is unambiguous
            if (item.isPlayableGame ||
                item.artifactCategory == ArtifactCategory.GAME ||
                item.artifactCategory == ArtifactCategory.THREE_D_MODEL ||
                item.artifactCategory == ArtifactCategory.ANIMATION_MOTION
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC0C111B))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Play ${item.title}",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Quick action button (top-start): Install APK for standalone or bundleable multi-file apps
            if (canInstallOrShareHtml) {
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
                            .background(Color(0x990C111B))
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.InstallMobile,
                            contentDescription = "Install ${item.title} as standalone APK or shortcut",
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else if (onOpenInDusk != null) {
                IconButton(
                    onClick = onOpenInDusk,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(48.dp)
                        .testTag("creations_dusk_${item.contentHash}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0x990C111B))
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Code,
                            contentDescription = "Open ${item.title} in Dusk Explorer",
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            val badgeText = if (item.movedToProjectId.isNotBlank() || item.movedNote.isNotBlank() || item.storageBackend.isNotBlank() || projectBuildStatus != null) {
                val baseBadge = when {
                    item.movedNote.isNotBlank() -> item.movedNote
                    item.movedToProjectId.isNotBlank() -> "Moved on to r${item.manifestRevision}"
                    item.storageBackend.equals("google_drive", true) -> "Google Drive"
                    item.storageBackend.equals("dusk_local", true) -> "Dusk 4 GB"
                    item.storageBackend.isNotBlank() -> "GitHub"
                    else -> ""
                }
                val errCount = projectBuildStatus?.lastReport?.findings?.count { it.severity == FindingSeverity.ERROR } ?: 0
                val checkPassed = projectBuildStatus?.lastReport?.passed
                val checkSuffix = projectBuildStatus?.let { status ->
                    when {
                        status.isRunning -> "Checking ${status.progressPercent}%"
                        checkPassed == true -> "Checks OK"
                        checkPassed == false && errCount > 0 -> "$errCount error(s)"
                        !status.errorMessage.isNullOrBlank() -> "Check failed"
                        else -> ""
                    }
                }.orEmpty()
                listOf(baseBadge, checkSuffix).filter { it.isNotBlank() }.joinToString(" · ") to (checkPassed == false && errCount > 0)
            } else {
                "" to false
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color(0x99060912),
                                Color(0xE6060912)
                            )
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subLabel = listOfNotNull(
                            item.categoryLabel.takeIf { it.isNotBlank() },
                            badgeText.first.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (subLabel.isNotBlank()) {
                            Text(
                                text = subLabel,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = if (badgeText.second) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Top-right action strip: explicit overflow button (48dp) + Star button (48dp)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creations_more_${item.contentHash}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0x990C111B))
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "More actions for ${item.title}",
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creations_star_${item.contentHash}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (item.starred) Color(0xCC181205) else Color(0x990C111B))
                    ) {
                        Icon(
                            imageVector = if (item.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = if (item.starred) "Remove star from ${item.title}" else "Star ${item.title} to keep permanently",
                            tint = if (item.starred) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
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
                    if (canInstallOrShareHtml) {
                        DropdownMenuItem(
                            text = { Text("Install App · Sign APK") },
                            leadingIcon = { Icon(Icons.Outlined.InstallMobile, null) },
                            onClick = {
                                menuExpanded = false
                                onInstallApp()
                            }
                        )
                    }
                    if (onOpenInDusk != null) {
                        DropdownMenuItem(
                            text = { Text("Open in Dusk Explorer") },
                            leadingIcon = { Icon(Icons.Outlined.Code, null) },
                            onClick = {
                                menuExpanded = false
                                onOpenInDusk()
                            }
                        )
                    }
                    if (onRunDuskCheck != null) {
                        DropdownMenuItem(
                            text = { Text("Run Dusk Check") },
                            leadingIcon = { Icon(Icons.Outlined.Build, null) },
                            onClick = {
                                menuExpanded = false
                                onRunDuskCheck()
                            }
                        )
                    }
                    if (onExportZip != null) {
                        DropdownMenuItem(
                            text = { Text("Export .zip") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = {
                                menuExpanded = false
                                onExportZip()
                            }
                        )
                    }
                    if (onExportAiop != null) {
                        DropdownMenuItem(
                            text = { Text("Export .aiop") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = {
                                menuExpanded = false
                                onExportAiop()
                            }
                        )
                    }
                    if (onBuildApk != null) {
                        DropdownMenuItem(
                            text = { Text("Build APK (GitHub Actions)") },
                            leadingIcon = { Icon(Icons.Outlined.CloudUpload, null) },
                            onClick = {
                                menuExpanded = false
                                onBuildApk()
                            }
                        )
                    }
                    if (!item.isManifestOnly && item.rawSource.isNotBlank()) {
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
                    }
                    if (canInstallOrShareHtml) {
                        DropdownMenuItem(
                            text = { Text("Share HTML") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                    }
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                            modifier = Modifier.testTag("creations_delete_${item.contentHash}")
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

    val palette = remember(item.asset.id, isImage) {
        extractPaletteFromHtml("", if (isImage) CreationCategory.MOTION_GRAPHIC else CreationCategory.MUSIC_PLAYER)
    }

    val cardShape = RoundedCornerShape(14.dp)
    val hairlineThickness = with(LocalDensity.current) { 1f.toDp() }
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(hairlineThickness, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("creations_media_card_${item.asset.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(cardShape)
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

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creations_media_more_${item.asset.id}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0x7A070B14))
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "More actions for ${item.title}",
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier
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
                        leadingIcon = { Icon(if (isAudio) Icons.Outlined.Audiotrack else Icons.AutoMirrored.Outlined.OpenInNew, null) },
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
    onToggleStar: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val hairlineThickness = with(LocalDensity.current) { 1f.toDp() }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(hairlineThickness, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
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
                shape = RoundedCornerShape(8.dp),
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
            IconButton(
                onClick = onToggleStar,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("creations_code_star_${item.devFile.id}")
            ) {
                Icon(
                    imageVector = if (item.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (item.starred) "Remove star" else "Star file to keep permanently",
                    tint = if (item.starred) Color(0xFFFBBF24) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "File options")
                }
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
    hairlineThickness: Dp
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(hairlineThickness, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("creations_empty_state")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (hasSearchOrFilter) Icons.Outlined.Search else Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = if (hasSearchOrFilter) "No matching projects" else "No projects saved yet",
                fontFamily = SpaceGroteskFamily,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (hasSearchOrFilter) {
                    "Try a different filter or search term."
                } else {
                    "Tap + to start a new project, import .aiop, or generate media."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (hasSearchOrFilter) {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onResetFilter,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Show All")
                }
            }
        }
    }
}
