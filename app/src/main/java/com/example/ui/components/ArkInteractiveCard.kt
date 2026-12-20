package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Verified
import com.example.data.local.CreationCheckpointEntity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.GameWindowActivity
import com.example.engine.AioCreationCatalog
import com.example.engine.AioStudioBar
import com.example.engine.ArkCategory
import com.example.engine.ArkProject
import com.example.engine.HomeShortcutInstaller
import com.example.engine.StudioBarReport
import com.example.engine.StudioTier
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.aioFluidCardAura
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object CreationThumbnailStore {
    private val _thumbnailRevision = MutableStateFlow(0)
    val thumbnailRevision: StateFlow<Int> = _thumbnailRevision.asStateFlow()

    fun notifyThumbnailUpdated(@Suppress("UNUSED_PARAMETER") hash: String = "") {
        _thumbnailRevision.update { it + 1 }
    }

    fun contentHash(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    fun htmlFile(context: Context, hash: String): File {
        val dir = File(context.cacheDir, "game_windows").apply { mkdirs() }
        return File(dir, "app_$hash.html")
    }

    fun thumbFile(context: Context, hash: String): File {
        val dir = File(context.cacheDir, "game_thumbs").apply { mkdirs() }
        return File(dir, "thumb_$hash.png")
    }
}

internal data class ExtractedCoverPalette(
    val bgDeep: Color,
    val bgMid: Color,
    val accentPrimary: Color,
    val accentSecondary: Color
)

private val HEX_COLOR_REGEX = Regex("""#([0-9a-fA-F]{6})\b""")

internal fun extractPaletteFromHtml(
    html: String,
    titleSeed: Int,
    fallbackPrimary: Color,
    fallbackSecondary: Color
): ExtractedCoverPalette {
    val found = LinkedHashSet<Color>()
    val sample = html.take(6000)
    for (m in HEX_COLOR_REGEX.findAll(sample)) {
        val hex = m.groupValues[1]
        val argb = runCatching { (0xFF000000L or hex.toLong(16)).toInt() }.getOrNull() ?: continue
        found.add(Color(argb))
        if (found.size >= 14) break
    }

    val darkCandidates = found.filter { it.luminance() in 0.005f..0.14f }
    val vibrantCandidates = found.filter { c ->
        val maxC = maxOf(c.red, c.green, c.blue)
        val minC = minOf(c.red, c.green, c.blue)
        val sat = if (maxC > 0f) (maxC - minC) / maxC else 0f
        sat >= 0.32f && c.luminance() in 0.08f..0.82f
    }

    val curated = listOf(
        ExtractedCoverPalette(Color(0xFF070C18), Color(0xFF0F1B33), Color(0xFF38BDF8), Color(0xFF6366F1)),
        ExtractedCoverPalette(Color(0xFF120914), Color(0xFF23112B), Color(0xFFF43F5E), Color(0xFFFB923C)),
        ExtractedCoverPalette(Color(0xFF061311), Color(0xFF0C2621), Color(0xFF10B981), Color(0xFF2DD4BF)),
        ExtractedCoverPalette(Color(0xFF130E07), Color(0xFF271B0B), Color(0xFFF59E0B), Color(0xFFEF4444)),
        ExtractedCoverPalette(Color(0xFF0B0E1A), Color(0xFF181E38), fallbackPrimary, fallbackSecondary)
    )
    val base = curated[abs(titleSeed) % curated.size]

    val accent1 = vibrantCandidates.getOrNull(0) ?: base.accentPrimary
    val accent2 = vibrantCandidates.firstOrNull { c ->
        abs(c.red - accent1.red) + abs(c.green - accent1.green) + abs(c.blue - accent1.blue) > 0.35f
    } ?: base.accentSecondary
    val bgDeep = darkCandidates.minByOrNull { it.luminance() } ?: base.bgDeep
    val bgMid = darkCandidates.maxByOrNull { it.luminance() }
        ?.takeIf { it != bgDeep }
        ?: Color(
            red = (bgDeep.red * 0.72f + accent1.red * 0.22f).coerceIn(0.03f, 0.22f),
            green = (bgDeep.green * 0.72f + accent1.green * 0.22f).coerceIn(0.04f, 0.24f),
            blue = (bgDeep.blue * 0.72f + accent1.blue * 0.22f).coerceIn(0.06f, 0.28f),
            alpha = 1f
        )

    return ExtractedCoverPalette(bgDeep, bgMid, accent1, accent2)
}

@Composable
fun ArkInteractiveCard(
    project: ArkProject,
    onOpenInStudio: (ArkProject) -> Unit,
    onFollowUp: (String) -> Unit = {},
    isStarred: Boolean = false,
    rawSource: String = project.htmlContent,
    onToggleStar: (contentHash: String, title: String, rawSource: String) -> Unit = { _, _, _ -> }
) {
    val playable = project.category == ArkCategory.GAME ||
        project.category == ArkCategory.OPEN_WORLD ||
        project.category == ArkCategory.SIMULATION
    ArkInteractiveCard(
        title = project.title,
        description = project.description,
        genre = project.category.label,
        htmlPayload = project.htmlContent,
        rawSource = rawSource,
        isStandaloneGame = true,
        openLabel = if (playable) "Play" else "Open",
        qualityNotes = project.qualityNotes,
        studioBar = project.studioBar,
        repairPrompt = project.repairPrompt,
        refinements = AioCreationCatalog.refinements(project.category),
        isStarred = isStarred,
        onToggleStar = onToggleStar,
        onFollowUp = onFollowUp,
        onLaunchMiniPlayer = { _, _ -> onOpenInStudio(project) }
    )
}

/**
 * Pure zero-UI creation card: edge-to-edge large 16:10 thumbnail preview covering the entire card
 * plus a single Star button in the top-right corner to keep the creation permanently in the library.
 * Tap anywhere on the card to launch fullscreen; long-press anywhere for secondary actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArkInteractiveCard(
    title: String,
    description: String,
    genre: String = "App",
    htmlPayload: String,
    rawSource: String = htmlPayload,
    isStandaloneGame: Boolean = true,
    openLabel: String = "Open",
    qualityNotes: List<String> = emptyList(),
    studioBar: StudioBarReport? = null,
    repairPrompt: String? = null,
    refinements: List<Pair<String, String>> = emptyList(),
    isStarred: Boolean = false,
    checkpoints: List<CreationCheckpointEntity> = emptyList(),
    onRestoreCheckpoint: ((CreationCheckpointEntity) -> Unit)? = null,
    onToggleStar: (contentHash: String, title: String, rawSource: String) -> Unit = { _, _, _ -> },
    onFollowUp: (String) -> Unit = {},
    onLaunchMiniPlayer: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val tokens = LocalAioVisualTokens.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val cleanTitle = title.trim().ifBlank { "Untitled App" }
    val contentHash = remember(htmlPayload) { CreationThumbnailStore.contentHash(htmlPayload) }
    val thumbFile = remember(contentHash) { CreationThumbnailStore.thumbFile(context, contentHash) }
    val sizeKb = remember(htmlPayload) { (htmlPayload.toByteArray(Charsets.UTF_8).size / 1024).coerceAtLeast(1) }
    val palette = remember(contentHash, cleanTitle, tokens.glowPrimary, tokens.glowSecondary) {
        extractPaletteFromHtml(htmlPayload, cleanTitle.hashCode(), tokens.glowPrimary, tokens.glowSecondary)
    }

    val globalThumbRevision by CreationThumbnailStore.thumbnailRevision.collectAsStateWithLifecycle()
    var resumeTick by remember { mutableIntStateOf(0) }
    var capturedThumb by remember(contentHash) { mutableStateOf<ImageBitmap?>(null) }
    var showInspectDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showActionsMenu by remember { mutableStateOf(false) }
    var copiedCode by remember { mutableStateOf(false) }

    // Reload real captured screenshot thumbnail when returning from GameWindowActivity or after offscreen capture
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(contentHash, resumeTick, globalThumbRevision) {
        val bmp = withContext(Dispatchers.IO) {
            if (thumbFile.exists() && thumbFile.length() > 512L) {
                runCatching { BitmapFactory.decodeFile(thumbFile.absolutePath)?.asImageBitmap() }.getOrNull()
            } else null
        }
        if (bmp != null) {
            capturedThumb = bmp
        }
    }

    fun launchStandaloneApp() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        try {
            val htmlFile = CreationThumbnailStore.htmlFile(context, contentHash)
            FileOutputStream(htmlFile).use { it.write(htmlPayload.toByteArray(Charsets.UTF_8)) }

            val classifiedCategory = ArtifactClassifier.classify(
                title = cleanTitle,
                rawKind = genre,
                partialSource = htmlPayload
            ).category
            val intent = Intent(context, GameWindowActivity::class.java).apply {
                data = android.net.Uri.parse("aio://app/$contentHash")
                putExtra("EXTRA_GAME_PATH", htmlFile.absolutePath)
                putExtra("EXTRA_GAME_TITLE", cleanTitle)
                putExtra("EXTRA_THUMB_PATH", thumbFile.absolutePath)
                putExtra("EXTRA_APP_HASH", contentHash)
                putExtra("EXTRA_ARTIFACT_CATEGORY", classifiedCategory.name)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            onLaunchMiniPlayer(cleanTitle, htmlPayload)
        }
    }

    val cardShape = RoundedCornerShape(22.dp)
    val extendedVisuals = LocalExtendedVisuals.current
    val borderColor = if (tokens.isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }
    val actionLabel = if (openLabel.equals("Play", ignoreCase = true)) "Play" else "Open"

    Surface(
        shape = cardShape,
        color = palette.bgDeep,
        border = if (extendedVisuals) null else BorderStroke(1.dp, borderColor),
        shadowElevation = if (tokens.isDark) 12.dp else 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .padding(vertical = 10.dp)
            .aioFluidCardAura(
                cornerRadius = 22.dp,
                accentOverride = palette.accentPrimary,
                secondaryOverride = palette.accentSecondary,
                enabled = extendedVisuals,
                highlightLowerEdge = true
            )
            .testTag("creation_app_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(cardShape)
                .subtleCardShine(seedKey = contentHash)
                .semantics {
                    contentDescription = "$actionLabel $cleanTitle. Long press for more options."
                }
                .combinedClickable(
                    onClick = { launchStandaloneApp() },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showActionsMenu = true
                    }
                )
                .testTag("creation_hero_thumbnail")
        ) {
            val realThumb = capturedThumb
            if (realThumb != null) {
                Image(
                    bitmap = realThumb,
                    contentDescription = "$cleanTitle preview thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                ProceduralCoverArt(
                    title = cleanTitle,
                    genre = genre,
                    palette = palette,
                    partialSource = htmlPayload,
                    animated = true,
                    modifier = Modifier.fillMaxSize()
                )
                TwinklingSparkleOverlay(
                    active = true,
                    seedKey = contentHash,
                    accent = palette.accentPrimary,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Subtle bottom gradient scrim with title, category/quality metadata, and tap-to-open cue
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color(0x99060912),
                                Color(0xE0060912)
                            )
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = cleanTitle,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val metaParts = buildList {
                                if (genre.isNotBlank()) add(genre)
                                studioBar?.tier?.label?.takeIf { it.isNotBlank() }?.let { add(it) }
                                add("${sizeKb} KB")
                            }.joinToString(" · ")
                            Text(
                                text = metaParts,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.5.sp,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = palette.accentPrimary.copy(alpha = 0.90f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = actionLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }

            // Top-right 48dp More & Star buttons (clear discoverability + 48dp touch targets)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showActionsMenu = true
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creation_more_button")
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
                            contentDescription = "More options for $cleanTitle",
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleStar(contentHash, cleanTitle, rawSource)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("creation_star_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (isStarred) Color(0xCC181205) else Color(0x7A070B14)
                            )
                    ) {
                        Icon(
                            imageVector = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = if (isStarred) "Unstar $cleanTitle" else "Star $cleanTitle to save permanently",
                            tint = if (isStarred) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            // Secondary actions revealed cleanly on long-press (zero visible chrome on the card itself)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 52.dp, end = 12.dp)
            ) {
                DropdownMenu(
                    expanded = showActionsMenu,
                    onDismissRequest = { showActionsMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (isStarred) "Remove star" else "Star · Keep permanently") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = null,
                                tint = if (isStarred) Color(0xFFFBBF24) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            showActionsMenu = false
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleStar(contentHash, cleanTitle, rawSource)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Pin to Home Screen") },
                        leadingIcon = { Icon(Icons.Outlined.AddToHomeScreen, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showActionsMenu = false
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val res = HomeShortcutInstaller.pinCreation(
                                context = context,
                                title = cleanTitle,
                                contentHash = contentHash,
                                compiledHtml = htmlPayload,
                                sourceThumbFile = thumbFile
                            )
                            Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("creation_pin_shortcut_action")
                    )
                    HorizontalDivider()
                    if (repairPrompt != null) {
                        DropdownMenuItem(
                            text = { Text("Fix code issues") },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.AutoFixHigh,
                                    null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showActionsMenu = false
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFollowUp("Fix the detected issues in \"$cleanTitle\": $repairPrompt")
                            },
                            modifier = Modifier.testTag("creation_fix_chip")
                        )
                    }
                    val pushNeeded = studioBar != null && studioBar.tier != StudioTier.STUDIO
                    if (pushNeeded && studioBar != null) {
                        DropdownMenuItem(
                            text = { Text("Upgrade quality") },
                            leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionsMenu = false
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFollowUp(AioStudioBar.pushPrompt(studioBar))
                            },
                            modifier = Modifier.testTag("creation_polish_chip")
                        )
                    }
                    refinements.take(3).forEach { (label, request) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionsMenu = false
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFollowUp(request)
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Save to Projects") },
                        leadingIcon = { Icon(Icons.Outlined.OpenInNew, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showActionsMenu = false
                            onLaunchMiniPlayer(cleanTitle, htmlPayload)
                        },
                        modifier = Modifier.testTag("creation_studio_button")
                    )
                    DropdownMenuItem(
                        text = { Text("View source (${sizeKb} KB)") },
                        leadingIcon = { Icon(Icons.Outlined.Code, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showActionsMenu = false
                            showInspectDialog = true
                        },
                        modifier = Modifier.testTag("creation_inspect_button")
                    )
                    if (checkpoints.isNotEmpty() && onRestoreCheckpoint != null) {
                        DropdownMenuItem(
                            text = { Text("Version history (${checkpoints.size})") },
                            leadingIcon = { Icon(Icons.Outlined.History, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionsMenu = false
                                showHistoryDialog = true
                            },
                            modifier = Modifier.testTag("creation_history_button")
                        )
                    }
                    if (studioBar != null) {
                        DropdownMenuItem(
                            text = { Text("Quality report · ${studioBar.score}/100") },
                            leadingIcon = { Icon(Icons.Outlined.Verified, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showActionsMenu = false
                                showQualityDialog = true
                            },
                            modifier = Modifier.testTag("creation_quality_badge")
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Share HTML") },
                        leadingIcon = { Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showActionsMenu = false
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "$cleanTitle.html")
                                putExtra(Intent.EXTRA_TEXT, htmlPayload)
                            }
                            runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share $cleanTitle")) }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Copy HTML") },
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showActionsMenu = false
                            clipboard.setText(AnnotatedString(htmlPayload))
                            copiedCode = true
                            Toast.makeText(context, "Copied HTML", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }

    if (showQualityDialog && studioBar != null) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = {
                Text(
                    text = "${studioBar.tier.label} · ${studioBar.score}/100",
                    fontFamily = SpaceGroteskFamily
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = studioBar.headline(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (qualityNotes.isNotEmpty()) {
                        qualityNotes.forEach { note ->
                            Text(
                                text = "• $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (studioBar.tier != StudioTier.STUDIO) {
                    FilledTonalButton(onClick = {
                        showQualityDialog = false
                        onFollowUp(AioStudioBar.pushPrompt(studioBar))
                    }) {
                        Text("Upgrade")
                    }
                } else {
                    TextButton(onClick = { showQualityDialog = false }) { Text("Done") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showQualityDialog = false }) { Text("Close") }
            }
        )
    }

    if (showInspectDialog) {
        AlertDialog(
            onDismissRequest = { showInspectDialog = false },
            title = {
                Text(
                    text = cleanTitle,
                    fontFamily = SpaceGroteskFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Self-contained HTML bundle · ${sizeKb} KB · ${htmlPayload.lines().size} lines",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        color = tokens.codeSurface,
                        border = BorderStroke(1.dp, tokens.glassBorderBottom),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                    ) {
                        val previewText = if (htmlPayload.length > 8000) {
                            htmlPayload.take(8000) + "\n\n// … ${htmlPayload.length - 8000} more chars"
                        } else {
                            htmlPayload
                        }
                        Text(
                            text = previewText,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp,
                            color = if (tokens.isDark) Color(0xFFDDE6F5) else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "$cleanTitle.html")
                                putExtra(Intent.EXTRA_TEXT, htmlPayload)
                            }
                            runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share $cleanTitle")) }
                        }
                    ) {
                        Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                    FilledTonalButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(htmlPayload))
                            copiedCode = true
                        }
                    ) {
                        Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (copiedCode) "Copied" else "Copy")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showInspectDialog = false }) { Text("Close") }
            }
        )
    }

    if (showHistoryDialog && onRestoreCheckpoint != null) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("Version History", fontFamily = SpaceGroteskFamily) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    checkpoints.forEach { cp ->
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
                                        showHistoryDialog = false
                                        onRestoreCheckpoint(cp)
                                    }
                                ) {
                                    Text("Restore")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) { Text("Close") }
            }
        )
    }
}

/**
 * Palette-aware, category-specific artwork rendered cleanly before a live screenshot is captured.
 * Completely free of dot-matrix grids.
 */
@Composable
internal fun ProceduralCoverArt(
    title: String,
    genre: String,
    palette: ExtractedCoverPalette,
    modifier: Modifier = Modifier,
    partialSource: String = "",
    animated: Boolean = false
) {
    val classification = remember(title, genre, partialSource) {
        ArtifactClassifier.classify(
            title = title,
            rawKind = genre,
            partialSource = partialSource
        )
    }
    ThumbnailRenderer(
        category = classification.category,
        lifecycleState = ThumbnailLifecycleState.PROVISIONAL,
        seedKey = title,
        accentOverride = palette.accentPrimary,
        secondaryOverride = palette.accentSecondary,
        bgDeepOverride = palette.bgDeep,
        bgMidOverride = palette.bgMid,
        animated = animated,
        modifier = modifier
    )
}
