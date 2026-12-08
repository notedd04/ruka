package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Verified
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.GameWindowActivity
import com.example.engine.AioCreationCatalog
import com.example.engine.AioStudioBar
import com.example.engine.ArkCategory
import com.example.engine.ArkProject
import com.example.engine.StudioBarReport
import com.example.engine.StudioTier
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object CreationThumbnailStore {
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

internal fun extractPaletteFromHtml(html: String, titleSeed: Int, fallbackPrimary: Color, fallbackSecondary: Color): ExtractedCoverPalette {
    val found = LinkedHashSet<Color>()
    // Inspect style/head portion first for author's intentional palette tokens
    val sample = html.take(6000)
    for (m in HEX_COLOR_REGEX.findAll(sample)) {
        val hex = m.groupValues[1]
        val argb = runCatching { (0xFF000000L or hex.toLong(16)).toInt() }.getOrNull() ?: continue
        val color = Color(argb)
        found.add(color)
        if (found.size >= 14) break
    }

    val darkCandidates = found.filter { it.luminance() in 0.005f..0.14f }
    val vibrantCandidates = found.filter { c ->
        val maxC = maxOf(c.red, c.green, c.blue)
        val minC = minOf(c.red, c.green, c.blue)
        val sat = if (maxC > 0f) (maxC - minC) / maxC else 0f
        sat >= 0.32f && c.luminance() in 0.08f..0.82f
    }

    // Curated studio fallback palettes when HTML doesn't declare explicit hex accents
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
    onFollowUp: (String) -> Unit = {}
) {
    val playable = project.category == ArkCategory.GAME ||
        project.category == ArkCategory.OPEN_WORLD ||
        project.category == ArkCategory.SIMULATION
    ArkInteractiveCard(
        title = project.title,
        description = project.description,
        genre = project.category.label,
        htmlPayload = project.htmlContent,
        isStandaloneGame = true,
        openLabel = if (playable) "Play" else "Open",
        qualityNotes = project.qualityNotes,
        studioBar = project.studioBar,
        repairPrompt = project.repairPrompt,
        refinements = AioCreationCatalog.refinements(project.category),
        onFollowUp = onFollowUp,
        onLaunchMiniPlayer = { _, _ -> onOpenInStudio(project) }
    )
}

@Composable
fun ArkInteractiveCard(
    title: String,
    description: String,
    genre: String = "App",
    htmlPayload: String,
    isStandaloneGame: Boolean = true,
    openLabel: String = "Open",
    qualityNotes: List<String> = emptyList(),
    studioBar: StudioBarReport? = null,
    repairPrompt: String? = null,
    refinements: List<Pair<String, String>> = emptyList(),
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

    var resumeTick by remember { mutableIntStateOf(0) }
    var capturedThumb by remember(contentHash) { mutableStateOf<ImageBitmap?>(null) }
    var showInspectDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showActionsMenu by remember { mutableStateOf(false) }
    var copiedCode by remember { mutableStateOf(false) }

    // Automatically reload real captured screenshot thumbnail when returning from GameWindowActivity
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(contentHash, resumeTick) {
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

            val intent = Intent(context, GameWindowActivity::class.java).apply {
                data = android.net.Uri.parse("aio://app/$contentHash")
                putExtra("EXTRA_GAME_PATH", htmlFile.absolutePath)
                putExtra("EXTRA_GAME_TITLE", cleanTitle)
                putExtra("EXTRA_THUMB_PATH", thumbFile.absolutePath)
                putExtra("EXTRA_APP_HASH", contentHash)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NEW_DOCUMENT or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                )
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            onLaunchMiniPlayer(cleanTitle, htmlPayload)
        }
    }

    val cardShape = RoundedCornerShape(22.dp)
    val cardBg = if (tokens.isDark) Color(0xFF0B101D) else MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = if (tokens.isDark) {
        Color.White.copy(alpha = 0.11f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    }
    val subtitleLine = remember(description, genre) {
        description
            .replace(" · AIO Create", "")
            .replace(" · Ark Creation Engine", "")
            .trim()
            .ifBlank { genre }
    }
    val categoryTag = remember(genre) {
        genre.uppercase()
            .replace("ARCADE GAME", "GAME")
            .replace("MICRO-APP", "APP")
            .replace("FULL PRODUCTION APP", "APP")
            .replace("MUSIC & AUDIO PLAYER", "AUDIO")
            .replace("UTILITY DASHBOARD", "DASHBOARD")
            .replace("INTERACTIVE STORY", "STORY")
            .replace("AI & NEURAL PLAYGROUND", "AI LAB")
            .trim()
            .take(14)
    }

    Surface(
        shape = cardShape,
        color = cardBg,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (tokens.isDark) 6.dp else 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("creation_app_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Clean 16:9 edge-to-edge hero preview (tap anywhere to launch fullscreen)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .clickable { launchStandaloneApp() }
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
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Soft vignette rim for clean separation from the footer
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.14f),
                                0.65f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.34f)
                            )
                        )
                )

                // Single quiet category pill when waiting for first live screenshot
                if (realThumb == null && categoryTag.isNotBlank()) {
                    Surface(
                        color = Color(0x88070B14),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f)),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = categoryTag,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.88f),
                            letterSpacing = 0.7.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp)
                        )
                    }
                }

                // Star / favorite button at top-right corner to make creation permanent in library
                var isStarred by remember(contentHash) { mutableStateOf(false) }
                IconButton(
                    onClick = {
                        isStarred = !isStarred
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(36.dp)
                        .background(Color(0x88070B14), CircleShape)
                        .testTag("creation_star_button")
                ) {
                    Icon(
                        imageVector = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "Star creation permanently",
                        tint = if (isStarred) Color(0xFFF59E0B) else Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Crisp single-row footer: title + 1-line subtitle | ONE primary Play/Open pill | overflow menu
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { launchStandaloneApp() },
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = cleanTitle,
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 16.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitleLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val primaryCtaBg = palette.accentPrimary
                    val primaryCtaFg = if (primaryCtaBg.luminance() > 0.54f) Color(0xFF060912) else Color.White
                    val isPlayAction = openLabel.equals("Play", ignoreCase = true)
                    Button(
                        onClick = { launchStandaloneApp() },
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primaryCtaBg,
                            contentColor = primaryCtaFg
                        ),
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("creation_launch_button")
                    ) {
                        Icon(
                            imageVector = if (isPlayAction) Icons.Default.PlayArrow else Icons.Outlined.OpenInFull,
                            contentDescription = null,
                            modifier = Modifier.size(if (isPlayAction) 18.dp else 15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (isPlayAction) "Play" else "Open",
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            maxLines = 1
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showActionsMenu = true },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("creation_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreHoriz,
                                contentDescription = "More creation actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showActionsMenu,
                            onDismissRequest = { showActionsMenu = false }
                        ) {
                            val pushNeeded = studioBar != null && studioBar.tier != StudioTier.STUDIO
                            if (pushNeeded && studioBar != null) {
                                DropdownMenuItem(
                                    text = { Text("Upgrade quality") },
                                    leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        showActionsMenu = false
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val fullContext = "CURRENT COMPLETE SOURCE CODE FOR $cleanTitle:\n```html\n$htmlPayload\n```\n\nTASK: " + AioStudioBar.pushPrompt(studioBar)
                                        onFollowUp(fullContext)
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
                                        val fullContext = "CURRENT COMPLETE SOURCE CODE FOR $cleanTitle:\n```html\n$htmlPayload\n```\n\nTASK: $request"
                                        onFollowUp(fullContext)
                                    }
                                )
                            }
                            if (pushNeeded || refinements.isNotEmpty()) {
                                HorizontalDivider()
                            }
                            DropdownMenuItem(
                                text = { Text("Edit in Studio") },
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
                                }
                            )
                        }
                    }
                }

                // Surface an inline one-tap fix action ONLY when static lint found real errors
                if (repairPrompt != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val fullContext = "CURRENT COMPLETE SOURCE CODE FOR $cleanTitle:\n```html\n$htmlPayload\n```\n\nFIX TASK: $repairPrompt"
                                onFollowUp(fullContext)
                            }
                            .testTag("creation_fix_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoFixHigh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Fix code issues",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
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
                            color = Color(0xFFDDE6F5),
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
}

