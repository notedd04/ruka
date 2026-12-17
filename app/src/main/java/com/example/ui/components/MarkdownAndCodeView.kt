package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.GroundingCitation
import com.example.engine.ArkEngineBuilder
import com.example.engine.ArkProject
import com.example.engine.AudioPlaybackState
import com.example.engine.DeviceActionHelper
import com.example.ui.theme.AioVisualTokens
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.GameWindowActivity
import com.example.core.AioContainer
import com.example.engine.AioSandboxVfs
import com.example.engine.AioToolRegistry
import com.example.engine.VfsManifest
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Visibility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class Bullet(val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class CodeFence(val language: String, val code: String) : MarkdownBlock
    data class MathBlock(val latex: String) : MarkdownBlock
    data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data class ImageBlock(val alt: String, val source: String) : MarkdownBlock
    data class AudioBlock(val title: String, val source: String) : MarkdownBlock
    data class DeviceActionBlock(val action: ParsedDeviceAction) : MarkdownBlock
    data class ChecklistBlock(val title: String, val items: List<String>) : MarkdownBlock
    data class FlashcardsBlock(val title: String, val cards: List<FlashcardPair>) : MarkdownBlock
    data class ArkBlock(val project: ArkProject, val rawSource: String) : MarkdownBlock
    data class StreamingDraftBlock(val info: StreamingDraftInfo) : MarkdownBlock
    data class StreamingActionBlock(val label: String) : MarkdownBlock
    data class DuskFileLink(
        val projectId: String,
        val relativePath: String,
        val lineCount: Int = 0,
        val language: String = "",
        val label: String = ""
    ) : MarkdownBlock
    data class AioAttachment(
        val projectId: String,
        val relativePath: String,
        val revision: Int = 0,
        val note: String = ""
    ) : MarkdownBlock
}

internal sealed interface ParsedDeviceAction {
    data class CalendarEvent(
        val title: String,
        val startIso: String?,
        val durationMinutes: Int,
        val location: String?,
        val description: String?
    ) : ParsedDeviceAction
    data class Alarm(
        val hour: Int,
        val minute: Int,
        val message: String?
    ) : ParsedDeviceAction
    data class Timer(
        val seconds: Int,
        val message: String?
    ) : ParsedDeviceAction
    data class GenericAction(
        val rawJson: String,
        val type: String,
        val title: String,
        val subtitle: String,
        val autoRun: Boolean = true
    ) : ParsedDeviceAction
}

internal data class FlashcardPair(
    val front: String,
    val back: String
)

@Composable
fun MarkdownMessageContent(
    markdown: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    isVerifying: Boolean = false,
    hideInlineDeviceActionCards: Boolean = false,
    suppressStreamingDraftCard: Boolean = false,
    starredCreationIds: Set<String> = emptySet(),
    onToggleStarCreation: (contentHash: String, title: String, rawSource: String) -> Unit = { _, _, _ -> },
    onOpenArkInStudio: (ArkProject) -> Unit = {},
    onOpenDuskFile: (projectId: String, relativePath: String) -> Unit = { _, _ -> },
    onSendFollowUp: (String) -> Unit = {},
    audioPlaybackState: AudioPlaybackState = AudioPlaybackState(),
    onTogglePlayAudio: (String) -> Unit = {},
    onSeekAudio: (Int) -> Unit = {}
) {
    val blocks = remember(markdown, isStreaming, isVerifying, suppressStreamingDraftCard) {
        parseMarkdownBlocks(markdown, isStreaming, isVerifying, suppressStreamingDraftCard)
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    Text(
                        text = buildInlineAnnotated(block.text),
                        style = style,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = buildInlineAnnotated(block.text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                is MarkdownBlock.Bullet -> {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = buildInlineAnnotated(block.text),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                is MarkdownBlock.Quote -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp)) {
                            Spacer(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = buildInlineAnnotated(block.text),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                is MarkdownBlock.CodeFence -> {
                    CodeBlockCard(
                        language = block.language,
                        code = block.code
                    )
                }
                is MarkdownBlock.MathBlock -> {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = block.latex,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }
                is MarkdownBlock.TableBlock -> {
                    MarkdownTableCard(headers = block.headers, rows = block.rows)
                }
                is MarkdownBlock.ImageBlock -> {
                    InlineArtworkCard(alt = block.alt, source = block.source)
                }
                is MarkdownBlock.AudioBlock -> {
                    InlineAudioPlayerCard(
                        title = block.title,
                        source = block.source,
                        playbackState = audioPlaybackState,
                        onTogglePlay = onTogglePlayAudio,
                        onSeek = onSeekAudio
                    )
                }
                is MarkdownBlock.DeviceActionBlock -> {
                    if (!hideInlineDeviceActionCards) {
                        DeviceActionCard(action = block.action)
                    }
                }
                is MarkdownBlock.ChecklistBlock -> {
                    InteractiveChecklistCard(title = block.title, items = block.items)
                }
                is MarkdownBlock.FlashcardsBlock -> {
                    InteractiveFlashcardDeckCard(title = block.title, cards = block.cards)
                }
                is MarkdownBlock.ArkBlock -> {
                    val contentHash = remember(block.project.htmlContent) {
                        CreationThumbnailStore.contentHash(block.project.htmlContent)
                    }
                    ArkInteractiveCard(
                        project = block.project,
                        onOpenInStudio = onOpenArkInStudio,
                        onFollowUp = onSendFollowUp,
                        isStarred = ("creation_$contentHash" in starredCreationIds),
                        rawSource = block.rawSource,
                        onToggleStar = onToggleStarCreation
                    )
                }
                is MarkdownBlock.StreamingDraftBlock -> {
                    DotMatrixDraftCard(
                        progressPercent = block.info.progressPercent,
                        draftTitle = block.info.title,
                        kindLabel = block.info.kindLabel,
                        isFinalizing = block.info.isFinalizing,
                        isVerifying = block.info.isVerifying,
                        categoryHint = block.info.category,
                        lifecycleHint = block.info.lifecycleState
                    )
                }
                is MarkdownBlock.StreamingActionBlock -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
                        )
                        Text(
                            text = block.label,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                is MarkdownBlock.DuskFileLink -> {
                    DuskFileLinkCard(
                        link = block,
                        onOpen = { onOpenDuskFile(block.projectId, block.relativePath) }
                    )
                }
                is MarkdownBlock.AioAttachment -> {
                    AioAttachmentCard(
                        attachment = block,
                        audioPlaybackState = audioPlaybackState,
                        onTogglePlayAudio = onTogglePlayAudio,
                        onSeekAudio = onSeekAudio,
                        onOpenFile = { onOpenDuskFile(block.projectId, block.relativePath) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DuskFileLinkCard(
    link: MarkdownBlock.DuskFileLink,
    onOpen: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .testTag("dusk_file_link_${link.relativePath}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (link.language in setOf("markdown", "text", "md")) {
                    Icons.Outlined.Description
                } else {
                    Icons.Outlined.Code
                },
                contentDescription = stringResource(R.string.dusk_open_file_badge),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = link.label.ifBlank { link.relativePath },
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (link.label.isNotBlank() && link.label != link.relativePath) add(link.relativePath)
                    if (link.lineCount > 0) add("${link.lineCount} lines")
                    if (link.language.isNotBlank()) add(link.language)
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(999.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.dusk_open_file_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AioAttachmentCard(
    attachment: MarkdownBlock.AioAttachment,
    audioPlaybackState: AudioPlaybackState,
    onTogglePlayAudio: (String) -> Unit,
    onSeekAudio: (Int) -> Unit,
    onOpenFile: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val container = remember(context) { runCatching { AioContainer.getInstance(context) }.getOrNull() }
    var manifest by remember(attachment.projectId) { mutableStateOf<VfsManifest?>(null) }
    var physicalFile by remember(attachment.projectId, attachment.relativePath) { mutableStateOf<File?>(null) }
    var previewText by remember(attachment.projectId, attachment.relativePath) { mutableStateOf<String?>(null) }
    var showCodeModal by remember { mutableStateOf(false) }

    LaunchedEffect(attachment.projectId, attachment.relativePath) {
        val vfs = container?.aioSandboxVfs ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            manifest = vfs.readManifest(attachment.projectId)
            val resolved = vfs.resolveFileForServing(attachment.projectId, attachment.relativePath)?.first
            physicalFile = resolved
        }
    }

    val relLower = attachment.relativePath.lowercase()
    val ext = relLower.substringAfterLast('.', "")
    when {
        relLower == AioSandboxVfs.MANIFEST_FILENAME || relLower.endsWith("/${AioSandboxVfs.MANIFEST_FILENAME}") -> {
            val title = manifest?.title?.ifBlank { null } ?: attachment.note.ifBlank { "AIO Project" }
            val rev = manifest?.currentRevision ?: attachment.revision.coerceAtLeast(1)
            val isMoved = manifest?.status == "moved-on" || !manifest?.movedToProjectId.isNullOrBlank()
            val initials = title.split(" ").filter { it.isNotBlank() }.take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }.ifBlank { "AI" }
            val hashHue = kotlin.math.abs(attachment.projectId.hashCode()) % 360
            val c1 = Color.hsl(hashHue.toFloat(), 0.62f, 0.44f)
            val c2 = Color.hsl(((hashHue + 42) % 360).toFloat(), 0.66f, 0.34f)
            val thumbFile = remember(manifest?.projectId, manifest?.thumbnailPath) {
                val m = manifest ?: return@remember null
                container?.aioSandboxVfs?.let { v ->
                    val root = v.projectDir(m.projectId, m.title)
                    File(root, m.thumbnailPath).takeIf { it.exists() && it.length() > 0L }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("aio_project_attachment_${attachment.projectId}")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.linearGradient(listOf(c1, c2))),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbFile != null) {
                                AsyncImage(
                                    model = thumbFile,
                                    contentDescription = title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = initials,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = SpaceGroteskFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    color = if (isMoved) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = if (isMoved) "Moved on to r$rev" else "r$rev",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isMoved) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "/projects/${manifest?.slug ?: attachment.projectId}/ · ${manifest?.category ?: "app"}",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val intent = Intent(context, GameWindowActivity::class.java).apply {
                                    putExtra("EXTRA_PROJECT_ID", attachment.projectId)
                                    putExtra("EXTRA_GAME_TITLE", title)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                runCatching { context.startActivity(intent) }
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("aio_attach_open_${attachment.projectId}")
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = "Open project", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open")
                        }
                        OutlinedButton(
                            onClick = onOpenFile,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("aio_attach_files_${attachment.projectId}")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = "Open files", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Files")
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val vfs = container?.aioSandboxVfs ?: return@launch
                                    val bytes = vfs.exportProjectAiop(attachment.projectId)
                                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                    val outF = File(dir, "${manifest?.slug ?: "project"}.aiop").apply { writeBytes(bytes) }
                                    runCatching {
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outF)
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/zip"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Share $title (.aiop)"))
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("aio_attach_share_${attachment.projectId}")
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = "Share project")
                        }
                    }
                }
            }
        }

        ext in setOf("png", "jpg", "jpeg", "webp", "gif") && physicalFile != null -> {
            InlineArtworkCard(
                alt = attachment.note.ifBlank { attachment.relativePath },
                source = physicalFile!!.absolutePath
            )
        }

        ext in setOf("wav", "mp3", "ogg", "m4a") && physicalFile != null -> {
            InlineAudioPlayerCard(
                title = attachment.note.ifBlank { attachment.relativePath.substringAfterLast('/') },
                source = physicalFile!!.absolutePath,
                playbackState = audioPlaybackState,
                onTogglePlay = onTogglePlayAudio,
                onSeek = onSeekAudio
            )
        }

        else -> {
            val revTag = attachment.revision.takeIf { it > 0 }?.let { "@r$it" }.orEmpty()
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenFile)
                    .testTag("aio_attach_file_${attachment.relativePath}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (ext in setOf("md", "txt", "json")) Icons.Outlined.Description else Icons.Outlined.Code,
                        contentDescription = attachment.relativePath,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = attachment.note.ifBlank { attachment.relativePath.substringAfterLast('/') } + revTag,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "/projects/${manifest?.slug ?: attachment.projectId}/${attachment.relativePath}",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (physicalFile != null && ext !in setOf("aiop", "zip")) {
                        IconButton(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    previewText = runCatching {
                                        physicalFile!!.readText().take(24_000)
                                    }.getOrNull()
                                    showCodeModal = previewText != null
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Visibility, contentDescription = "Preview file")
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.dusk_open_file_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCodeModal && previewText != null) {
        Dialog(onDismissRequest = { showCodeModal = false }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = attachment.relativePath,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { showCodeModal = false },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close preview")
                        }
                    }
                    CodeBlockCard(
                        language = ext.ifBlank { "text" },
                        code = previewText.orEmpty()
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineArtworkCard(
    alt: String,
    source: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var showLightbox by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var savedOnce by remember { mutableStateOf(false) }

    val localPath = remember(source) {
        when {
            source.startsWith("aio-media://") -> source.removePrefix("aio-media://")
            source.startsWith("file://") -> Uri.parse(source).path
            source.startsWith("/") -> source
            else -> null
        }
    }
    val localFile = remember(localPath) { localPath?.let { File(it) } }
    val modelForCoil: Any = remember(source, localFile) {
        if (localFile != null && localFile.exists()) localFile else source
    }

    StudioCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("inline_artwork_card")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 190.dp, max = 320.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable { showLightbox = true }
                    .testTag("artwork_preview_tap")
            ) {
                AsyncImage(
                    model = modelForCoil,
                    contentDescription = alt.ifBlank { "Generated artwork" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 190.dp, max = 320.dp)
                )
                Surface(
                    color = Color.Black.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ZoomIn,
                            contentDescription = "Expand image",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Tap to zoom",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        if (isSaving) return@OutlinedButton
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isSaving = true
                        scope.launch {
                            val ok = saveImageToMediaStoreZeroPerm(context, localFile, source)
                            isSaving = false
                            if (ok) {
                                savedOnce = true
                                Toast.makeText(context, "Saved to Pictures/AIO", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Unable to save image", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("artwork_save_btn")
                ) {
                    Icon(
                        imageVector = if (savedOnce) Icons.Outlined.Check else Icons.Outlined.Download,
                        contentDescription = "Save image to Photos",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (savedOnce) "Saved" else if (isSaving) "Saving…" else "Save")
                }

                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        shareArtwork(context, localFile, source)
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("artwork_share_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = "Share image",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }
        }
    }

    if (showLightbox) {
        Dialog(
            onDismissRequest = { showLightbox = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { showLightbox = false }
                    .padding(16.dp)
            ) {
                AsyncImage(
                    model = modelForCoil,
                    contentDescription = alt.ifBlank { "Generated artwork fullscreen" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = { showLightbox = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close preview",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

private suspend fun saveImageToMediaStoreZeroPerm(
    context: Context,
    localFile: File?,
    sourceUrl: String
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val bitmap: Bitmap = when {
            localFile != null && localFile.exists() -> BitmapFactory.decodeFile(localFile.absolutePath)
            sourceUrl.startsWith("http://") || sourceUrl.startsWith("https://") -> {
                java.net.URL(sourceUrl).openStream().use { BitmapFactory.decodeStream(it) }
            }
            else -> null
        } ?: return@withContext false

        val filename = "AIO_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AIO")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } ?: return@withContext false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    }.getOrDefault(false)
}

private fun shareArtwork(context: Context, localFile: File?, sourceUrl: String) {
    runCatching {
        if (localFile != null && localFile.exists()) {
            val exportFile = if (localFile.absolutePath.contains("creative_assets")) {
                localFile
            } else {
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                File(dir, localFile.name).also { dst -> localFile.copyTo(dst, overwrite = true) }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", exportFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Artwork"))
        } else if (sourceUrl.startsWith("http")) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, sourceUrl)
            }
            context.startActivity(Intent.createChooser(intent, "Share Artwork"))
        }
    }
}

@Composable
private fun InlineAudioPlayerCard(
    title: String,
    source: String,
    playbackState: AudioPlaybackState,
    onTogglePlay: (String) -> Unit,
    onSeek: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val localPath = remember(source) {
        when {
            source.startsWith("aio-audio://") -> source.removePrefix("aio-audio://")
            source.startsWith("file://") -> Uri.parse(source).path.orEmpty()
            else -> source
        }
    }
    val localFile = remember(localPath) { File(localPath) }
    val isCurrent = playbackState.filePath == localPath
    val isPlaying = isCurrent && playbackState.isPlaying
    val durationMs = if (isCurrent && playbackState.durationMs > 0) playbackState.durationMs else 0
    val positionMs = if (isCurrent) playbackState.positionMs.coerceIn(0, maxOf(durationMs, 1)) else 0

    fun formatMs(ms: Int): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
    }

    StudioCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("inline_audio_player_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (localFile.exists()) {
                            onTogglePlay(localPath)
                        } else {
                            Toast.makeText(context, "Audio file unavailable", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("inline_audio_play_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (isPlaying) "Pause audio" else "Play audio",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (localPath.contains("aio_song_")) Icons.Outlined.MusicNote else Icons.Outlined.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = title.ifBlank { "AIO Studio Audio" },
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = SpaceGroteskFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (durationMs > 0) {
                            "${formatMs(positionMs)} / ${formatMs(durationMs)}"
                        } else if (localFile.exists()) {
                            "Ready to play · Saved in Creations"
                        } else {
                            "Audio unavailable"
                        },
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        if (localFile.exists()) {
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", localFile)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "audio/wav"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share Audio"))
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("inline_audio_share_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = "Share audio",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (isCurrent && durationMs > 0) {
                Slider(
                    value = positionMs.toFloat(),
                    onValueChange = { onSeek(it.toInt()) },
                    valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inline_audio_seek_slider")
                )
            }
        }
    }
}

@Composable
private fun DeviceActionCard(
    action: ParsedDeviceAction,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var outcomeMessage by remember(action) { mutableStateOf<String?>(null) }
    var needsPermission by remember(action) { mutableStateOf<String?>(null) }
    val isSafeAutoExecuted = action is ParsedDeviceAction.GenericAction &&
        com.example.engine.DeviceActionHelper.isSafeForVoiceAutoRun(action.type)

    fun runActionNow() {
        val outcome = when (action) {
            is ParsedDeviceAction.GenericAction -> DeviceActionHelper.executeActionJson(
                context = context,
                rawJson = action.rawJson
            )
            is ParsedDeviceAction.CalendarEvent -> DeviceActionHelper.launchCalendarEvent(
                context = context,
                title = action.title,
                startIso = action.startIso,
                durationMinutes = action.durationMinutes,
                location = action.location,
                description = action.description
            )
            is ParsedDeviceAction.Alarm -> DeviceActionHelper.launchSetAlarm(
                context = context,
                hour = action.hour,
                minute = action.minute,
                message = action.message
            )
            is ParsedDeviceAction.Timer -> DeviceActionHelper.launchSetTimer(
                context = context,
                seconds = action.seconds,
                message = action.message
            )
        }
        needsPermission = outcome.requiredPermission
        outcomeMessage = outcome.summary
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            needsPermission = null
            runActionNow()
        } else {
            outcomeMessage = "Permission denied — enable it in App Settings to run this command."
        }
    }

    val (icon, title, subtitle, buttonLabel) = when (action) {
        is ParsedDeviceAction.GenericAction -> {
            val typeLower = action.type.lowercase().trim()
            val ic = when (typeLower) {
                "flashlight" -> Icons.Outlined.FlashlightOn
                "volume" -> Icons.AutoMirrored.Outlined.VolumeUp
                "play_music", "media_control", "media" -> Icons.Outlined.MusicNote
                "open_settings", "open_app_settings", "diagnose_app", "device_diagnostics" -> Icons.Outlined.Settings
                "open_app", "open_url", "open_play_store", "navigate_maps" -> Icons.AutoMirrored.Outlined.OpenInNew
                "search_web", "search_youtube" -> Icons.Outlined.Search
                "copy_text" -> Icons.Outlined.ContentCopy
                "share_text" -> Icons.Outlined.Share
                "send_email" -> Icons.Outlined.Email
                "draft_sms" -> Icons.Outlined.Sms
                "dial" -> Icons.Outlined.Phone
                else -> Icons.Outlined.PlayArrow
            }
            val btn = when {
                needsPermission != null -> "Allow & Run"
                typeLower == "flashlight" -> "Toggle"
                typeLower == "volume" -> "Adjust"
                typeLower == "play_music" || typeLower == "media_control" -> "Control"
                typeLower == "open_settings" || typeLower == "open_app_settings" -> "Open"
                typeLower == "copy_text" -> "Copy"
                typeLower == "share_text" -> "Share"
                else -> "Run"
            }
            listOf(ic, action.title, action.subtitle, btn)
        }
        is ParsedDeviceAction.CalendarEvent -> listOf(
            Icons.Outlined.Event,
            action.title.ifBlank { "Calendar Event" },
            buildString {
                if (!action.startIso.isNullOrBlank()) append(action.startIso.replace('T', ' '))
                else append("Starts next hour")
                append(" · ${action.durationMinutes} min")
                if (!action.location.isNullOrBlank()) append(" · ${action.location}")
            },
            "Add Event"
        )
        is ParsedDeviceAction.Alarm -> listOf(
            Icons.Outlined.Alarm,
            action.message?.ifBlank { null } ?: "Alarm",
            String.format(Locale.US, "Scheduled for %02d:%02d", action.hour.coerceIn(0, 23), action.minute.coerceIn(0, 59)),
            "Set Alarm"
        )
        is ParsedDeviceAction.Timer -> listOf(
            Icons.Outlined.Timer,
            action.message?.ifBlank { null } ?: "Countdown Timer",
            "Duration: ${DeviceActionHelper.formatDuration(action.seconds)}",
            "Start Timer"
        )
    }.let {
        Tuple4(
            it[0] as androidx.compose.ui.graphics.vector.ImageVector,
            it[1] as String,
            it[2] as String,
            it[3] as String
        )
    }

    StudioCard(
        highlighted = needsPermission != null,
        modifier = modifier.testTag("inline_device_action_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = SpaceGroteskFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = outcomeMessage ?: if (isSafeAutoExecuted) "Executed · Tap to run again" else "Tap to run device action",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (outcomeMessage != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 10.dp)
                )
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val pendingPerm = needsPermission
                        if (pendingPerm != null) {
                            permissionLauncher.launch(pendingPerm)
                        } else {
                            runActionNow()
                            val requested = needsPermission
                            if (requested != null) {
                                permissionLauncher.launch(requested)
                            }
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("launch_device_action_btn")
                ) {
                    Text(buttonLabel)
                }
            }
        }
    }
}

private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun InteractiveChecklistCard(
    title: String,
    items: List<String>,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val checkedMap = remember(items) { mutableStateMapOf<Int, Boolean>() }
    val doneCount = items.indices.count { checkedMap[it] == true }
    val progress by animateFloatAsState(
        targetValue = if (items.isEmpty()) 0f else doneCount.toFloat() / items.size.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "checklist_progress"
    )

    StudioCard(
        modifier = modifier.testTag("inline_checklist_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.TaskAlt, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(
                        text = title.ifBlank { "Checklist" },
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = SpaceGroteskFamily
                    )
                }
                Text(
                    text = "$doneCount/${items.size}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEachIndexed { idx, label ->
                    val checked = checkedMap[idx] == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                checkedMap[idx] = !checked
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("checklist_item_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(
                                    if (checked) MaterialTheme.colorScheme.primary
                                    else Color.Transparent
                                )
                                .border(
                                    width = 1.6.dp,
                                    color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (checked) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Done",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveFlashcardDeckCard(
    title: String,
    cards: List<FlashcardPair>,
    modifier: Modifier = Modifier
) {
    if (cards.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    var currentIndex by remember(cards) { mutableIntStateOf(0) }
    var isFlipped by remember(cards) { mutableStateOf(false) }

    val flipRotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "flashcard_flip"
    )
    val showingBack = flipRotation > 90f
    val card = cards[currentIndex.coerceIn(cards.indices)]

    StudioCard(
        modifier = modifier.testTag("inline_flashcards_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.School, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(
                        text = title.ifBlank { "Study Flashcards" },
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = SpaceGroteskFamily
                    )
                }
                Text(
                    text = "${currentIndex + 1} / ${cards.size}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Surface(
                color = if (showingBack) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                },
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (showingBack) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 136.dp)
                    .graphicsLayer {
                        rotationY = flipRotation
                        cameraDistance = 12f * density
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isFlipped = !isFlipped
                    }
                    .testTag("flashcard_flip_surface")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                        .graphicsLayer {
                            if (showingBack) rotationY = 180f
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Flip,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (showingBack) "ANSWER · TAP TO FLIP" else "QUESTION · TAP TO REVEAL",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = if (showingBack) card.back else card.front,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = SpaceGroteskFamily,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentIndex = if (currentIndex == 0) cards.lastIndex else currentIndex - 1
                        isFlipped = false
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Previous flashcard")
                }
                Text(
                    text = if (showingBack) "Answer" else "Prompt",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentIndex = (currentIndex + 1) % cards.size
                        isFlipped = false
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "Next flashcard")
                }
            }
        }
    }
}

@Composable
fun CodeBlockCard(
    language: String,
    code: String,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }

    val tokens = LocalAioVisualTokens.current
    Surface(
        color = tokens.codeSurface,
        border = BorderStroke(1.dp, tokens.glassBorderBottom),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.codeHeaderSurface)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "code" }.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = Color(0xFF94A3B8)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (copied) tokens.glowPrimary.copy(alpha = 0.28f) else tokens.glassSurfaceElevated,
                        border = BorderStroke(1.dp, if (copied) tokens.highlightRim else tokens.glassBorderBottom),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                clipboard.setText(AnnotatedString(code))
                                copied = true
                            }
                            .testTag("copy_code_block_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_content),
                                tint = if (copied) tokens.highlightRim else Color(0xFFCBD5E1),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (copied) "Copied" else "Copy",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (copied) tokens.highlightRim else Color(0xFFCBD5E1)
                            )
                        }
                    }
                }
            }
            Text(
                text = highlightCodeAnnotated(code, tokens),
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            )
        }
    }
}