/**
 * Deterministic, palette-aware cover artwork rendered on Canvas before a creation's first
 * live WebView screenshot is captured. Reflects the real hex palette extracted from the HTML.
 */
@Composable
internal fun ProceduralCoverArt(
    title: String,
    genre: String,
    palette: ExtractedCoverPalette,
    modifier: Modifier = Modifier
) {
    val seed = remember(title) { abs(title.hashCode()) }
    val motif = seed % 4

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Layered atmospheric dark base
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(palette.bgDeep, palette.bgMid, palette.bgDeep),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )

            // Asymmetric atmospheric glow fields
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.accentPrimary.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(w * (0.24f + (seed % 5) * 0.06f), h * 0.30f),
                    radius = w * 0.56f
                ),
                center = Offset(w * (0.24f + (seed % 5) * 0.06f), h * 0.30f),
                radius = w * 0.56f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.accentSecondary.copy(alpha = 0.34f), Color.Transparent),
                    center = Offset(w * 0.82f, h * 0.62f),
                    radius = w * 0.48f
                ),
                center = Offset(w * 0.82f, h * 0.62f),
                radius = w * 0.48f
            )

            // Subtle architectural dot matrix backdrop
            val cols = 16
            val rows = 9
            val stepX = w / cols
            val stepY = h / rows
            for (r in 1 until rows) {
                for (c in 1 until cols) {
                    val dist = abs(c - cols * 0.5f) / cols + abs(r - rows * 0.42f) / rows
                    val alpha = (0.16f - dist * 0.14f).coerceIn(0.02f, 0.16f)
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = 1.15.dp.toPx(),
                        center = Offset(c * stepX, r * stepY)
                    )
                }
            }

            // Distinctive geometric foreground motif
            when (motif) {
                0 -> {
                    // Perspective horizon grid + luminous sun/portal ring (arcade / world)
                    val horizonY = h * 0.56f
                    val gridColor = palette.accentPrimary.copy(alpha = 0.22f)
                    for (i in 0..6) {
                        val t = i / 6f
                        val y = horizonY + (h - horizonY) * (t * t)
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                    }
                    val vp = Offset(w * 0.5f, horizonY - h * 0.08f)
                    for (i in -6..6) {
                        val bx = w * 0.5f + i * (w * 0.13f)
                        drawLine(gridColor.copy(alpha = 0.18f), vp, Offset(bx, h), strokeWidth = 1.dp.toPx())
                    }
                    drawCircle(
                        brush = Brush.linearGradient(
                            listOf(palette.accentPrimary.copy(alpha = 0.55f), palette.accentSecondary.copy(alpha = 0.12f))
                        ),
                        radius = h * 0.25f,
                        center = Offset(w * 0.5f, h * 0.40f),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
                1 -> {
                    // Orbital rings + constellation nodes (interactive / sandbox / AI)
                    val center = Offset(w * 0.62f, h * 0.42f)
                    listOf(0.22f, 0.36f, 0.52f).forEachIndexed { idx, frac ->
                        drawCircle(
                            color = (if (idx % 2 == 0) palette.accentPrimary else palette.accentSecondary).copy(alpha = 0.24f),
                            radius = h * frac,
                            center = center,
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                        val ang = (seed + idx * 115) * (PI / 180.0)
                        val nx = center.x + cos(ang).toFloat() * h * frac
                        val ny = center.y + sin(ang).toFloat() * h * frac
                        drawCircle(
                            color = Color.White.copy(alpha = 0.72f),
                            radius = 3.2.dp.toPx(),
                            center = Offset(nx, ny)
                        )
                    }
                }
                2 -> {
                    // Kinetic soundwave / spline ribbons (audio / dashboard / motion)
                    val path = Path()
                    val path2 = Path()
                    val steps = 40
                    for (i in 0..steps) {
                        val t = i / steps.toFloat()
                        val x = t * w
                        val env = sin(t * PI).toFloat()
                        val y1 = h * 0.46f + sin(t * PI * 4.5 + seed).toFloat() * h * 0.18f * env
                        val y2 = h * 0.48f + cos(t * PI * 3.5 + seed * 0.3).toFloat() * h * 0.14f * env
                        if (i == 0) {
                            path.moveTo(x, y1)
                            path2.moveTo(x, y2)
                        } else {
                            path.lineTo(x, y1)
                            path2.lineTo(x, y2)
                        }
                    }
                    drawPath(
                        path = path,
                        color = palette.accentPrimary.copy(alpha = 0.48f),
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = path2,
                        color = palette.accentSecondary.copy(alpha = 0.36f),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                else -> {
                    // Layered editorial card-stack wireframe (apps / decks / docs / websites)
                    val cardW = w * 0.44f
                    val cardH = h * 0.46f
                    val cx = w * 0.56f
                    val cy = h * 0.20f
                    drawRoundRect(
                        color = palette.accentSecondary.copy(alpha = 0.16f),
                        topLeft = Offset(cx + 16.dp.toPx(), cy + 12.dp.toPx()),
                        size = Size(cardW, cardH),
                        cornerRadius = CornerRadius(14.dp.toPx()),
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.08f),
                        topLeft = Offset(cx, cy),
                        size = Size(cardW, cardH),
                        cornerRadius = CornerRadius(14.dp.toPx())
                    )
                    drawRoundRect(
                        color = palette.accentPrimary.copy(alpha = 0.40f),
                        topLeft = Offset(cx, cy),
                        size = Size(cardW, cardH),
                        cornerRadius = CornerRadius(14.dp.toPx()),
                        style = Stroke(width = 1.3.dp.toPx())
                    )
                    drawRoundRect(
                        color = palette.accentPrimary.copy(alpha = 0.48f),
                        topLeft = Offset(cx + 14.dp.toPx(), cy + 14.dp.toPx()),
                        size = Size(cardW * 0.42f, 8.dp.toPx()),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.22f),
                        topLeft = Offset(cx + 14.dp.toPx(), cy + 30.dp.toPx()),
                        size = Size(cardW * 0.68f, 6.dp.toPx()),
                        cornerRadius = CornerRadius(3.dp.toPx())
                    )
                }
            }

            // Crisp top-edge specular highlight rim
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.24f), Color.Transparent)
                ),
                start = Offset(0f, 1f),
                end = Offset(w, 1f),
                strokeWidth = 1.dp.toPx()
            )
        }
    }
}