@Composable
private fun MarkdownTableCard(headers: List<String>, rows: List<List<String>>) {
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800L)
            copied = false
        }
    }

    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
    val colMinWidth = if (colCount <= 2) 128.dp else 96.dp
    val colMaxWidth = if (colCount <= 2) 240.dp else 196.dp

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("markdown_table_card")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "TABLE · ${rows.size} rows",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val tsv = buildString {
                            if (headers.isNotEmpty()) appendLine(headers.joinToString("\t"))
                            rows.forEach { appendLine(it.joinToString("\t")) }
                        }.trim()
                        clipboard.setText(AnnotatedString(tsv))
                        copied = true
                    },
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.testTag("copy_table_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_content),
                            tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                if (headers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        headers.forEach { cell ->
                            Text(
                                text = cell,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.widthIn(min = colMinWidth, max = colMaxWidth)
                            )
                        }
                    }
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                rows.forEachIndexed { rowIdx, row ->
                    val rowBg = if (rowIdx % 2 == 1) {
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f)
                    } else {
                        Color.Transparent
                    }
                    Row(
                        modifier = Modifier
                            .background(rowBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        for (idx in 0 until colCount) {
                            Text(
                                text = row.getOrElse(idx) { "" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.widthIn(min = colMinWidth, max = colMaxWidth)
                            )
                        }
                    }
                    if (rowIdx < rows.lastIndex) {
                        androidx.compose.material3.HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CitationsChipRow(
    citations: List<GroundingCitation>,
    modifier: Modifier = Modifier
) {
    if (citations.isEmpty()) return
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(
                imageVector = Icons.Outlined.Public,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Sources (${citations.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            citations.forEachIndexed { idx, c ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            if (c.url.startsWith("http")) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.url)))
                                }
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = c.title.take(28),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = "Open source URL",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

fun parseCitationsJson(raw: String): List<GroundingCitation> = try {
    val arr = JSONArray(raw)
    (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        GroundingCitation(o.optString("title", "Source"), o.optString("url", ""))
    }
} catch (_: Exception) {
    emptyList()
}

private fun tryParseSpecialFence(lang: String, rawBody: String): MarkdownBlock? {
    val cleanLang = lang.lowercase().trim()
    val trimmed = rawBody.trim()
    if (trimmed.isBlank()) return null

    // Auto-detect JSON action blocks (e.g. flashlight, media, settings, etc.)
    if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
        val parsedAction = runCatching {
            val obj = org.json.JSONObject(trimmed)
            val type = obj.optString("type").lowercase()
            when (type) {
                "flashlight" -> {
                    val st = obj.optString("state", "toggle").uppercase()
                    MarkdownBlock.DeviceActionBlock(
                        ParsedDeviceAction.GenericAction(
                            rawJson = trimmed,
                            type = "flashlight",
                            title = "Flashlight Hardware",
                            subtitle = "State: $st",
                            autoRun = true
                        )
                    )
                }
                "volume" -> {
                    val dir = obj.optString("direction", "up").uppercase()
                    MarkdownBlock.DeviceActionBlock(
                        ParsedDeviceAction.GenericAction(
                            rawJson = trimmed,
                            type = "volume",
                            title = "Volume Control",
                            subtitle = "Direction: $dir",
                            autoRun = true
                        )
                    )
                }
                "play_music", "media_control", "media" -> {
                    val q = obj.optString("query", obj.optString("command", "Control media"))
                    MarkdownBlock.DeviceActionBlock(
                        ParsedDeviceAction.GenericAction(
                            rawJson = trimmed,
                            type = "play_music",
                            title = "Media Playback",
                            subtitle = q,
                            autoRun = true
                        )
                    )
                }
                "open_settings" -> {
                    val sec = obj.optString("section", "main")
                    MarkdownBlock.DeviceActionBlock(
                        ParsedDeviceAction.GenericAction(
                            rawJson = trimmed,
                            type = "open_settings",
                            title = "System Settings",
                            subtitle = "Section: $sec",
                            autoRun = true
                        )
                    )
                }
                "open_app", "open_app_settings", "diagnose_app", "device_diagnostics", "search_web", "search_youtube", "open_url", "navigate_maps", "open_play_store", "copy_text", "share_text", "send_email", "draft_sms", "dial" -> {
                    MarkdownBlock.DeviceActionBlock(
                        ParsedDeviceAction.GenericAction(
                            rawJson = trimmed,
                            type = type,
                            title = "Device Action: ${type.replaceFirstChar { it.uppercase() }}",
                            subtitle = obj.optString("query", obj.optString("app", obj.optString("url", ""))),
                            autoRun = true
                        )
                    )
                }
                "add_calendar_event" -> {
                    MarkdownBlock.DeviceActionBlock(
                        ParsedDeviceAction.CalendarEvent(
                            title = obj.optString("title", "Event"),
                            startIso = obj.optString("startIso").takeIf { it.isNotBlank() },
                            durationMinutes = obj.optInt("durationMinutes", 60),
                            location = obj.optString("location").takeIf { it.isNotBlank() },
                            description = obj.optString("description").takeIf { it.isNotBlank() }
                        )
                    )
                }
                "set_alarm" -> {
                    MarkdownBlock.DeviceActionBlock(
                        ParsedDeviceAction.Alarm(
                            hour = obj.optInt("hour", 7),
                            minute = obj.optInt("minute", 0),
                            message = obj.optString("message").takeIf { it.isNotBlank() }
                        )
                    )
                }
                "set_timer" -> {
                    MarkdownBlock.DeviceActionBlock(
                        ParsedDeviceAction.Timer(
                            seconds = obj.optInt("seconds", 300),
                            message = obj.optString("message").takeIf { it.isNotBlank() }
                        )
                    )
                }
                else -> null
            }
        }.getOrNull()
        if (parsedAction != null) return parsedAction
    }

    // Restore interactive aio-widget (checklist / flashcards) parsing
    if ((cleanLang == "aio-widget" || cleanLang == "widget" || cleanLang == "json") && trimmed.startsWith("{") && trimmed.endsWith("}")) {
        val widgetBlock = runCatching {
            val obj = JSONObject(trimmed)
            when (obj.optString("type").lowercase().trim()) {
                "checklist" -> {
                    val arr = obj.optJSONArray("items") ?: JSONArray()
                    val items = (0 until arr.length()).mapNotNull { i ->
                        arr.optString(i, "").trim().takeIf { it.isNotBlank() }
                    }
                    if (items.isNotEmpty()) {
                        MarkdownBlock.ChecklistBlock(
                            title = obj.optString("title", "Checklist"),
                            items = items
                        )
                    } else null
                }
                "flashcards" -> {
                    val arr = obj.optJSONArray("cards") ?: JSONArray()
                    val cards = (0 until arr.length()).mapNotNull { i ->
                        val c = arr.optJSONObject(i) ?: return@mapNotNull null
                        val f = c.optString("front", "").trim()
                        val b = c.optString("back", "").trim()
                        if (f.isNotBlank() && b.isNotBlank()) FlashcardPair(f, b) else null
                    }
                    if (cards.isNotEmpty()) {
                        MarkdownBlock.FlashcardsBlock(
                            title = obj.optString("title", "Study Flashcards"),
                            cards = cards
                        )
                    } else null
                }
                else -> null
            }
        }.getOrNull()
        if (widgetBlock != null) return widgetBlock
    }

    val sanitizedBody = com.example.engine.CreationLibraryHelper.sanitizeCreationPayload(trimmed)
        .ifBlank { trimmed }

    // Explicit creation fences + full standalone HTML/SVG documents (avoid hijacking small JS/TS tutorial snippets!)
    val isExplicitCreationFence = cleanLang == "aio-ark" || cleanLang == "aio" || cleanLang == "ark"
    val isAioScript = com.example.engine.AioFormat.isAioSource(sanitizedBody)
    val isFullHtmlDoc = sanitizedBody.contains("<!doctype html", ignoreCase = true) ||
        (sanitizedBody.contains("<html", ignoreCase = true) && sanitizedBody.contains("</html>", ignoreCase = true))
    val isSubstantialHtmlFence = (cleanLang == "html" || cleanLang == "htm") &&
        sanitizedBody.length >= 80 &&
        (sanitizedBody.contains("<html", ignoreCase = true) ||
            sanitizedBody.contains("<!doctype", ignoreCase = true) ||
            sanitizedBody.contains("<body", ignoreCase = true) ||
            sanitizedBody.contains("<canvas", ignoreCase = true) ||
            sanitizedBody.contains("<script", ignoreCase = true) ||
            sanitizedBody.contains("<style", ignoreCase = true) ||
            sanitizedBody.contains("<svg", ignoreCase = true))
    val isStandaloneSvg = cleanLang == "svg" &&
        sanitizedBody.length >= 120 &&
        sanitizedBody.contains("<svg", ignoreCase = true) &&
        sanitizedBody.contains("</svg>", ignoreCase = true)
    val isAioSdkTypeScript = (cleanLang == "ts" || cleanLang == "typescript") &&
        trimmed.length >= 120 &&
        com.example.engine.ArkAuditEngine.looksLikeTypeScriptOrSdk(trimmed)
    val isJsonCreationEnvelope = (cleanLang == "json" || cleanLang.isBlank()) &&
        trimmed.startsWith("{") &&
        trimmed.contains("\"code\"") &&
        (trimmed.contains("<!doctype", ignoreCase = true) || trimmed.contains("<html", ignoreCase = true) || trimmed.contains("<canvas", ignoreCase = true))

    if (isExplicitCreationFence || isAioScript || isFullHtmlDoc || isSubstantialHtmlFence || isStandaloneSvg || isAioSdkTypeScript || isJsonCreationEnvelope) {
        val codeForBundle = if (isJsonCreationEnvelope || isAioSdkTypeScript) trimmed else sanitizedBody
        val extractedTitle = Regex("<title>([^<]+)</title>", RegexOption.IGNORE_CASE)
            .find(codeForBundle)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            .ifBlank { if (isFullHtmlDoc || isSubstantialHtmlFence) "Interactive App" else "AIO Creation" }
        val bundle = ArkEngineBuilder.buildHtmlBundle(
            kindRaw = "auto",
            title = extractedTitle,
            subtitle = "",
            rawCode = codeForBundle,
            langHint = cleanLang.ifBlank { if (isFullHtmlDoc || isSubstantialHtmlFence) "html" else "" }
        )
        return MarkdownBlock.ArkBlock(bundle, codeForBundle)
    }

    return null
}


private val LEAKED_CSS_RULE_REGEX = Regex(
    """^(?:[.#@:a-zA-Z][\w\s,.:>+~*#()\[\]"'=-]*\{[\s\S]*?:[\s\S]*?\}|@(?:keyframes|media)\b[\s\S]*\{)""",
    RegexOption.MULTILINE
)

internal fun parseMarkdownBlocks(
    raw: String,
    isStreaming: Boolean = false,
    isVerifying: Boolean = false,
    suppressStreamingDraftCard: Boolean = false
): List<MarkdownBlock> {
    val lines = raw.replace("\r\n", "\n").lines()
    val result = mutableListOf<MarkdownBlock>()
    val imageLineRegex = Regex("""^!\[([^\]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)\s*$""")
    val audioLineRegex = Regex("""^!?\[([^\]]*)]\((aio-audio://[^)\s]+)(?:\s+"[^"]*")?\)\s*$""")
    val duskFileMarkerRegex = Regex("""^\[\[DUSK_FILE:([^:|]+):([^|]+)\|(\d*)\|([^\]]*)]]\s*$""")
    val aioAttachMarkerRegex = Regex("""^\[\[AIO_ATTACH:aio://project/([^/|\s]+)/([^|@\]]+)(?:@r(\d+))?(?:\|([^\]]*))?]]\s*$""")
    val duskMarkdownLinkRegex = Regex("""^(?:[-*]\s+)?\[([^\]]+)]\((dusk://project/([^/\s]+)/([^)\s]+))\)\s*$""")
    val aioMarkdownLinkRegex = Regex("""^(?:[-*]\s+)?\[([^\]]+)]\((aio://project/([^/\s]+)/([^)@\s]+)(?:@r(\d+))?)\)\s*$""")
    var emittedCreationOrDraft = false
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                val lang = trimmed.removePrefix("```").trim()
                val sb = StringBuilder()
                i++
                var hasClosingFence = false
                while (i < lines.size) {
                    if (lines[i].trim().startsWith("```")) {
                        hasClosingFence = true
                        break
                    }
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(lines[i])
                    i++
                }
                val body = sb.toString()
                val inlineHeaderTail = lang.trim().substringAfter('{', "").let { if (it.isNotEmpty()) "{$it" else "" }
                val cleanLang = lang.lowercase().trim().substringBefore(' ').substringBefore('{').trim()
                val bodyTrim = (inlineHeaderTail + "\n" + body).trim()
                val isToolJsonFence = AioToolRegistry.isToolFenceLanguage(cleanLang) ||
                    ((cleanLang == "json" || cleanLang.isBlank()) &&
                        bodyTrim.startsWith("{") &&
                        (AioToolRegistry.parseInvocation(bodyTrim) != null ||
                            bodyTrim.contains("\"generate_image\"") ||
                            bodyTrim.contains("\"create_image\"") ||
                            bodyTrim.contains("\"generate_voice_audio\"") ||
                            bodyTrim.contains("\"generate_music_track\"") ||
                            bodyTrim.contains("\"web_search\"")))
                if (!hasClosingFence && isStreaming) {
                    val isStreamingToolJson = AioToolRegistry.isToolFenceLanguage(cleanLang) ||
                        ((cleanLang == "json" || cleanLang.isBlank()) &&
                            bodyTrim.startsWith("{") &&
                            (bodyTrim.contains("\"type\"") || bodyTrim.contains("\"tool\"") || bodyTrim.contains("\"action\"")))
                    if (isStreamingToolJson) {
                        val label = when {
                            bodyTrim.contains("generate_image") || bodyTrim.contains("create_image") -> "Generating artwork…"
                            bodyTrim.contains("generate_music_track") || bodyTrim.contains("compose_song") || bodyTrim.contains("generate_song") -> "Composing music track…"
                            bodyTrim.contains("generate_voice_audio") || bodyTrim.contains("synthesize_voice") -> "Synthesizing audio…"
                            else -> "Running tool…"
                        }
                        result.add(MarkdownBlock.StreamingActionBlock(label))
                    } else {
                        val draft = detectStreamingDraftInfo(lang, body)
                        if (draft != null) {
                            emittedCreationOrDraft = true
                            if (!suppressStreamingDraftCard) {
                                result.add(MarkdownBlock.StreamingDraftBlock(draft.copy(isVerifying = isVerifying)))
                            }
                        } else {
                            result.add(MarkdownBlock.CodeFence(lang, body))
                        }
                    }
                } else if (isStreaming) {
                    val special = tryParseSpecialFence(lang, body)
                    if (special is MarkdownBlock.ArkBlock) {
                        emittedCreationOrDraft = true
                        if (!suppressStreamingDraftCard) {
                            val mappedCategory = ArtifactClassifier.fromArkCategory(special.project.category)
                            result.add(
                                MarkdownBlock.StreamingDraftBlock(
                                    StreamingDraftInfo(
                                        title = special.project.title,
                                        kindLabel = mappedCategory.badge,
                                        progressPercent = if (isVerifying) 96 else 92,
                                        isFinalizing = false,
                                        isVerifying = isVerifying,
                                        category = mappedCategory,
                                        lifecycleState = if (isVerifying) ThumbnailLifecycleState.REGENERATING else ThumbnailLifecycleState.PROVISIONAL
                                    )
                                )
                            )
                        }
                    } else if (special != null) {
                        result.add(special)
                    } else if (!isToolJsonFence) {
                        result.add(MarkdownBlock.CodeFence(lang, body))
                    }
                } else {
                    val special = tryParseSpecialFence(lang, body)
                    if (special != null) {
                        if (special is MarkdownBlock.ArkBlock) emittedCreationOrDraft = true
                        result.add(special)
                    } else if (!isToolJsonFence) {
                        result.add(MarkdownBlock.CodeFence(lang, body))
                    }
                }
                i++
            }
            com.example.engine.CreationLibraryHelper.looksLikeUnfencedCreationStart(lines, i) -> {
                val span = com.example.engine.CreationLibraryHelper.scanUnfencedSpan(lines, i)
                val langHint = if (span.isAio) "aio" else "html"
                if (isStreaming) {
                    if (!suppressStreamingDraftCard && !emittedCreationOrDraft) {
                        val draft = detectStreamingDraftInfo(langHint, span.rawBody)
                        if (draft != null) {
                            result.add(MarkdownBlock.StreamingDraftBlock(draft.copy(isVerifying = isVerifying)))
                        }
                    }
                    emittedCreationOrDraft = true
                } else {
                    val cleanBody = com.example.engine.CreationLibraryHelper.sanitizeCreationPayload(span.rawBody)
                    if (!emittedCreationOrDraft) {
                        val promoted = tryParseSpecialFence(langHint, cleanBody)
                        if (promoted is MarkdownBlock.ArkBlock) {
                            result.add(promoted)
                            emittedCreationOrDraft = true
                        } else if (cleanBody.isNotBlank()) {
                            result.add(MarkdownBlock.CodeFence(langHint, cleanBody))
                        }
                    }
                    // When a creation card was already emitted, suppress trailing raw @kind/<ui>/<style> leak
                }
                i = span.endLineInclusive + 1
            }
            trimmed.startsWith("$$") -> {
                val sb = StringBuilder(trimmed.removePrefix("$$").removeSuffix("$$"))
                if (!trimmed.endsWith("$$") || trimmed == "$$") {
                    i++
                    while (i < lines.size && !lines[i].trim().endsWith("$$")) {
                        if (sb.isNotEmpty()) sb.append('\n')
                        sb.append(lines[i])
                        i++
                    }
                    if (i < lines.size) {
                        val last = lines[i].trim().removeSuffix("$$")
                        if (last.isNotBlank()) sb.append('\n').append(last)
                    }
                }
                result.add(MarkdownBlock.MathBlock(sb.toString().trim()))
                i++
            }
            audioLineRegex.matches(trimmed) -> {
                val m = audioLineRegex.find(trimmed)!!
                result.add(
                    MarkdownBlock.AudioBlock(
                        title = m.groupValues[1].trim(),
                        source = m.groupValues[2].trim()
                    )
                )
                i++
            }
            imageLineRegex.matches(trimmed) -> {
                val m = imageLineRegex.find(trimmed)!!
                result.add(
                    MarkdownBlock.ImageBlock(
                        alt = m.groupValues[1].trim(),
                        source = m.groupValues[2].trim()
                    )
                )
                i++
            }
            trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().startsWith("|") && lines[i + 1].contains("---") -> {
                val headers = trimmed.trim('|').split('|').map { it.trim() }
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    rows.add(lines[i].trim().trim('|').split('|').map { it.trim() })
                    i++
                }
                result.add(MarkdownBlock.TableBlock(headers, rows))
            }
            trimmed.startsWith("### ") -> {
                result.add(MarkdownBlock.Heading(3, trimmed.removePrefix("### ")))
                i++
            }
            trimmed.startsWith("## ") -> {
                result.add(MarkdownBlock.Heading(2, trimmed.removePrefix("## ")))
                i++
            }
            trimmed.startsWith("# ") -> {
                result.add(MarkdownBlock.Heading(1, trimmed.removePrefix("# ")))
                i++
            }
            trimmed.startsWith("> ") -> {
                result.add(MarkdownBlock.Quote(trimmed.removePrefix("> ")))
                i++
            }
            duskFileMarkerRegex.matches(trimmed) -> {
                val m = duskFileMarkerRegex.find(trimmed)!!
                val pid = m.groupValues[1].trim()
                val rel = m.groupValues[2].trim()
                val lc = m.groupValues[3].toIntOrNull() ?: 0
                val lang = m.groupValues[4].trim()
                result.add(
                    MarkdownBlock.DuskFileLink(
                        projectId = pid,
                        relativePath = rel,
                        lineCount = lc,
                        language = lang
                    )
                )
                i++
            }
            aioAttachMarkerRegex.matches(trimmed) -> {
                val m = aioAttachMarkerRegex.find(trimmed)!!
                result.add(
                    MarkdownBlock.AioAttachment(
                        projectId = m.groupValues[1].trim(),
                        relativePath = m.groupValues[2].trim(),
                        revision = m.groupValues[3].toIntOrNull() ?: 0,
                        note = m.groupValues[4].trim()
                    )
                )
                i++
            }
            duskMarkdownLinkRegex.matches(trimmed) -> {
                val m = duskMarkdownLinkRegex.find(trimmed)!!
                val lbl = m.groupValues[1].trim()
                val pid = m.groupValues[3].trim()
                val rel = m.groupValues[4].trim()
                val extLang = rel.substringAfterLast('.', "")
                result.add(
                    MarkdownBlock.DuskFileLink(
                        projectId = pid,
                        relativePath = rel,
                        lineCount = 0,
                        language = extLang,
                        label = lbl
                    )
                )
                i++
            }
            aioMarkdownLinkRegex.matches(trimmed) -> {
                val m = aioMarkdownLinkRegex.find(trimmed)!!
                result.add(
                    MarkdownBlock.AioAttachment(
                        projectId = m.groupValues[3].trim(),
                        relativePath = m.groupValues[4].trim(),
                        revision = m.groupValues[5].toIntOrNull() ?: 0,
                        note = m.groupValues[1].trim()
                    )
                )
                i++
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                result.add(MarkdownBlock.Bullet(trimmed.drop(2)))
                i++
            }
            trimmed.isEmpty() -> i++
            else -> {
                val para = StringBuilder(line)
                i++
                while (i < lines.size) {
                    val next = lines[i].trim()
                    if (next.isEmpty() || next.startsWith("#") || next.startsWith("```") ||
                        next.startsWith("- ") || next.startsWith("* ") || next.startsWith("> ") ||
                        next.startsWith("$$") || next.startsWith("|") ||
                        audioLineRegex.matches(next) || imageLineRegex.matches(next) ||
                        duskFileMarkerRegex.matches(next) || aioAttachMarkerRegex.matches(next) ||
                        duskMarkdownLinkRegex.matches(next) || aioMarkdownLinkRegex.matches(next)
                    ) break
                    para.append('\n').append(lines[i])
                    i++
                }
                val paraText = para.toString()
                val paraTrim = paraText.trim()
                val isRawToolJsonPara = paraTrim.startsWith("{") && paraTrim.endsWith("}") &&
                    AioToolRegistry.parseInvocation(paraTrim) != null
                val isLeakedCssPara = emittedCreationOrDraft &&
                    LEAKED_CSS_RULE_REGEX.findAll(paraTrim).count() >= 2 &&
                    paraTrim.contains(';')
                if (!isRawToolJsonPara && !isLeakedCssPara) {
                    result.add(MarkdownBlock.Paragraph(paraText))
                }
            }
        }
    }
    return result
}

private fun buildInlineAnnotated(text: String): AnnotatedString = buildAnnotatedString {
    var idx = 0
    while (idx < text.length) {
        when {
            text.startsWith("**", idx) -> {
                val end = text.indexOf("**", idx + 2)
                if (end > idx + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(text.substring(idx + 2, end))
                    }
                    idx = end + 2
                } else {
                    append('*')
                    idx++
                }
            }
            text[idx] == '`' -> {
                val end = text.indexOf('`', idx + 1)
                if (end > idx + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFamily,
                            background = Color(0x2264748B)
                        )
                    ) {
                        append(text.substring(idx + 1, end))
                    }
                    idx = end + 1
                } else {
                    append('`')
                    idx++
                }
            }
            text[idx] == '*' -> {
                val end = text.indexOf('*', idx + 1)
                if (end > idx + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(idx + 1, end))
                    }
                    idx = end + 1
                } else {
                    append('*')
                    idx++
                }
            }
            else -> {
                append(text[idx])
                idx++
            }
        }
    }
}

private fun highlightCodeAnnotated(code: String, tokens: AioVisualTokens): AnnotatedString = buildAnnotatedString {
    val keywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "when", "for", "while",
        "extends", "func", "signal", "await", "import", "package", "suspend", "private", "const", "def", "async"
    )
    code.lines().forEachIndexed { lineIdx, line ->
        if (lineIdx > 0) append('\n')
        val trimmed = line.trimStart()
        if (trimmed.startsWith("//") || trimmed.startsWith("#")) {
            withStyle(SpanStyle(color = tokens.codeComment)) { append(line) }
        } else {
            val found = Regex("""(\w+|\s+|[^\w\s]+)""").findAll(line)
            for (m in found) {
                val tok = m.value
                when {
                    tok in keywords -> withStyle(SpanStyle(color = tokens.codeKeyword, fontWeight = FontWeight.SemiBold)) { append(tok) }
                    tok.all { it.isDigit() } -> withStyle(SpanStyle(color = tokens.highlightRim)) { append(tok) }
                    tok.startsWith("@") -> withStyle(SpanStyle(color = tokens.codeTag)) { append(tok) }
                    else -> withStyle(SpanStyle(color = Color(0xFFE2E8F0))) { append(tok) }
                }
            }
        }
    }
}
