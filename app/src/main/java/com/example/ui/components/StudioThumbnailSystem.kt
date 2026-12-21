package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.CreationCategory
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Explicit artifact categories recognized by the AIO thumbnail, creation card, and viewer systems.
 * Separate from pure internal code flags so UI surfaces reflect distinctive art direction per medium.
 */
enum class ArtifactCategory(val label: String, val badge: String) {
    GAME("Game", "GAME"),
    ART_IMAGE("Art & Image", "ART"),
    VIDEO("Video", "VIDEO"),
    WEBSITE("Website", "WEB"),
    APP_SOFTWARE("App & Software", "APP"),
    DOCUMENT("Document", "DOC"),
    MUSIC_AUDIO("Music & Audio", "AUDIO"),
    STUDY_MATERIAL("Study & Quiz", "STUDY"),
    COMIC("Comic", "COMIC"),
    ANIMATION_MOTION("Motion & Animation", "MOTION"),
    DIAGRAM("Diagram", "DIAGRAM"),
    THREE_D_MODEL("3D World & Model", "3D"),
    GENERAL_AIO("Creation", "AIO"),
    EXTERNAL_UNCLASSIFIED("File", "FILE")
}

/**
 * Lifecycle states tracked cleanly across draft streaming, provisional preview, capture, and fallback.
 */
enum class ThumbnailLifecycleState(val statusLabel: String) {
    GENERAL("Preparing"),
    CLASSIFYING("Detecting type"),
    CATEGORY_ASSIGNED("Designing"),
    PROVISIONAL("Building draft"),
    FINAL("Ready"),
    FALLBACK("Preview"),
    FAILED("Needs review"),
    REGENERATING("Updating")
}

data class ArtifactClassification(
    val category: ArtifactCategory,
    val confidence: Float,
    val subtitle: String,
    val isExternalOrUnsupported: Boolean = category == ArtifactCategory.EXTERNAL_UNCLASSIFIED
)

data class ThumbnailSpec(
    val category: ArtifactCategory,
    val badge: String,
    val bgStart: Color,
    val bgMid: Color,
    val bgEnd: Color,
    val accent: Color,
    val secondary: Color,
    val surfaceHighlight: Color,
    val layoutCue: String
)

data class ShineEffectConfig(
    val angleDegrees: Float = 118f,
    val bandWidthFraction: Float = 0.24f,
    val peakAlpha: Float = 0.18f,
    val durationMs: Int = 960,
    val baseIntervalMs: Long = 5_800L,
    val staggerWindowMs: Long = 3_800L
) {
    init {
        require(angleDegrees in 95f..140f)
        require(bandWidthFraction in 0.15f..0.35f)
        require(peakAlpha in 0.08f..0.28f)
        require(durationMs in 600..1500)
    }
}

sealed interface ArtifactViewRoute {
    data object InteractiveWebApp : ArtifactViewRoute
    data object ImageLightbox : ArtifactViewRoute
    data object AudioPlayer : ArtifactViewRoute
    data object VideoPlayer : ArtifactViewRoute
    data object DocumentReader : ArtifactViewRoute
    data object ExternalSystemChooser : ArtifactViewRoute
}

object ArtifactClassifier {

    private val UNSUPPORTED_EXTS = setOf(
        "bin", "apk", "exe", "dmg", "iso", "zip", "rar", "7z", "tar", "gz", "so", "dll", "class"
    )
    private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic")
    private val VIDEO_EXTS = setOf("mp4", "webm", "mkv", "mov", "3gp", "avi")
    private val AUDIO_EXTS = setOf("wav", "mp3", "m4a", "ogg", "aac", "flac", "opus")
    private val DOC_EXTS = setOf("pdf", "txt", "md", "markdown", "csv", "docx", "doc", "rtf")
    private val MODEL_3D_EXTS = setOf("obj", "glb", "gltf", "stl", "fbx", "dae")

    fun fromCreationCategory(category: CreationCategory?): ArtifactCategory = when (category) {
        CreationCategory.GAME, CreationCategory.SIMULATION -> ArtifactCategory.GAME
        CreationCategory.OPEN_WORLD -> ArtifactCategory.THREE_D_MODEL
        CreationCategory.WEBSITE -> ArtifactCategory.WEBSITE
        CreationCategory.MINI_APP, CreationCategory.PRODUCTION_APP, CreationCategory.UTILITY_DASHBOARD, CreationCategory.AI_PLAYGROUND -> ArtifactCategory.APP_SOFTWARE
        CreationCategory.DOCUMENT, CreationCategory.PRESENTATION, CreationCategory.VISUAL_NOVEL -> ArtifactCategory.DOCUMENT
        CreationCategory.MUSIC_PLAYER -> ArtifactCategory.MUSIC_AUDIO
        CreationCategory.QUIZ_FORM -> ArtifactCategory.STUDY_MATERIAL
        CreationCategory.MOTION_GRAPHIC -> ArtifactCategory.ANIMATION_MOTION
        CreationCategory.DIAGRAM, CreationCategory.DATA_VISUAL, CreationCategory.GEOMETRY -> ArtifactCategory.DIAGRAM
        null -> ArtifactCategory.GENERAL_AIO
    }

    fun classify(
        title: String = "",
        rawKind: String = "",
        arkCategory: CreationCategory? = null,
        mimeType: String = "",
        fileNameOrExt: String = "",
        partialSource: String = ""
    ): ArtifactClassification {
        val kindLow = rawKind.trim().lowercase()
        val mimeLow = mimeType.trim().lowercase()
        val ext = fileNameOrExt.trim().lowercase().substringAfterLast('.', fileNameOrExt.trim().lowercase())
        val titleLow = title.trim().lowercase()
        val sample = partialSource.take(3_600).lowercase()

        // 1. Explicit unsupported binary/archive external files get neutral unclassified fallback
        if (ext in UNSUPPORTED_EXTS || mimeLow == "application/octet-stream" || mimeLow.contains("zip")) {
            return ArtifactClassification(
                category = ArtifactCategory.EXTERNAL_UNCLASSIFIED,
                confidence = 0.92f,
                subtitle = ext.uppercase().ifBlank { "External file" },
                isExternalOrUnsupported = true
            )
        }

        // 2. Explicit media MIME types / extensions
        if (mimeLow.startsWith("image/") || ext in IMAGE_EXTS || kindLow in setOf("image", "art", "art_image", "illustration")) {
            return ArtifactClassification(ArtifactCategory.ART_IMAGE, 0.95f, "Generated image")
        }
        if (mimeLow.startsWith("video/") || ext in VIDEO_EXTS || kindLow in setOf("video", "clip", "reel")) {
            return ArtifactClassification(ArtifactCategory.VIDEO, 0.95f, "Video stream")
        }
        if (mimeLow.startsWith("audio/") || ext in AUDIO_EXTS || kindLow in setOf("audio", "music", "voice", "tts", "synth")) {
            return ArtifactClassification(ArtifactCategory.MUSIC_AUDIO, 0.95f, "Audio / synthesis")
        }
        if (ext in MODEL_3D_EXTS || mimeLow.startsWith("model/") || kindLow in setOf("3d", "3d_model", "voxel", "open_world", "world", "sandbox")) {
            return ArtifactClassification(ArtifactCategory.THREE_D_MODEL, 0.92f, "Interactive 3D")
        }
        if (mimeLow == "application/pdf" || ext in DOC_EXTS || kindLow in setOf("transcript", "document", "doc", "report", "essay", "resume", "pdf")) {
            return ArtifactClassification(ArtifactCategory.DOCUMENT, 0.90f, "Document & text")
        }

        // 3. Explicit Ark category or strong kind string
        if (arkCategory != null) {
            // Refine CreationCategory edge cases with prompt/title/source signals
            if (titleLow.contains("comic") || titleLow.contains("manga") || sample.contains("speech-bubble") || sample.contains("comic-panel")) {
                return ArtifactClassification(ArtifactCategory.COMIC, 0.88f, "Sequential comic")
            }
            if (sample.contains("webgl") || sample.contains("three.js") || sample.contains("voxel") || sample.contains("pointscape")) {
                return ArtifactClassification(ArtifactCategory.THREE_D_MODEL, 0.90f, "3D scene")
            }
            if (arkCategory == CreationCategory.MINI_APP || arkCategory == CreationCategory.PRODUCTION_APP) {
                if (sample.contains("<nav") && (sample.contains("<footer") || sample.contains("<section")) ||
                    (sample.contains("<header") && sample.contains("<footer"))
                ) {
                    return ArtifactClassification(ArtifactCategory.WEBSITE, 0.86f, "Website")
                }
                if (sample.contains("@media print") || (sample.contains("<article") && !sample.contains("<canvas"))) {
                    return ArtifactClassification(ArtifactCategory.DOCUMENT, 0.84f, "Document")
                }
            }
            val mapped = fromCreationCategory(arkCategory)
            return ArtifactClassification(mapped, 0.90f, mapped.label)
        }

        if (kindLow.isNotBlank()) {
            val fromKind = when {
                kindLow.contains("comic") || kindLow.contains("manga") -> ArtifactCategory.COMIC
                kindLow.contains("3d") || kindLow.contains("voxel") || kindLow.contains("world") -> ArtifactCategory.THREE_D_MODEL
                kindLow.contains("motion") || kindLow.contains("anim") -> ArtifactCategory.ANIMATION_MOTION
                kindLow.contains("study") || kindLow.contains("flash") || kindLow.contains("quiz") -> ArtifactCategory.STUDY_MATERIAL
                kindLow.contains("diag") || kindLow.contains("flow") || kindLow.contains("chart") || kindLow.contains("map") -> ArtifactCategory.DIAGRAM
                kindLow.contains("music") || kindLow.contains("audio") || kindLow.contains("synth") || kindLow.contains("beat") -> ArtifactCategory.MUSIC_AUDIO
                kindLow.contains("video") || kindLow.contains("movie") -> ArtifactCategory.VIDEO
                kindLow.contains("web") || kindLow.contains("site") || kindLow.contains("landing") -> ArtifactCategory.WEBSITE
                kindLow.contains("doc") || kindLow.contains("story") || kindLow.contains("note") || kindLow.contains("slide") -> ArtifactCategory.DOCUMENT
                kindLow.contains("game") || kindLow.contains("arcade") || kindLow.contains("platform") -> ArtifactCategory.GAME
                kindLow.contains("app") || kindLow.contains("tool") || kindLow.contains("dash") -> ArtifactCategory.APP_SOFTWARE
                kindLow.contains("art") || kindLow.contains("img") -> ArtifactCategory.ART_IMAGE
                else -> null
            }
            if (fromKind != null) {
                return ArtifactClassification(fromKind, 0.86f, fromKind.label)
            }
        }

        // 4. Inspect partial code/title signals during live streaming
        val combined = "$titleLow\n$sample"
        return when {
            combined.isBlank() -> ArtifactClassification(ArtifactCategory.GENERAL_AIO, 0.25f, "Creating")
            combined.contains("comic") || combined.contains("manga") -> ArtifactClassification(ArtifactCategory.COMIC, 0.78f, "Comic")
            combined.contains("webgl") || combined.contains("voxel") || combined.contains("minecraft") || combined.contains("three.") ->
                ArtifactClassification(ArtifactCategory.THREE_D_MODEL, 0.80f, "3D World")
            combined.contains("mediarecorder") || combined.contains("capturestream") -> ArtifactClassification(ArtifactCategory.VIDEO, 0.76f, "Video")
            combined.contains("@keyframes") && (combined.contains("<svg") || combined.contains("timeline")) ->
                ArtifactClassification(ArtifactCategory.ANIMATION_MOTION, 0.76f, "Motion art")
            combined.contains("audiocontext") || combined.contains("sequencer") || combined.contains("synth") || combined.contains("bpm") ->
                ArtifactClassification(ArtifactCategory.MUSIC_AUDIO, 0.78f, "Audio studio")
            combined.contains("flashcard") || combined.contains("quiz") -> ArtifactClassification(ArtifactCategory.STUDY_MATERIAL, 0.78f, "Study deck")
            combined.contains("<svg") && (combined.contains("node") || combined.contains("flowchart") || combined.contains("diagram")) ->
                ArtifactClassification(ArtifactCategory.DIAGRAM, 0.76f, "Diagram")
            combined.contains("<canvas") && (combined.contains("score") || combined.contains("jump") || combined.contains("enemy") || combined.contains("player") || combined.contains("game")) ->
                ArtifactClassification(ArtifactCategory.GAME, 0.82f, "Playable game")
            combined.contains("<nav") || (combined.contains("<header") && combined.contains("<footer")) ->
                ArtifactClassification(ArtifactCategory.WEBSITE, 0.78f, "Website")
            combined.contains("@media print") || combined.contains("<article") ->
                ArtifactClassification(ArtifactCategory.DOCUMENT, 0.74f, "Document")
            combined.contains("<html") || combined.contains("<!doctype") || combined.contains("<ui>") || combined.contains("<logic>") ->
                ArtifactClassification(ArtifactCategory.APP_SOFTWARE, 0.68f, "Interactive app")
            else -> ArtifactClassification(ArtifactCategory.GENERAL_AIO, 0.40f, "Creation")
        }
    }
}

object ThumbnailRegistry {

    fun specFor(
        category: ArtifactCategory,
        state: ThumbnailLifecycleState = ThumbnailLifecycleState.FINAL
    ): ThumbnailSpec {
        if (state == ThumbnailLifecycleState.GENERAL || state == ThumbnailLifecycleState.CLASSIFYING) {
            return generalSpec
        }
        if (category == ArtifactCategory.EXTERNAL_UNCLASSIFIED || state == ThumbnailLifecycleState.FALLBACK) {
            return externalFallbackSpec
        }
        return when (category) {
            ArtifactCategory.GAME -> ThumbnailSpec(
                category, "GAME",
                bgStart = Color(0xFFFF6A3D), bgMid = Color(0xFFFF7A52), bgEnd = Color(0xFFE0522A),
                accent = Color(0xFFFFD23F), secondary = Color(0xFF2FB36D),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Arcade gamepad + XP confetti + die & gem"
            )
            ArtifactCategory.ART_IMAGE -> ThumbnailSpec(
                category, "ART",
                bgStart = Color(0xFFFFC533), bgMid = Color(0xFFFFCF54), bgEnd = Color(0xFFE8A918),
                accent = Color(0xFFFF8FB1), secondary = Color(0xFF3F6BF5),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Editorial easel + paintbrush & palette"
            )
            ArtifactCategory.VIDEO -> ThumbnailSpec(
                category, "VIDEO",
                bgStart = Color(0xFFE5384F), bgMid = Color(0xFFED4E63), bgEnd = Color(0xFFC4253B),
                accent = Color(0xFFFFD23F), secondary = Color(0xFF27A99A),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Cinema slate + dusk mountain player"
            )
            ArtifactCategory.WEBSITE -> ThumbnailSpec(
                category, "WEB",
                bgStart = Color(0xFF3F6BF5), bgMid = Color(0xFF547DF7), bgEnd = Color(0xFF2B52D4),
                accent = Color(0xFFFFD23F), secondary = Color(0xFFFF8FB1),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Browser chrome + interactive cursor & code badge"
            )
            ArtifactCategory.APP_SOFTWARE -> ThumbnailSpec(
                category, "APP",
                bgStart = Color(0xFF3F6BF5), bgMid = Color(0xFF567FF7), bgEnd = Color(0xFF274AC2),
                accent = Color(0xFF27A99A), secondary = Color(0xFFFFD23F),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Modular workspace cards + interactive toggle"
            )
            ArtifactCategory.DOCUMENT -> ThumbnailSpec(
                category, "DOC",
                bgStart = Color(0xFFE0CFA5), bgMid = Color(0xFFE8DAB6), bgEnd = Color(0xFFCBB686),
                accent = Color(0xFFFF6A3D), secondary = Color(0xFF3F6BF5),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Editorial sheet + bar chart + ink signature & seal"
            )
            ArtifactCategory.MUSIC_AUDIO -> ThumbnailSpec(
                category, "AUDIO",
                bgStart = Color(0xFF2FB36D), bgMid = Color(0xFF3DC27B), bgEnd = Color(0xFF219657),
                accent = Color(0xFFFFD23F), secondary = Color(0xFFFF8FB1),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Pulsing headphones + sound arcs + EQ pill player"
            )
            ArtifactCategory.STUDY_MATERIAL -> ThumbnailSpec(
                category, "STUDY",
                bgStart = Color(0xFF7CC6EA), bgMid = Color(0xFF8FD1F0), bgEnd = Color(0xFF5BAED8),
                accent = Color(0xFFE5384F), secondary = Color(0xFFFFD23F),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Open crimson folio + animated pencil & ink notes"
            )
            ArtifactCategory.COMIC -> ThumbnailSpec(
                category, "COMIC",
                bgStart = Color(0xFFFF8FB1), bgMid = Color(0xFFFFA3BF), bgEnd = Color(0xFFE86F94),
                accent = Color(0xFFFFD23F), secondary = Color(0xFFE5384F),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "3-panel comic page + speech bubble + POW star"
            )
            ArtifactCategory.ANIMATION_MOTION -> ThumbnailSpec(
                category, "MOTION",
                bgStart = Color(0xFF8D6BF2), bgMid = Color(0xFF9E80F5), bgEnd = Color(0xFF724EE0),
                accent = Color(0xFFFFD23F), secondary = Color(0xFFFF8FB1),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Squash-stretch bouncing ball + keyframe scrubber"
            )
            ArtifactCategory.DIAGRAM -> ThumbnailSpec(
                category, "DIAGRAM",
                bgStart = Color(0xFF27A99A), bgMid = Color(0xFF35BAAB), bgEnd = Color(0xFF1B8A7D),
                accent = Color(0xFFFFD23F), secondary = Color(0xFF3F6BF5),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Node topology + inked flow connectors"
            )
            ArtifactCategory.THREE_D_MODEL -> ThumbnailSpec(
                category, "3D",
                bgStart = Color(0xFF3F6BF5), bgMid = Color(0xFF567DF5), bgEnd = Color(0xFF284DC4),
                accent = Color(0xFFFFD23F), secondary = Color(0xFF8D6BF2),
                surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Isometric faceted prism + orbiting halo"
            )
            ArtifactCategory.GENERAL_AIO -> generalSpec
            ArtifactCategory.EXTERNAL_UNCLASSIFIED -> externalFallbackSpec
        }
    }

    private val generalSpec = ThumbnailSpec(
        ArtifactCategory.GENERAL_AIO, "AIO",
        bgStart = Color(0xFFC3C8D4), bgMid = Color(0xFFCED3DE), bgEnd = Color(0xFFA9B0C0),
        accent = Color(0xFFFFD23F), secondary = Color(0xFFFF8FB1),
        surfaceHighlight = Color(0xFFF6EFE0), layoutCue = "Surprise crate popping geometric artifacts"
    )

    private val externalFallbackSpec = ThumbnailSpec(
        ArtifactCategory.EXTERNAL_UNCLASSIFIED, "FILE",
        bgStart = Color(0xFF171A21), bgMid = Color(0xFF222631), bgEnd = Color(0xFF12151B),
        accent = Color(0xFF94A3B8), secondary = Color(0xFF64748B),
        surfaceHighlight = Color(0xFFE2E8F0), layoutCue = "Calm neutral container badge"
    )
}

object ShineEffectRenderer {
    fun isReducedMotionEnabled(context: Context): Boolean {
        return runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Occasional subtle angled reflection sweep across creation cards.
 * Automatically pauses off-screen, on lifecycle pause, or when system reduced-motion is active.
 * Performs zero per-frame bitmap allocations.
 */
fun Modifier.subtleCardShine(
    seedKey: String,
    isOnScreen: Boolean = true,
    shineBurstKey: Int = 0,
    config: ShineEffectConfig = ShineEffectConfig()
): Modifier = composed {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = remember(context) { ShineEffectRenderer.isReducedMotionEnabled(context) }
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var inViewport by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val progress = remember(seedKey) { Animatable(-0.35f) }
    val active = isOnScreen && inViewport && isResumed && !reducedMotion

    LaunchedEffect(active, seedKey, config, shineBurstKey) {
        if (!active) {
            progress.snapTo(-0.35f)
            return@LaunchedEffect
        }
        if (shineBurstKey > 0) {
            progress.snapTo(-0.35f)
            progress.animateTo(
                targetValue = 1.35f,
                animationSpec = tween(durationMillis = config.durationMs, easing = FastOutSlowInEasing)
            )
            progress.snapTo(-0.35f)
        }
        val stagger = (abs(seedKey.hashCode()).toLong() % config.staggerWindowMs)
        delay(900L + (stagger / 2L))
        while (isActive) {
            progress.snapTo(-0.35f)
            progress.animateTo(
                targetValue = 1.35f,
                animationSpec = tween(durationMillis = config.durationMs, easing = FastOutSlowInEasing)
            )
            progress.snapTo(-0.35f)
            delay(config.baseIntervalMs + stagger)
        }
    }

    onGloballyPositioned { coords ->
        if (coords.isAttached) {
            val rect = coords.boundsInWindow()
            val viewH = hostView.height.toFloat().coerceAtLeast(1f)
            val viewW = hostView.width.toFloat().coerceAtLeast(1f)
            inViewport = rect.bottom > 0f && rect.top < viewH && rect.right > 0f && rect.left < viewW
        } else {
            inViewport = false
        }
    }.drawWithContent {
        drawContent()
        val p = progress.value
        if (active && p > -0.32f && p < 1.32f) {
            val w = size.width
            val h = size.height
            val rad = (config.angleDegrees - 90f) * (PI / 180.0)
            val dx = cos(rad).toFloat() * h * 0.55f
            val centerX = w * p
            val bandHalfW = w * config.bandWidthFraction * 0.5f

            val brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.35f to Color.White.copy(alpha = config.peakAlpha * 0.35f),
                    0.50f to Color.White.copy(alpha = config.peakAlpha),
                    0.65f to Color.White.copy(alpha = config.peakAlpha * 0.35f),
                    1.0f to Color.Transparent
                ),
                start = Offset(centerX - bandHalfW - dx * 0.5f, 0f),
                end = Offset(centerX + bandHalfW + dx * 0.5f, h)
            )
            drawRect(brush = brush, size = size)
        }
    }
}

private data class SparkleSeed(
    val xFrac: Float,
    val yFrac: Float,
    val phaseOffset: Float,
    val maxRadiusDp: Float
)

private fun DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    alpha: Float,
    rotationDeg: Float,
    tint: Color
) {
    if (radius <= 0.4f || alpha <= 0.02f) return
    val inner = radius * 0.22f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(tint.copy(alpha = alpha * 0.45f), Color.Transparent),
            center = center,
            radius = radius * 1.45f
        ),
        center = center,
        radius = radius * 1.45f
    )
    withTransform({ rotate(rotationDeg, pivot = center) }) {
        drawPath(path = path, color = Color.White.copy(alpha = alpha), style = Fill)
    }
}

/**
 * Editorial 4-point twinkling sparkles shown during live artifact drafting and bursting when finalized.
 */
@Composable
fun TwinklingSparkleOverlay(
    active: Boolean,
    burstKey: Int = 0,
    seedKey: String = "",
    accent: Color = Color(0xFFE0F2FE),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { ShineEffectRenderer.isReducedMotionEnabled(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) isResumed = true
            else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) isResumed = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val seeds = remember(seedKey) {
        val base = abs(seedKey.hashCode())
        List(7) { i ->
            val h1 = abs((base * 31 + i * 977) % 1000) / 1000f
            val h2 = abs((base * 17 + i * 613) % 1000) / 1000f
            SparkleSeed(
                xFrac = 0.08f + h1 * 0.84f,
                yFrac = 0.09f + h2 * 0.80f,
                phaseOffset = i / 7f,
                maxRadiusDp = 5.5f + ((i % 3) * 2.5f)
            )
        }
    }

    val burstAnim = remember { Animatable(0f) }
    LaunchedEffect(burstKey) {
        if (burstKey > 0 && !reducedMotion) {
            burstAnim.snapTo(0f)
            burstAnim.animateTo(1f, tween(durationMillis = 1250, easing = FastOutSlowInEasing))
        }
    }

    val phase = if (active && isResumed && !reducedMotion) {
        rememberInfiniteTransition(label = "twinkle_sparkle").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "twinkle_phase"
        ).value
    } else {
        0f
    }

    if (reducedMotion || (!active && burstAnim.value <= 0.01f && burstKey == 0)) return

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas

        if (active && isResumed) {
            seeds.forEach { sp ->
                val localT = (phase + sp.phaseOffset) % 1f
                // Smooth bell curve: 0 -> 1 -> 0
                val life = sin(localT * PI).toFloat().coerceIn(0f, 1f)
                val r = sp.maxRadiusDp.dp.toPx() * life
                drawFourPointSparkle(
                    center = Offset(w * sp.xFrac, h * sp.yFrac),
                    radius = r,
                    alpha = (life * 0.92f).coerceIn(0f, 1f),
                    rotationDeg = localT * 90f,
                    tint = accent
                )
            }
        }

        val b = burstAnim.value
        if (burstKey > 0 && b in 0.01f..0.99f) {
            val burstAlpha = sin(b * PI).toFloat().coerceIn(0f, 1f)
            repeat(10) { idx ->
                val angle = (idx / 10f) * (2f * PI.toFloat())
                val spread = (0.14f + b * 0.30f)
                val bx = w * (0.5f + cos(angle) * spread)
                val by = h * (0.5f + sin(angle) * spread)
                val r = (7f + (idx % 3) * 3f).dp.toPx() * burstAlpha
                drawFourPointSparkle(
                    center = Offset(bx, by),
                    radius = r,
                    alpha = burstAlpha * 0.95f,
                    rotationDeg = b * 110f + idx * 18f,
                    tint = Color.White
                )
            }
        }
    }
}

private object EditorialColors {
    val Ink = Color(0xFF16120E)
    val InkShadow = Color(0x4D16120E)
    val Paper = Color(0xFFF6EFE0)
    val Gold = Color(0xFFFFD23F)
    val Pink = Color(0xFFFF8FB1)
    val Blue = Color(0xFF3F6BF5)
    val Green = Color(0xFF2FB36D)
    val Orange = Color(0xFFFF6A3D)
    val Teal = Color(0xFF27A99A)
    val Violet = Color(0xFF8D6BF2)
    val Red = Color(0xFFE5384F)
    val Sky = Color(0xFFA9D8F0)
    val Tan = Color(0xFFE0CFA5)
    val StudyBlue = Color(0xFF7CC6EA)
    val Slate = Color(0xFFC3C8D4)
}

/**
 * Renders distinct, bold neo-editorial 400x300 vector artwork matching AIO Creations HTML specs:
 * halftone stipple, spotlight halo, bold #16120E ink outlines, offset drop shadows,
 * and looping keyframe-choreographed motion for every artifact medium.
 */
@Composable
fun ThumbnailRenderer(
    category: ArtifactCategory,
    lifecycleState: ThumbnailLifecycleState = ThumbnailLifecycleState.FINAL,
    seedKey: String = "",
    accentOverride: Color? = null,
    secondaryOverride: Color? = null,
    bgDeepOverride: Color? = null,
    bgMidOverride: Color? = null,
    formatTag: String = "",
    animated: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { ShineEffectRenderer.isReducedMotionEnabled(context) }
    val spec = remember(category, lifecycleState) { ThumbnailRegistry.specFor(category, lifecycleState) }
    val seed = remember(seedKey, category) { abs((seedKey + category.name).hashCode()) }
    val usePhotoCamera = remember(category, seedKey, formatTag, seed) {
        category == ArtifactCategory.ART_IMAGE && (
            formatTag.contains("photo", true) ||
                formatTag.contains("image", true) ||
                seedKey.contains("photo", true) ||
                seedKey.contains("camera", true) ||
                seedKey.contains("portrait", true) ||
                seedKey.contains("snapshot", true) ||
                (seed % 2 == 1 && !seedKey.contains("paint", true) && !seedKey.contains("art", true))
            )
    }

    val effectiveBg = remember(category, seed, bgDeepOverride, spec, usePhotoCamera) {
        when {
            category == ArtifactCategory.EXTERNAL_UNCLASSIFIED || lifecycleState == ThumbnailLifecycleState.FALLBACK ->
                bgDeepOverride ?: spec.bgStart
            usePhotoCamera -> if ((seed / 3) % 2 == 0) EditorialColors.Teal else EditorialColors.Blue
            (seed / 30) % 3 != 0 -> when (category) {
                ArtifactCategory.GAME -> EditorialColors.Green
                ArtifactCategory.ART_IMAGE -> EditorialColors.Orange
                ArtifactCategory.VIDEO -> EditorialColors.Teal
                ArtifactCategory.WEBSITE -> EditorialColors.Red
                ArtifactCategory.DOCUMENT -> EditorialColors.StudyBlue
                ArtifactCategory.MUSIC_AUDIO -> EditorialColors.Gold
                ArtifactCategory.STUDY_MATERIAL -> EditorialColors.Pink
                ArtifactCategory.COMIC -> EditorialColors.Gold
                ArtifactCategory.ANIMATION_MOTION -> EditorialColors.Green
                else -> spec.bgStart
            }
            else -> spec.bgStart
        }
    }

    val cycleMs = remember(category, usePhotoCamera) {
        when {
            usePhotoCamera -> 9_000
            category == ArtifactCategory.GAME -> 9_000
            category == ArtifactCategory.ART_IMAGE -> 11_000
            category == ArtifactCategory.VIDEO -> 10_000
            category == ArtifactCategory.DOCUMENT -> 10_000
            category == ArtifactCategory.MUSIC_AUDIO -> 10_000
            category == ArtifactCategory.STUDY_MATERIAL -> 11_000
            category == ArtifactCategory.COMIC -> 9_000
            category == ArtifactCategory.ANIMATION_MOTION -> 8_000
            else -> 9_000
        }
    }

    val animPhase = if (animated && !reducedMotion) {
        rememberInfiniteTransition(label = "editorial_thumb_motion").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = cycleMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "editorial_thumb_phase"
        ).value
    } else {
        // Rich mid-cycle frozen pose for reduced-motion or static renders
        when (category) {
            ArtifactCategory.GAME -> 0.42f
            ArtifactCategory.ART_IMAGE -> if (usePhotoCamera) 0.56f else 0.72f
            ArtifactCategory.VIDEO -> 0.46f
            ArtifactCategory.DOCUMENT -> 0.75f
            ArtifactCategory.MUSIC_AUDIO -> 0.48f
            ArtifactCategory.STUDY_MATERIAL -> 0.62f
            ArtifactCategory.COMIC -> 0.58f
            ArtifactCategory.ANIMATION_MOTION -> 0.35f
            else -> 0.40f
        }
    }

    val effectiveTimeSec = ((animPhase + ((seed % 4) * 0.08f)) % 1f) * (cycleMs / 1000f)

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 2f || h <= 2f) return@Canvas

            if (category == ArtifactCategory.EXTERNAL_UNCLASSIFIED || lifecycleState == ThumbnailLifecycleState.FALLBACK) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(spec.bgStart, spec.bgMid, spec.bgEnd),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                )
                drawExternalFallbackMotif(w, h, accentOverride ?: spec.accent, secondaryOverride ?: spec.secondary)
                return@Canvas
            }

            val sx = w / 400f
            val sy = h / 300f

            withTransform({ scale(sx, sy, pivot = Offset.Zero) }) {
                // Bold saturated editorial field
                drawRect(color = effectiveBg, topLeft = Offset.Zero, size = Size(400f, 300f))

                // Subtle angled halftone dot cluster in lower-left quadrant
                for (row in 0..15) {
                    for (col in 0..16) {
                        val hx = col * 11f - 8f
                        val hy = 135f + row * 11f
                        val distSq = hx * hx + (300f - hy) * (300f - hy)
                        if (distSq <= 198f * 198f) {
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.14f),
                                radius = 1.8f,
                                center = Offset(hx, hy)
                            )
                        }
                    }
                }

                // Soft central luminous spotlight circle
                drawCircle(
                    color = Color.White.copy(alpha = 0.16f),
                    radius = 116f,
                    center = Offset(200f, 148f)
                )

                when {
                    lifecycleState == ThumbnailLifecycleState.GENERAL ||
                        lifecycleState == ThumbnailLifecycleState.CLASSIFYING ||
                        category == ArtifactCategory.GENERAL_AIO ->
                        drawSurpriseBoxScene(effectiveTimeSec)
                    category == ArtifactCategory.GAME -> drawEditorialGameScene(effectiveTimeSec)
                    usePhotoCamera -> drawEditorialImageCameraScene(effectiveTimeSec)
                    category == ArtifactCategory.ART_IMAGE -> drawEditorialArtworkScene(effectiveTimeSec)
                    category == ArtifactCategory.VIDEO -> drawEditorialVideoScene(effectiveTimeSec)
                    category == ArtifactCategory.WEBSITE -> drawEditorialWebsiteScene(effectiveTimeSec)
                    category == ArtifactCategory.APP_SOFTWARE -> drawEditorialAppScene(effectiveTimeSec)
                    category == ArtifactCategory.DOCUMENT -> drawEditorialDocumentScene(effectiveTimeSec)
                    category == ArtifactCategory.MUSIC_AUDIO -> drawEditorialMusicScene(effectiveTimeSec)
                    category == ArtifactCategory.STUDY_MATERIAL -> drawEditorialStudyScene(effectiveTimeSec)
                    category == ArtifactCategory.COMIC -> drawEditorialComicScene(effectiveTimeSec)
                    category == ArtifactCategory.ANIMATION_MOTION -> drawEditorialAnimationScene(effectiveTimeSec)
                    category == ArtifactCategory.DIAGRAM -> drawEditorialDiagramScene(effectiveTimeSec)
                    category == ArtifactCategory.THREE_D_MODEL -> drawEditorial3DScene(effectiveTimeSec)
                    else -> drawSurpriseBoxScene(effectiveTimeSec)
                }
            }
        }
    }
}

private fun easeOutCubic(t: Float): Float {
    val c = 1f - t.coerceIn(0f, 1f)
    return 1f - c * c * c
}

private fun segProgress(timeSec: Float, start: Float, end: Float): Float {
    if (end <= start) return if (timeSec >= start) 1f else 0f
    return ((timeSec - start) / (end - start)).coerceIn(0f, 1f)
}

private fun DrawScope.inkRect(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    r: Float,
    fill: Color,
    withShadow: Boolean = false
) {
    if (withShadow) {
        drawRoundRect(
            color = EditorialColors.InkShadow,
            topLeft = Offset(x + 6f, y + 7f),
            size = Size(w, h),
            cornerRadius = CornerRadius(r, r)
        )
    }
    if (fill != Color.Transparent) {
        drawRoundRect(
            color = fill,
            topLeft = Offset(x, y),
            size = Size(w, h),
            cornerRadius = CornerRadius(r, r)
        )
    }
    drawRoundRect(
        color = EditorialColors.Ink,
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = CornerRadius(r, r),
        style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.inkCircle(
    cx: Float,
    cy: Float,
    r: Float,
    fill: Color,
    withShadow: Boolean = false
) {
    if (withShadow) {
        drawCircle(color = EditorialColors.InkShadow, radius = r, center = Offset(cx + 6f, cy + 7f))
    }
    if (fill != Color.Transparent) {
        drawCircle(color = fill, radius = r, center = Offset(cx, cy))
    }
    drawCircle(
        color = EditorialColors.Ink,
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = 3.5f)
    )
}

private fun DrawScope.inkPath(
    path: Path,
    fill: Color,
    withShadow: Boolean = false,
    strokeW: Float = 3.5f
) {
    if (withShadow) {
        withTransform({ translate(left = 6f, top = 7f) }) {
            drawPath(path, color = EditorialColors.InkShadow)
        }
    }
    if (fill != Color.Transparent) {
        drawPath(path, color = fill)
    }
    drawPath(
        path,
        color = EditorialColors.Ink,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun buildStarPath(cx: Float, cy: Float, points: Int, outerR: Float, innerR: Float): Path {
    val p = Path()
    for (k in 0 until points * 2) {
        val angle = (k.toFloat() / (points * 2f)) * (2f * PI.toFloat())
        val rad = if (k % 2 == 0) outerR else innerR
        val x = cx + cos(angle) * rad
        val y = cy + sin(angle) * rad
        if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    return p
}

private fun DrawScope.drawEditorialGameScene(t: Float) {
    // Ground shadow
    val shAlpha = segProgress(t, 0.2f, 0.7f) * (1f - segProgress(t, 8.1f, 8.6f))
    if (shAlpha > 0.01f) {
        drawOval(
            color = Color.Black.copy(alpha = 0.18f * shAlpha),
            topLeft = Offset(108f, 265f),
            size = Size(184f, 18f)
        )
    }

    // Perimeter controller symbols
    val symScale = easeOutCubic(segProgress(t, 1.0f, 1.4f)) * (1f - segProgress(t, 8.0f, 8.5f))
    if (symScale > 0.01f) {
        val stroke = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({ scale(symScale, symScale, Offset(62f, 206f)) }) {
            drawCircle(EditorialColors.Ink, radius = 9f, center = Offset(62f, 206f), style = stroke)
        }
        withTransform({ scale(symScale, symScale, Offset(338f, 210f)) }) {
            val tri = Path().apply { moveTo(338f, 200f); lineTo(348f, 217f); lineTo(328f, 217f); close() }
            drawPath(tri, EditorialColors.Ink, style = stroke)
        }
        withTransform({ scale(symScale, symScale, Offset(328f, 258f)) }) {
            drawLine(EditorialColors.Ink, Offset(322f, 252f), Offset(335f, 265f), 3.5f, StrokeCap.Round)
            drawLine(EditorialColors.Ink, Offset(335f, 252f), Offset(322f, 265f), 3.5f, StrokeCap.Round)
        }
        withTransform({ scale(symScale, symScale, Offset(81f, 255f)) }) {
            drawRoundRect(EditorialColors.Ink, Offset(74f, 248f), Size(15f, 15f), CornerRadius(3f, 3f), style = stroke)
        }
    }

    // Top XP bar filling in 4 steps + confetti explosion at t ~ 2.8s
    val xpVis = segProgress(t, 0.8f, 1.05f) * (1f - segProgress(t, 8.0f, 8.6f))
    if (xpVis > 0.01f) {
        val fillFrac = when {
            t < 1.1f -> 0f
            t < 1.4f -> 0.25f * segProgress(t, 1.1f, 1.4f)
            t < 1.85f -> 0.25f + 0.25f * segProgress(t, 1.55f, 1.85f)
            t < 2.30f -> 0.50f + 0.25f * segProgress(t, 2.0f, 2.30f)
            t < 2.75f -> 0.75f + 0.25f * segProgress(t, 2.45f, 2.75f)
            else -> 1f
        }
        inkRect(124f, 38f, 152f, 16f, 8f, EditorialColors.Paper, withShadow = true)
        drawRoundRect(
            color = EditorialColors.Green,
            topLeft = Offset(128f, 42f),
            size = Size(144f * fillFrac, 8f),
            cornerRadius = CornerRadius(4f, 4f)
        )
        if (t in 2.75f..3.8f) {
            val cf = segProgress(t, 2.75f, 3.8f)
            val cfAlpha = sin(cf * PI).toFloat().coerceIn(0f, 1f)
            val cols = listOf(EditorialColors.Gold, EditorialColors.Pink, EditorialColors.Blue, EditorialColors.Green)
            for (i in 0 until 8) {
                val a = (i / 8f) * 2f * PI.toFloat()
                val dx = cos(a) * 95f * cf
                val dy = (sin(a) * 62f - 10f) * cf
                val starP = buildStarPath(200f + dx, 46f + dy, 4, 13f * (1f - cf * 0.4f), 4.5f)
                drawPath(starP, cols[i % cols.size].copy(alpha = cfAlpha))
                drawPath(starP, EditorialColors.Ink.copy(alpha = cfAlpha), style = Stroke(1.5f))
            }
        }
    }

    // Rolling Die dropping from left
    val dieAlpha = if (t < 3.9f || t > 8.6f) 0f else (1f - segProgress(t, 8.0f, 8.6f))
    if (dieAlpha > 0.02f) {
        val enter = easeOutCubic(segProgress(t, 4.0f, 4.65f))
        val bounceY = -abs(sin(segProgress(t, 4.5f, 5.4f) * PI).toFloat()) * 22f
        val dieX = -170f * (1f - enter)
        val dieY = 30f * (1f - enter) + bounceY
        val dieRot = -360f * (1f - enter) - 14f
        withTransform({
            translate(86f + dieX, 86f + dieY)
            rotate(dieRot, Offset.Zero)
        }) {
            inkRect(-27f, -27f, 54f, 54f, 12f, EditorialColors.Gold, withShadow = true)
            listOf(-13f to -13f, 13f to -13f, 0f to 0f, -13f to 13f, 13f to 13f).forEach { (px, py) ->
                drawCircle(EditorialColors.Ink, radius = 4.5f, center = Offset(px, py))
            }
        }
    }

    // Floating Diamond Gem on top-right
    if (t in 5.2f..8.6f) {
        val enter = easeOutCubic(segProgress(t, 5.3f, 5.95f))
        val fadeOut = 1f - segProgress(t, 8.0f, 8.6f)
        val bobY = sin((t - 5.3f) * 2.1f) * 6f
        val gy = 70f - 120f * (1f - enter) + bobY
        withTransform({ scale(fadeOut, fadeOut, Offset(316f, gy)) }) {
            val gemPath = Path().apply {
                moveTo(316f, gy - 30f); lineTo(336f, gy); lineTo(316f, gy + 32f); lineTo(296f, gy); close()
            }
            inkPath(gemPath, EditorialColors.Blue, withShadow = true)
            val facet = Path().apply {
                moveTo(316f, gy - 30f); lineTo(336f, gy); lineTo(316f, gy); close()
            }
            drawPath(facet, Color.White.copy(alpha = 0.55f))
        }
        if (t in 5.85f..6.55f) {
            val sp = segProgress(t, 5.85f, 6.55f)
            val spScale = sin(sp * PI).toFloat() * 1.25f
            withTransform({ rotate(sp * 45f, Offset(316f, 70f)); scale(spScale, spScale, Offset(316f, 70f)) }) {
                drawPath(buildStarPath(316f, 70f, 4, 28f, 5f), Color.White)
            }
        }
    }

    // Center Gamepad rising + press shake + button ripples
    val padEnter = easeOutCubic(segProgress(t, 0.1f, 0.95f))
    val padExit = segProgress(t, 8.0f, 8.6f)
    val shakeX = if (t in 6.65f..7.25f) sin((t - 6.65f) * 42f) * 3f else 0f
    val padY = 65f * (1f - padEnter) + 40f * padExit
    val padScale = (0.9f + 0.1f * padEnter) * (1f - 0.12f * padExit)
    if (padEnter > 0.02f && padExit < 0.99f) {
        withTransform({
            translate(shakeX, padY)
            scale(padScale, padScale, Offset(200f, 170f))
        }) {
            inkRect(124f, 84f, 58f, 17f, 8.5f, EditorialColors.Pink, withShadow = true)
            inkRect(218f, 84f, 58f, 17f, 8.5f, EditorialColors.Pink, withShadow = true)
            val body = Path().apply {
                moveTo(110f, 122f)
                quadraticTo(110f, 102f, 135f, 102f)
                lineTo(265f, 102f)
                quadraticTo(290f, 102f, 290f, 122f)
                lineTo(306f, 202f)
                quadraticTo(311f, 240f, 285f, 240f)
                quadraticTo(262f, 240f, 250f, 210f)
                quadraticTo(245f, 200f, 232f, 200f)
                lineTo(168f, 200f)
                quadraticTo(155f, 200f, 150f, 210f)
                quadraticTo(138f, 240f, 115f, 240f)
                quadraticTo(89f, 240f, 94f, 202f)
                close()
            }
            inkPath(body, EditorialColors.Paper, withShadow = true)

            // D-pad tilting
            val dpTilt = if (t in 3.0f..4.4f) sin((t - 3.0f) * 4.5f) * 6f else 0f
            withTransform({ rotate(dpTilt, Offset(146f, 154f)) }) {
                val dpad = Path().apply {
                    moveTo(139f, 135f); lineTo(153f, 135f); lineTo(153f, 147f); lineTo(165f, 147f)
                    lineTo(165f, 161f); lineTo(153f, 161f); lineTo(153f, 173f); lineTo(139f, 173f)
                    lineTo(139f, 161f); lineTo(127f, 161f); lineTo(127f, 147f); lineTo(139f, 147f)
                    close()
                }
                drawPath(dpad, EditorialColors.Ink)
            }

            // Face buttons with press pulse + expanding white ripple rings
            val btns = listOf(
                Triple(254f, 135f, EditorialColors.Gold),
                Triple(254f, 171f, EditorialColors.Blue),
                Triple(236f, 153f, EditorialColors.Pink),
                Triple(272f, 153f, EditorialColors.Green)
            )
            btns.forEachIndexed { i, (bx, by, col) ->
                val bt = 1.1f + i * 0.45f
                val press = if (t in bt..(bt + 0.35f)) {
                    1f - 0.28f * sin(segProgress(t, bt, bt + 0.35f) * PI).toFloat()
                } else 1f
                withTransform({ scale(press, press, Offset(bx, by)) }) {
                    inkCircle(bx, by, 9f, col)
                }
                if (t in (bt + 0.1f)..(bt + 0.6f)) {
                    val rp = segProgress(t, bt + 0.1f, bt + 0.6f)
                    drawCircle(
                        color = Color.White.copy(alpha = (1f - rp) * 0.9f),
                        radius = 9f * (1f + rp * 1.6f),
                        center = Offset(bx, by),
                        style = Stroke(width = 3f)
                    )
                }
            }

            // Center menu pills & animated thumbsticks
            drawRoundRect(EditorialColors.Ink, Offset(184f, 140f), Size(12f, 5f), CornerRadius(2.5f, 2.5f))
            drawRoundRect(EditorialColors.Ink, Offset(204f, 140f), Size(12f, 5f), CornerRadius(2.5f, 2.5f))
            val stickDx = if (t in 3.0f..4.5f) sin((t - 3.0f) * 4.2f) * 6f else 0f
            drawCircle(EditorialColors.Ink, radius = 12f, center = Offset(183f + stickDx, 180f))
            drawCircle(Color.White.copy(alpha = 0.24f), radius = 6f, center = Offset(183f + stickDx, 180f))
            drawCircle(EditorialColors.Ink, radius = 12f, center = Offset(217f - stickDx, 180f))
            drawCircle(Color.White.copy(alpha = 0.24f), radius = 6f, center = Offset(217f - stickDx, 180f))
        }
    }
}

private fun DrawScope.drawEditorialArtworkScene(t: Float) {
    // Canvas frame + clipped painted strokes appearing one swatch at a time
    inkRect(100f, 38f, 200f, 164f, 6f, EditorialColors.Paper, withShadow = true)

    val pSky = segProgress(t, 1.6f, 3.0f)
    val pSun = segProgress(t, 4.25f, 4.95f)
    val pHills = segProgress(t, 6.2f, 7.6f)
    val pFlowers = segProgress(t, 8.8f, 9.4f)
    val wipeCover = segProgress(t, 10.0f, 10.7f)

    if (pSky > 0.01f) {
        val skyLen = (3 * 16)
        val count = (pSky * skyLen).toInt().coerceIn(1, skyLen)
        val skyPath = Path()
        for (idx in 0..count) {
            val row = idx / 17
            val k = idx % 17
            val px = if (row % 2 == 1) 292f - k * 11.5f else 108f + k * 11.5f
            val py = (62f + row * 22f).coerceAtMost(112f) + sin(k * 0.9f + row) * 1.8f
            if (idx == 0) skyPath.moveTo(px, py) else skyPath.lineTo(px, py)
        }
        drawPath(skyPath, EditorialColors.Sky, style = Stroke(width = 24f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    if (pSun > 0.01f) {
        val steps = (pSun * 34).toInt().coerceIn(1, 34)
        val sunPath = Path()
        for (k in 0..steps) {
            val a = k * 0.62f
            val r = 22f * (1f - k / 36f) + 1.5f
            val px = 236f + cos(a) * r
            val py = 88f + sin(a) * r
            if (k == 0) sunPath.moveTo(px, py) else sunPath.lineTo(px, py)
        }
        drawPath(sunPath, EditorialColors.Gold, style = Stroke(width = 12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    if (pHills > 0.01f) {
        val hillLen = 50
        val count = (pHills * hillLen).toInt().coerceIn(1, hillLen)
        val hillPath = Path()
        for (idx in 0..count) {
            val row = idx / 17
            val k = idx % 17
            val px = if (row % 2 == 1) 292f - k * 11.5f else 108f + k * 11.5f
            val py = (132f + row * 22f).coerceAtMost(192f) + sin(k * 0.8f + row * 2f) * 5f
            if (idx == 0) hillPath.moveTo(px, py) else hillPath.lineTo(px, py)
        }
        drawPath(hillPath, EditorialColors.Green, style = Stroke(width = 28f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    if (pFlowers > 0.01f) {
        val locs = listOf(140f to 134f, 172f to 142f, 206f to 130f, 240f to 140f)
        val visible = (pFlowers * 4f).toInt().coerceIn(1, 4)
        for (i in 0 until visible) {
            drawCircle(EditorialColors.Pink, radius = 7.5f, center = Offset(locs[i].first, locs[i].second))
        }
    }

    if (wipeCover > 0.01f && t < 10.95f) {
        drawRect(EditorialColors.Paper, topLeft = Offset(104f, 42f), size = Size(192f * wipeCover, 156f))
    }

    // Painter palette + swatches
    withTransform({ translate(200f, 161.5f); scale(0.5f, 0.5f) }) {
        val pal = Path().apply {
            moveTo(92f, 150f)
            cubicTo(80f, 92f, 150f, 60f, 214f, 70f)
            cubicTo(282f, 80f, 316f, 130f, 296f, 184f)
            cubicTo(278f, 232f, 214f, 240f, 170f, 226f)
            cubicTo(150f, 220f, 150f, 196f, 130f, 196f)
            cubicTo(104f, 196f, 98f, 176f, 92f, 150f)
            close()
        }
        inkPath(pal, EditorialColors.Paper, withShadow = true)
    }
    inkCircle(270f, 250f, 5.5f, EditorialColors.Gold)
    inkCircle(262f, 226f, 8.5f, EditorialColors.Sky)
    inkCircle(284f, 214f, 8.5f, EditorialColors.Gold)
    inkCircle(308f, 214f, 8.5f, EditorialColors.Green)
    inkCircle(330f, 226f, 8.5f, EditorialColors.Pink)

    // Animated paintbrush tip position + bristled tint matching active swatch
    val (tipX, tipY, bristleColor) = when {
        t < 1.5f -> Triple(262f, 216f + sin(segProgress(t, 0.6f, 1.4f) * PI).toFloat() * 10f, EditorialColors.Sky)
        t < 3.15f -> Triple(115f + 170f * pSky, 76f, EditorialColors.Sky)
        t < 4.2f -> Triple(284f, 206f, EditorialColors.Gold)
        t < 5.05f -> Triple(236f + cos(pSun * 18f) * 16f, 88f + sin(pSun * 18f) * 16f, EditorialColors.Gold)
        t < 6.1f -> Triple(308f, 206f, EditorialColors.Green)
        t < 7.7f -> Triple(115f + 170f * pHills, 156f, EditorialColors.Green)
        t < 8.7f -> Triple(330f, 218f, EditorialColors.Pink)
        t < 9.6f -> Triple(140f + 100f * pFlowers, 136f, EditorialColors.Pink)
        else -> Triple(326f, 272f, Color(0xFFE6D7B3))
    }
    withTransform({ translate(tipX, tipY); rotate(-60f, Offset.Zero) }) {
        val tip = Path().apply {
            moveTo(0f, 0f); quadraticTo(9f, -9f, 26f, -8f); lineTo(26f, 8f); quadraticTo(9f, 9f, 0f, 0f); close()
        }
        inkPath(tip, bristleColor, withShadow = true)
        inkRect(26f, -8f, 18f, 16f, 2f, Color(0xFFD4D4D4))
        val handle = Path().apply { moveTo(44f, -7f); lineTo(108f, -4.5f); lineTo(108f, 4.5f); lineTo(44f, 7f); close() }
        inkPath(handle, EditorialColors.Orange)
    }
}

private fun DrawScope.drawEditorialImageCameraScene(t: Float) {
    // Polaroid ejecting above camera once shutter flashes at t=1.9s
    if (t >= 2.0f) {
        val rise = easeOutCubic(segProgress(t, 2.0f, 3.3f))
        val settleRight = easeOutCubic(segProgress(t, 6.3f, 7.1f))
        val px = 200f + 124f * settleRight
        val py = 160f - 98f * rise + 36f * settleRight
        val rot = -4f * rise + 18f * settleRight
        val devFrac = segProgress(t, 3.4f, 5.9f)
        withTransform({ translate(px, py); rotate(rot, Offset.Zero) }) {
            inkRect(-36f, -44f, 72f, 88f, 5f, EditorialColors.Paper, withShadow = true)
            drawRoundRect(Color(0xFFD9D6C8), Offset(-28f, -36f), Size(56f, 56f), CornerRadius(2f, 2f))
            if (devFrac > 0.02f) {
                drawRoundRect(Color(0xFF9FD8F0).copy(alpha = devFrac), Offset(-28f, -36f), Size(56f, 56f), CornerRadius(2f, 2f))
                drawCircle(EditorialColors.Gold.copy(alpha = devFrac), 8f, Offset(-8f, -17f))
                val mtn = Path().apply {
                    moveTo(-28f, 20f); lineTo(-8f, -8f); lineTo(6f, 8f); lineTo(14f, -2f); lineTo(28f, 20f); close()
                }
                drawPath(mtn, EditorialColors.Ink.copy(alpha = devFrac))
            }
            drawRoundRect(EditorialColors.Ink.copy(alpha = 0.3f), Offset(-28f, 28f), Size(34f, 4f), CornerRadius(2f, 2f))
        }
    }

    // Retro Camera body
    val camEnter = easeOutCubic(segProgress(t, 0.05f, 0.8f))
    val pressY = if (t in 1.85f..2.3f) sin(segProgress(t, 1.85f, 2.3f) * PI).toFloat() * 4f else 0f
    withTransform({
        translate(0f, 34f * (1f - camEnter) + pressY)
        scale(0.85f + 0.15f * camEnter, 0.85f + 0.15f * camEnter, Offset(200f, 200f))
    }) {
        inkRect(124f, 80f, 64f, 36f, 8f, EditorialColors.Paper, withShadow = true)
        inkRect(240f, 88f, 44f, 28f, 6f, EditorialColors.Gold, withShadow = true)
        inkRect(132f, 70f + pressY, 28f, 14f, 4f, EditorialColors.Red)
        inkRect(88f, 112f, 224f, 132f, 22f, EditorialColors.Paper, withShadow = true)
        val topBand = Path().apply {
            moveTo(91f, 150f); lineTo(91f, 136f); quadraticTo(91f, 114f, 113f, 114f)
            lineTo(287f, 114f); quadraticTo(309f, 114f, 309f, 136f); lineTo(309f, 150f); close()
        }
        drawPath(topBand, EditorialColors.Ink)
        drawCircle(if (t < 1.5f) EditorialColors.Gold else EditorialColors.Green, 5f, Offset(112f, 132f))
        drawCircle(EditorialColors.Orange, 5f, Offset(128f, 132f))
        inkCircle(200f, 196f, 46f, Color(0xFFD9D9D9))
        inkCircle(200f, 196f, 35f, EditorialColors.Ink)
        drawCircle(EditorialColors.Blue, 27f, Offset(200f, 196f))
        drawCircle(EditorialColors.Ink, 13f, Offset(200f, 196f))
        val lensRot = segProgress(t, 1.0f, 1.9f) * 140f
        withTransform({ rotate(lensRot, Offset(200f, 196f)) }) {
            for (i in 0 until 12) {
                val a = (i / 12f) * 2f * PI.toFloat()
                drawCircle(Color.White.copy(alpha = 0.72f), 2f, Offset(200f + cos(a) * 31f, 196f + sin(a) * 31f))
            }
        }
        drawCircle(Color.White.copy(alpha = 0.9f), 6f, Offset(189f, 185f))
    }

    // Flash burst
    if (t in 1.88f..2.4f) {
        val fp = segProgress(t, 1.88f, 2.4f)
        val fAlpha = (1f - fp).coerceIn(0f, 1f)
        withTransform({ scale(0.4f + fp * 1.2f, 0.4f + fp * 1.2f, Offset(262f, 100f)) }) {
            drawPath(buildStarPath(262f, 100f, 8, 56f, 16f), Color.White.copy(alpha = fAlpha))
        }
        drawRect(Color.White.copy(alpha = fAlpha * 0.55f), Offset.Zero, Size(400f, 300f))
    }
}

private fun DrawScope.drawEditorialVideoScene(t: Float) {
    // Clapperboard (visible cleanly at start and end of cycle)
    val clapVis = when {
        t < 1.0f -> 1f
        t < 1.6f -> 1f - segProgress(t, 1.0f, 1.6f)
        t > 7.4f -> segProgress(t, 7.4f, 8.0f)
        else -> 0f
    }
    if (clapVis > 0.02f) {
        val sc = 0.72f + 0.28f * clapVis
        withTransform({
            translate(0f, 26f * (1f - clapVis))
            scale(sc, sc, Offset(200f, 190f))
        }) {
            inkRect(100f, 154f, 200f, 100f, 8f, EditorialColors.Ink, withShadow = true)
            drawRoundRect(EditorialColors.Paper.copy(alpha = 0.85f), Offset(118f, 172f), Size(96f, 6f), CornerRadius(3f, 3f))
            drawRoundRect(EditorialColors.Paper.copy(alpha = 0.5f), Offset(118f, 190f), Size(140f, 6f), CornerRadius(3f, 3f))
            drawRoundRect(EditorialColors.Paper.copy(alpha = 0.5f), Offset(118f, 208f), Size(70f, 6f), CornerRadius(3f, 3f))
            drawCircle(EditorialColors.Gold, 7f, Offset(272f, 180f))
            drawCircle(EditorialColors.Red, 5f, Offset(250f, 226f))
            inkRect(100f, 128f, 200f, 26f, 4f, EditorialColors.Paper, withShadow = true)
            for (i in 0..4) {
                val sx = 104f + i * 38f
                val stripe = Path().apply { moveTo(sx, 154f); lineTo(sx + 16f, 128f); lineTo(sx + 32f, 128f); lineTo(sx + 16f, 154f); close() }
                drawPath(stripe, EditorialColors.Ink)
            }
            val armAngle = when {
                t < 0.45f -> -24f
                t < 0.62f -> -24f * (1f - segProgress(t, 0.45f, 0.62f))
                t > 8.2f -> -24f * segProgress(t, 8.2f, 8.9f)
                else -> 0f
            }
            withTransform({ rotate(armAngle, Offset(100f, 124f)) }) {
                inkRect(100f, 98f, 200f, 26f, 4f, EditorialColors.Paper, withShadow = true)
                for (i in 0..4) {
                    val sx = 104f + i * 38f
                    val stripe = Path().apply { moveTo(sx, 124f); lineTo(sx + 16f, 98f); lineTo(sx + 32f, 98f); lineTo(sx + 16f, 124f); close() }
                    drawPath(stripe, EditorialColors.Ink)
                }
            }
        }
    }

    // Burst rays at clapper snap
    if (t in 0.6f..1.05f) {
        val alpha = 1f - segProgress(t, 0.6f, 1.05f)
        drawLine(EditorialColors.Gold.copy(alpha = alpha), Offset(118f, 108f), Offset(104f, 94f), 5f, StrokeCap.Round)
        drawLine(EditorialColors.Gold.copy(alpha = alpha), Offset(200f, 98f), Offset(200f, 78f), 5f, StrokeCap.Round)
        drawLine(EditorialColors.Gold.copy(alpha = alpha), Offset(282f, 108f), Offset(296f, 94f), 5f, StrokeCap.Round)
    }

    // Main Cinema Player
    val plEnter = if (t < 1.1f) 0f else if (t < 1.85f) easeOutCubic(segProgress(t, 1.1f, 1.85f)) else if (t > 7.0f) 1f - segProgress(t, 7.0f, 7.7f) else 1f
    if (plEnter > 0.02f) {
        val sc = 0.6f + 0.4f * plEnter
        withTransform({
            translate(0f, 14f * (1f - plEnter))
            scale(sc, sc, Offset(200f, 160f))
        }) {
            inkRect(88f, 76f, 224f, 150f, 10f, EditorialColors.Paper, withShadow = true)
            drawRoundRect(Color(0xFF1B2447), Offset(100f, 88f), Size(200f, 108f), CornerRadius(4f, 4f))
            listOf(120f to 102f, 150f to 112f, 246f to 100f, 276f to 114f).forEach { (sx, sy) ->
                drawCircle(Color.White.copy(alpha = 0.72f), 1.6f, Offset(sx, sy))
            }
            val sunProg = segProgress(t, 1.9f, 7.0f)
            val sunX = 130f + 140f * sunProg
            val sunY = 164f - 40f * sin(sunProg * PI).toFloat()
            drawCircle(EditorialColors.Gold, 13f, Offset(sunX, sunY))
            val m1 = Path().apply { moveTo(100f, 196f); lineTo(150f, 142f); lineTo(190f, 176f); lineTo(236f, 128f); lineTo(300f, 196f); close() }
            drawPath(m1, Color(0xFF2A4A8A))
            val m2 = Path().apply { moveTo(100f, 196f); lineTo(130f, 168f); lineTo(176f, 196f); close() }
            drawPath(m2, Color(0xFF101A38))

            // Timeline scrubber & knob
            drawRoundRect(EditorialColors.Ink.copy(alpha = 0.25f), Offset(104f, 206f), Size(192f, 8f), CornerRadius(4f, 4f))
            drawRoundRect(EditorialColors.Gold, Offset(104f, 206f), Size(192f * sunProg, 8f), CornerRadius(4f, 4f))
            inkCircle(104f + 192f * sunProg, 210f, 6.5f, EditorialColors.Paper)

            // Center Play button fades out during playback
            val playFade = if (t in 2.0f..7.1f) 0f else 1f
            if (playFade > 0.05f) {
                inkCircle(200f, 142f, 24f, EditorialColors.Gold)
                val tri = Path().apply { moveTo(193f, 128f); lineTo(214f, 142f); lineTo(193f, 156f); close() }
                drawPath(tri, EditorialColors.Ink)
            }

            // Spinning Film Reel at lower-right
            withTransform({
                translate(336f, 236f)
                scale(0.8f, 0.8f, Offset.Zero)
                rotate(sunProg * 720f, Offset.Zero)
            }) {
                inkCircle(0f, 0f, 30f, EditorialColors.Paper, withShadow = true)
                for (i in 0 until 5) {
                    val a = i * 1.2566f
                    drawCircle(EditorialColors.Ink, 6f, Offset(cos(a) * 17f, sin(a) * 17f))
                }
                drawCircle(EditorialColors.Ink, 5f, Offset.Zero)
            }
        }
    }
}

private fun DrawScope.drawEditorialWebsiteScene(t: Float) {
    // Browser window
    inkRect(70f, 64f, 260f, 182f, 12f, EditorialColors.Paper, withShadow = true)
    val barTop = Path().apply {
        moveTo(73f, 93f); lineTo(73f, 80f); quadraticTo(73f, 67f, 86f, 67f); lineTo(314f, 67f)
        quadraticTo(327f, 67f, 327f, 80f); lineTo(327f, 93f); close()
    }
    drawPath(barTop, Color(0xFFE8DFCA))
    drawRect(EditorialColors.Ink, Offset(73f, 92f), Size(254f, 3f))
    drawCircle(EditorialColors.Red, 4.5f, Offset(89f, 80f))
    drawCircle(EditorialColors.Gold, 4.5f, Offset(103f, 80f))
    drawCircle(EditorialColors.Green, 4.5f, Offset(117f, 80f))
    drawRoundRect(Color.White.copy(alpha = 0.72f), Offset(140f, 74f), Size(130f, 12f), CornerRadius(6f, 6f))

    // Hero card + animated clicking CTA button
    inkRect(86f, 108f, 228f, 62f, 8f, EditorialColors.Gold)
    drawRoundRect(EditorialColors.Ink, Offset(100f, 120f), Size(92f, 10f), CornerRadius(5f, 5f))
    drawRoundRect(EditorialColors.Ink.copy(alpha = 0.55f), Offset(100f, 137f), Size(66f, 7f), CornerRadius(3.5f, 3.5f))
    val u = (t % 4.2f) / 4.2f
    val btnScale = if (u in 0.38f..0.52f) 1f - 0.14f * sin(((u - 0.38f) / 0.14f) * PI).toFloat() else 1f
    withTransform({ scale(btnScale, btnScale, Offset(123f, 157f)) }) {
        inkRect(100f, 150f, 46f, 14f, 7f, EditorialColors.Blue)
    }
    inkCircle(278f, 139f, 20f, EditorialColors.Pink)
    inkCircle(292f, 124f, 8f, EditorialColors.Paper)

    // Three feature cards
    listOf(EditorialColors.Pink, EditorialColors.Paper, EditorialColors.Green).forEachIndexed { i, f ->
        val cx = 86f + i * 78f
        inkRect(cx, 184f, 70f, 50f, 8f, f)
        drawRoundRect(EditorialColors.Ink.copy(alpha = 0.7f), Offset(cx + 10f, 194f), Size(30f, 6f), CornerRadius(3f, 3f))
        drawRoundRect(EditorialColors.Ink.copy(alpha = 0.35f), Offset(cx + 10f, 206f), Size(48f, 5f), CornerRadius(2.5f, 2.5f))
    }

    // Floating </> code badge
    val floatY = sin(t * 1.8f) * 6f
    withTransform({ translate(338f, 62f + floatY); rotate(10f, Offset.Zero) }) {
        inkRect(-31f, -22f, 62f, 44f, 10f, EditorialColors.Gold, withShadow = true)
        val glyphs = Path().apply {
            moveTo(-9f, -9f); lineTo(-18f, 0f); lineTo(-9f, 9f)
            moveTo(9f, -9f); lineTo(18f, 0f); lineTo(9f, 9f)
            moveTo(3f, -13f); lineTo(-3f, 13f)
        }
        drawPath(glyphs, EditorialColors.Ink, style = Stroke(3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    // Bottom floating status dots
    listOf(EditorialColors.Gold to 62f, EditorialColors.Pink to 88f, EditorialColors.Green to 114f).forEachIndexed { idx, (col, xPos) ->
        inkCircle(xPos, 272f + sin(t * 2f + idx * 0.9f) * 5f, 11f, col)
    }

    // Animated pointer arrow hovering onto button
    val moveT = when {
        u < 0.35f -> easeOutCubic(u / 0.35f)
        u < 0.60f -> 1f
        else -> 1f - easeOutCubic((u - 0.60f) / 0.40f)
    }
    val curX = 272f + (116f - 272f) * moveT
    val curY = 236f + (163f - 236f) * moveT
    withTransform({ translate(curX, curY) }) {
        val ptr = Path().apply {
            moveTo(0f, 0f); lineTo(0f, 24f); lineTo(7f, 18f); lineTo(12f, 29f); lineTo(17f, 27f); lineTo(12f, 17f); lineTo(21f, 17f); close()
        }
        inkPath(ptr, EditorialColors.Paper, strokeW = 3f)
    }
}

private fun DrawScope.drawEditorialAppScene(t: Float) {
    // Editorial Bento App layout (crisp ink outlines & active pulse)
    inkRect(76f, 52f, 248f, 196f, 12f, EditorialColors.Paper, withShadow = true)
    inkRect(92f, 70f, 94f, 64f, 8f, EditorialColors.Gold)
    inkRect(92f, 144f, 94f, 86f, 8f, EditorialColors.Tan)
    inkRect(196f, 70f, 112f, 160f, 10f, EditorialColors.Teal)
    val knobShift = (sin(t * 2f) * 0.5f + 0.5f)
    inkRect(212f, 90f, 54f, 20f, 10f, EditorialColors.Paper)
    inkCircle(222f + knobShift * 34f, 100f, 7f, EditorialColors.Orange)
    drawRoundRect(EditorialColors.Ink.copy(alpha = 0.7f), Offset(212f, 126f), Size(74f, 7f), CornerRadius(3.5f, 3.5f))
    drawRoundRect(EditorialColors.Ink.copy(alpha = 0.38f), Offset(212f, 142f), Size(58f, 6f), CornerRadius(3f, 3f))
}

private fun DrawScope.drawEditorialDocumentScene(t: Float) {
    val enter = easeOutCubic(segProgress(t, 0.05f, 0.7f))
    val exit = segProgress(t, 8.2f, 8.9f)
    val shake = if (t in 7.0f..7.3f) sin((t - 7.0f) * 50f) * 2.5f else 0f
    withTransform({
        translate(-70f * exit + shake, 34f * (1f - enter) + 10f * exit)
        rotate(-9f * exit, Offset(192f, 150f))
        scale(0.96f + 0.04f * enter, 0.96f + 0.04f * enter, Offset(192f, 150f))
    }) {
        withTransform({ rotate(8f, Offset(220f, 170f)) }) {
            inkRect(118f, 48f, 176f, 214f, 6f, Color(0xFFFBF4E2), withShadow = true)
        }
        inkRect(104f, 44f, 176f, 216f, 6f, EditorialColors.Paper, withShadow = true)
        val t0 = easeOutCubic(segProgress(t, 0.9f, 1.4f))
        val t1 = easeOutCubic(segProgress(t, 1.2f, 1.7f))
        drawRoundRect(EditorialColors.Ink, Offset(124f, 68f), Size(72f * t0, 10f), CornerRadius(5f, 5f))
        drawRoundRect(EditorialColors.Orange, Offset(124f, 86f), Size(112f * t1, 6f), CornerRadius(3f, 3f))

        listOf(140f, 124f, 140f, 90f).forEachIndexed { idx, wLine ->
            val lp = easeOutCubic(segProgress(t, 1.5f + idx * 0.35f, 2.0f + idx * 0.35f))
            drawRoundRect(EditorialColors.Ink.copy(alpha = 0.5f), Offset(124f, 108f + idx * 14f), Size(wLine * lp, 5f), CornerRadius(2.5f, 2.5f))
        }

        // 3 Rising chart bars
        listOf(Triple(126f, 24f, EditorialColors.Gold), Triple(148f, 40f, EditorialColors.Pink), Triple(170f, 16f, EditorialColors.Blue))
            .forEachIndexed { idx, (bx, bh, col) ->
                val bp = easeOutCubic(segProgress(t, 2.9f + idx * 0.25f, 3.45f + idx * 0.25f))
                val curH = bh * bp
                if (curH > 1f) inkRect(bx, 240f - curH, 16f, curH, 2f, col)
            }
        drawRoundRect(EditorialColors.Ink, Offset(122f, 242f), Size(100f, 3f), CornerRadius(1.5f, 1.5f))
        drawRoundRect(EditorialColors.Ink.copy(alpha = 0.2f), Offset(196f, 242f), Size(72f, 2f), CornerRadius(1f, 1f))

        // Live Ink Signature
        val sigProg = segProgress(t, 5.0f, 6.3f)
        if (sigProg > 0.02f && t < 8.3f) {
            val steps = (sigProg * 36).toInt().coerceIn(1, 36)
            val sigP = Path()
            for (k in 0..steps) {
                val u = k / 36f
                val sx = 196f + u * 70f
                val sy = 236f + sin(u * 24f) * 7f * (1f - u * 0.5f) - (if (u > 0.8f) (u - 0.8f) * 20f else 0f)
                if (k == 0) sigP.moveTo(sx, sy) else sigP.lineTo(sx, sy)
            }
            drawPath(sigP, EditorialColors.Ink, style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // Top Paperclip
        val clipP = Path().apply {
            moveTo(262f, 36f); lineTo(262f, 78f); cubicTo(262f, 89f, 242f, 89f, 242f, 78f); lineTo(242f, 46f)
        }
        drawPath(clipP, EditorialColors.Ink, style = Stroke(5f, cap = StrokeCap.Round))

        // Red Approval Check Stamp slamming at t=6.8s
        if (t >= 6.8f) {
            val stP = easeOutCubic(segProgress(t, 6.8f, 7.05f))
            val sc = 2.6f - 1.6f * stP
            withTransform({ translate(240f, 206f); rotate(-14f, Offset.Zero); scale(sc, sc, Offset.Zero) }) {
                drawCircle(EditorialColors.Red.copy(alpha = stP), 27f, Offset.Zero, style = Stroke(4.5f))
                drawCircle(EditorialColors.Red.copy(alpha = stP), 21f, Offset.Zero, style = Stroke(1.8f))
                val chk = Path().apply { moveTo(-10f, 0f); lineTo(-3f, 8f); lineTo(11f, -8f) }
                drawPath(chk, EditorialColors.Red.copy(alpha = stP), style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (t in 7.0f..7.55f) {
                val ip = segProgress(t, 7.0f, 7.55f)
                drawCircle(EditorialColors.Red.copy(alpha = (1f - ip) * 0.8f), 27f * (1f + ip * 1.2f), Offset(240f, 206f), style = Stroke(3f))
            }
        }
    }

    // Animated Pen drawing signature
    if (t in 4.4f..7.0f) {
        val sigU = segProgress(t, 5.0f, 6.3f)
        val penX = when {
            t < 5.0f -> 310f - 114f * easeOutCubic(segProgress(t, 4.4f, 5.0f))
            t <= 6.3f -> 196f + sigU * 70f
            else -> 266f + 64f * segProgress(t, 6.3f, 7.0f)
        }
        val penY = when {
            t < 5.0f -> 260f - 24f * easeOutCubic(segProgress(t, 4.4f, 5.0f))
            t <= 6.3f -> 236f + sin(sigU * 24f) * 6f
            else -> 236f + 34f * segProgress(t, 6.3f, 7.0f)
        }
        withTransform({ translate(penX, penY); rotate(-52f, Offset.Zero) }) {
            val cone = Path().apply { moveTo(0f, 0f); lineTo(16f, -8f); lineTo(16f, 8f); close() }
            inkPath(cone, Color(0xFFF4CF9A), withShadow = true)
            inkRect(16f, -8f, 86f, 16f, 6f, EditorialColors.Orange)
            inkRect(102f, -8f, 22f, 16f, 4f, EditorialColors.Ink)
        }
    }
}

private fun DrawScope.drawEditorialMusicScene(t: Float) {
    val beatPulse = if (t in 3.2f..8.3f) {
        val b = ((t - 3.2f) % 0.55f) / 0.55f
        1f + 0.06f * sin(b * PI).toFloat()
    } else 1f

    // Radiating stereo wave arcs
    if (t in 3.2f..8.3f) {
        val wAlpha = (1f - (((t - 3.2f) % 0.55f) / 0.55f)).coerceIn(0f, 1f)
        val waveStroke = Stroke(3.5f, cap = StrokeCap.Round)
        val arcs = listOf(
            Path().apply { moveTo(92f, 150f); quadraticTo(78f, 172f, 92f, 194f) },
            Path().apply { moveTo(80f, 138f); quadraticTo(54f, 172f, 80f, 206f) },
            Path().apply { moveTo(308f, 150f); quadraticTo(322f, 172f, 308f, 194f) },
            Path().apply { moveTo(320f, 138f); quadraticTo(346f, 172f, 320f, 206f) }
        )
        arcs.forEach { drawPath(it, EditorialColors.Ink.copy(alpha = wAlpha), style = waveStroke) }
    }

    // Pulsing Pink/Gold Headphones
    withTransform({ scale(beatPulse, beatPulse, Offset(200f, 150f)) }) {
        val band = Path().apply { moveTo(128f, 160f); cubicTo(128f, 78f, 272f, 78f, 272f, 160f) }
        drawPath(band, EditorialColors.Ink, style = Stroke(15f, cap = StrokeCap.Round))
        drawPath(band, EditorialColors.Gold, style = Stroke(6f, cap = StrokeCap.Round))
        inkRect(106f, 138f, 40f, 68f, 15f, EditorialColors.Pink, withShadow = true)
        inkRect(254f, 138f, 40f, 68f, 15f, EditorialColors.Pink, withShadow = true)
        inkRect(140f, 150f, 12f, 44f, 6f, EditorialColors.Ink)
        inkRect(248f, 150f, 12f, 44f, 6f, EditorialColors.Ink)
        drawRoundRect(Color.White.copy(alpha = 0.5f), Offset(114f, 148f), Size(6f, 26f), CornerRadius(3f, 3f))
        drawRoundRect(Color.White.copy(alpha = 0.5f), Offset(262f, 148f), Size(6f, 26f), CornerRadius(3f, 3f))
    }

    // Floating musical notes
    listOf(3.6f to 165f, 5.2f to 235f, 6.9f to 200f).forEach { (nt, nx) ->
        if (t in nt..(nt + 1.8f)) {
            val np = segProgress(t, nt, nt + 1.8f)
            val na = sin(np * PI).toFloat().coerceIn(0f, 1f)
            withTransform({ translate(nx + 10f * np, 96f - 70f * np); rotate(np * 16f, Offset.Zero) }) {
                withTransform({ rotate(-20f, Offset.Zero) }) {
                    drawOval(EditorialColors.Ink.copy(alpha = na), Offset(-12f, -9f), Size(24f, 18f))
                }
                drawRect(EditorialColors.Ink.copy(alpha = na), Offset(8f, -46f), Size(4.5f, 46f))
            }
        }
    }

    // Bottom Interactive Pill Audio Player + Waveform
    inkRect(64f, 212f, 272f, 56f, 28f, EditorialColors.Paper, withShadow = true)
    inkCircle(94f, 240f, 18f, EditorialColors.Gold)
    if (t in 3.2f..8.4f) {
        drawRoundRect(EditorialColors.Ink, Offset(87f, 231f), Size(6f, 18f), CornerRadius(2f, 2f))
        drawRoundRect(EditorialColors.Ink, Offset(98f, 231f), Size(6f, 18f), CornerRadius(2f, 2f))
    } else {
        val playTri = Path().apply { moveTo(89f, 231f); lineTo(106f, 240f); lineTo(89f, 249f); close() }
        drawPath(playTri, EditorialColors.Ink)
    }
    val scrub = segProgress(t, 3.2f, 8.2f)
    for (i in 0 until 26) {
        val bx = 124f + i * 7.4f
        val barH = 10f + 22f * abs(sin(i * 0.63f + 1.3f) * cos(i * 0.21f))
        val activeCol = if ((bx - 122f) / 196f <= scrub) EditorialColors.Blue else EditorialColors.Ink.copy(alpha = 0.22f)
        drawRoundRect(activeCol, Offset(bx, 240f - barH / 2f), Size(4.5f, barH), CornerRadius(2.2f, 2.2f))
    }
    drawRoundRect(EditorialColors.Ink, Offset(121f + 196f * scrub, 216f), Size(3f, 48f), CornerRadius(1.5f, 1.5f))
}

private fun DrawScope.drawEditorialStudyScene(t: Float) {
    val openProg = easeOutCubic(segProgress(t, 0.8f, 2.2f)) * (1f - easeOutCubic(segProgress(t, 8.8f, 9.5f)))
    val bookDx = -58f * (1f - openProg)
    withTransform({ translate(bookDx, 0f) }) {
        if (openProg > 0.2f) {
            inkRect(84f, 60f, 232f, 180f, 8f, EditorialColors.Red, withShadow = true)
            inkRect(89f, 68f, 110f, 164f, 3f, Color(0xFFE6D8B5))
            drawRoundRect(EditorialColors.Ink, Offset(104f, 86f), Size(54f, 6f), CornerRadius(3f, 3f))
            inkCircle(140f, 164f, 16f, EditorialColors.Gold)
        }
        inkRect(200f, 60f, 116f, 180f, 8f, EditorialColors.Paper, withShadow = true)
        drawRoundRect(EditorialColors.Ink, Offset(218f, 84f), Size(52f, 7f), CornerRadius(3.5f, 3.5f))
        listOf(78f, 60f).forEachIndexed { idx, len ->
            drawRoundRect(EditorialColors.Ink.copy(alpha = 0.35f), Offset(218f, 102f + idx * 12f), Size(len, 4f), CornerRadius(2f, 2f))
        }
        listOf(156f, 176f, 196f).forEach { yl ->
            drawRect(EditorialColors.Ink.copy(alpha = 0.18f), Offset(216f, yl + 3f), Size(80f, 1.6f))
        }
        // Scribbled ink notes written on right page
        val inkP = segProgress(t, 4.8f, 7.4f)
        if (inkP > 0.02f && t < 9.3f) {
            val waves = 14
            val drawn = (inkP * waves).toInt().coerceIn(1, waves)
            val notePath = Path()
            for (k in 0..drawn) {
                val row = k / 5
                val col = k % 5
                val nx = 220f + col * 14f
                val ny = 156f + row * 20f
                if (col == 0) notePath.moveTo(nx, ny) else notePath.lineTo(nx, ny - (if (col % 2 == 0) 4f else 0f))
            }
            drawPath(notePath, Color(0xFF2B2622), style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (openProg < 0.25f) {
            inkRect(200f, 60f, 116f, 180f, 8f, EditorialColors.Red, withShadow = true)
            inkCircle(258f, 142f, 24f, EditorialColors.Gold)
            drawCircle(EditorialColors.Red, 9f, Offset(258f, 142f))
        }
    }

    // Yellow #2 Pencil writing notes
    val writeU = segProgress(t, 4.8f, 7.4f)
    val px = if (t in 4.0f..7.8f) 220f + (writeU * 3f % 1f) * 65f else 236f
    val py = if (t in 4.0f..7.8f) 156f + ((writeU * 3f).toInt().coerceIn(0, 2)) * 20f else 268f
    val pRot = if (t in 4.0f..7.8f) -50f else -6f
    withTransform({ translate(px, py); rotate(pRot, Offset.Zero); scale(0.78f, 0.78f, Offset.Zero) }) {
        val tip = Path().apply { moveTo(0f, 0f); lineTo(30f, -10f); lineTo(30f, 10f); close() }
        inkPath(tip, Color(0xFFF4CF9A), withShadow = true)
        drawPath(Path().apply { moveTo(0f, 0f); lineTo(10f, -3.4f); lineTo(10f, 3.4f); close() }, EditorialColors.Ink)
        inkRect(30f, -10f, 80f, 20f, 2f, EditorialColors.Gold)
        inkRect(110f, -10f, 16f, 20f, 1f, Color(0xFFD4D4D4))
        inkRect(126f, -10f, 20f, 20f, 6f, EditorialColors.Pink)
    }
}

private fun DrawScope.drawEditorialComicScene(t: Float) {
    val pageEnter = easeOutCubic(segProgress(t, 0.05f, 0.6f))
    val pageExit = segProgress(t, 8.2f, 8.8f)
    withTransform({
        translate(0f, 24f * (1f - pageEnter) + 40f * pageExit)
        scale(0.92f + 0.08f * pageEnter, 0.92f + 0.08f * pageEnter, Offset(200f, 150f))
    }) {
        inkRect(58f, 26f, 284f, 248f, 6f, EditorialColors.Paper, withShadow = true)

        // Panel 1: Mountain vista + "..." -> "!" speech bubble
        if (t >= 0.7f) {
            inkRect(70f, 38f, 260f, 100f, 2f, Color(0xFFBFE6FF))
            inkCircle(112f, 74f, 16f, EditorialColors.Gold)
            val peaks = Path().apply {
                moveTo(70f, 138f); lineTo(120f, 88f); lineTo(160f, 118f); lineTo(214f, 72f); lineTo(270f, 120f); lineTo(330f, 96f); lineTo(330f, 138f); close()
            }
            inkPath(peaks, EditorialColors.Green)
            if (t in 1.5f..2.7f) {
                inkRect(218f, 52f, 88f, 40f, 20f, EditorialColors.Paper)
                listOf(-20f, 0f, 20f).forEachIndexed { idx, ox ->
                    val alpha = if (((t * 3f).toInt() % 3) == idx) 1f else 0.25f
                    drawCircle(EditorialColors.Ink.copy(alpha = alpha), 5f, Offset(262f + ox, 72f))
                }
            } else if (t >= 2.8f) {
                inkCircle(236f, 70f, 26f, EditorialColors.Paper)
                drawRoundRect(EditorialColors.Ink, Offset(233f, 55f), Size(6f, 18f), CornerRadius(3f, 3f))
                drawCircle(EditorialColors.Ink, 3.4f, Offset(236f, 81f))
            }
        }

        // Panel 2: Speed lines & Red POW Starburst
        if (t >= 3.0f) {
            inkRect(70f, 148f, 126f, 114f, 2f, EditorialColors.Gold)
            for (k in 0 until 12) {
                val a = (k / 12f) * 2f * PI.toFloat()
                drawLine(
                    EditorialColors.Ink.copy(alpha = 0.25f),
                    Offset(133f + cos(a) * 14f, 205f + sin(a) * 14f),
                    Offset(133f + cos(a) * 56f, 205f + sin(a) * 52f),
                    strokeWidth = 2f
                )
            }
            val powScale = easeOutCubic(segProgress(t, 3.6f, 4.1f))
            if (powScale > 0.02f) {
                withTransform({ scale(powScale, powScale, Offset(133f, 205f)) }) {
                    inkPath(buildStarPath(133f, 205f, 9, 44f, 25f), EditorialColors.Red)
                }
            }
        }

        // Panel 3: Anime Portrait Blinking + Sweatdrop
        if (t >= 4.4f) {
            inkRect(204f, 148f, 126f, 114f, 2f, Color(0xFFCBBCCF))
            inkCircle(267f, 208f, 30f, Color(0xFFF5D5B5))
            val hair = Path().apply {
                moveTo(236f, 202f); quadraticTo(240f, 172f, 267f, 174f); quadraticTo(294f, 172f, 298f, 202f)
                quadraticTo(280f, 186f, 267f, 188f); quadraticTo(250f, 186f, 236f, 202f); close()
            }
            drawPath(hair, EditorialColors.Ink)
            val eyeH = if ((t in 5.3f..5.5f) || (t in 6.9f..7.1f)) 1.5f else 7.2f
            drawOval(EditorialColors.Ink, Offset(253.5f, 209f - eyeH * 0.5f), Size(7f, eyeH))
            drawOval(EditorialColors.Ink, Offset(273.5f, 209f - eyeH * 0.5f), Size(7f, eyeH))
            val smile = Path().apply { moveTo(258f, 222f); quadraticTo(267f, 229f, 276f, 222f) }
            drawPath(smile, EditorialColors.Ink, style = Stroke(2.6f, cap = StrokeCap.Round))
            if (t >= 4.9f) {
                val drop = Path().apply {
                    moveTo(298f, 184f); quadraticTo(290f, 196f, 298f, 200f); quadraticTo(306f, 196f, 298f, 184f); close()
                }
                inkPath(drop, Color(0xFF8FD0FF))
            }
        }
    }
}

private fun DrawScope.drawEditorialAnimationScene(t: Float) {
    drawRoundRect(EditorialColors.Ink, Offset(52f, 208f), Size(296f, 6f), CornerRadius(3f, 3f))
    drawOval(Color.Black.copy(alpha = 0.14f), Offset(120f, 218f), Size(160f, 12f))
    val dash = Path().apply {
        moveTo(100f, 188f); quadraticTo(150f, 88f, 200f, 188f); quadraticTo(250f, 88f, 300f, 188f)
    }
    drawPath(dash, EditorialColors.Ink.copy(alpha = 0.45f), style = Stroke(2.5f, cap = StrokeCap.Round))

    // Ghost Keyframe Circles
    listOf(Triple(158f, 118f, 1.55f), Triple(240f, 144f, 2.6f), Triple(288f, 166f, 3.4f)).forEach { (gx, gy, gt) ->
        if (t in gt..6.2f) {
            drawCircle(EditorialColors.Gold.copy(alpha = 0.42f), 17f, Offset(gx, gy))
            drawCircle(EditorialColors.Ink.copy(alpha = 0.45f), 17f, Offset(gx, gy), style = Stroke(2.2f))
        }
    }

    // Squash & stretch bouncing yellow ball
    val (bx, by, sx, sy) = when {
        t < 0.95f -> {
            val u = segProgress(t, 0f, 0.95f)
            Triple(70f + 40f * u, 93f + 95f * u * u, 0.92f + 0.35f * u) to (1.1f - 0.38f * u)
        }
        t < 2.1f -> {
            val u = segProgress(t, 0.95f, 2.1f)
            Triple(110f + 96f * u, 188f - 70f * sin(u * PI).toFloat(), 1f) to (0.95f + 0.15f * sin(u * PI).toFloat())
        }
        t < 3.05f -> {
            val u = segProgress(t, 2.1f, 3.05f)
            Triple(206f + 66f * u, 188f - 44f * sin(u * PI).toFloat(), 1f) to 1f
        }
        t < 4.9f -> {
            val u = segProgress(t, 3.05f, 4.9f)
            Triple(272f + 60f * u, 188f - 22f * sin(u * PI).toFloat().coerceAtLeast(0f), 1f) to 1f
        }
        else -> {
            val u = easeOutCubic(segProgress(t, 6.0f, 7.4f))
            Triple(332f - 262f * u, 188f - 95f * u, 1f) to 1f
        }
    }.let { (t3, sY) -> listOf(t3.first, t3.second, t3.third, sY) }

    withTransform({ scale(sx, sy, Offset(bx, by)) }) {
        inkCircle(bx, by, 20f, EditorialColors.Gold, withShadow = true)
        drawCircle(Color.White.copy(alpha = 0.8f), 5f, Offset(bx - 7f, by - 7f))
    }

    // Stacked flipbook cards top right
    withTransform({ translate(318f, 66f + sin(t * 2.1f) * 5f) }) {
        inkRect(-40f, -34f, 52f, 40f, 6f, Color(0xFFE9E1F7))
        inkRect(-33f, -27f, 52f, 40f, 6f, Color(0xFFEFE6F9))
        inkRect(-26f, -20f, 52f, 40f, 6f, EditorialColors.Paper, withShadow = true)
        inkCircle(0f, 2f, 8f, EditorialColors.Gold)
    }

    // Timeline Scrubber with Pink Keyframe Diamonds
    inkRect(56f, 238f, 288f, 38f, 10f, EditorialColors.Paper, withShadow = true)
    drawRoundRect(EditorialColors.Ink.copy(alpha = 0.35f), Offset(72f, 255f), Size(256f, 4f), CornerRadius(2f, 2f))
    listOf(86f, 150f, 214f, 278f, 326f).forEach { kx ->
        val d = Path().apply { moveTo(kx, 246f); lineTo(kx + 7f, 255f); lineTo(kx, 264f); lineTo(kx - 7f, 255f); close() }
        inkPath(d, EditorialColors.Pink, strokeW = 2.5f)
    }
    val playheadX = 70f + 252f * segProgress(t, 0.4f, 5.2f) * (1f - segProgress(t, 6.0f, 7.0f))
    inkRect(playheadX, 242f, 6f, 30f, 3f, EditorialColors.Red)
}

private fun DrawScope.drawEditorialDiagramScene(t: Float) {
    val pulse = sin(t * 2.2f) * 4f
    val left = Offset(102f, 150f)
    val topR = Offset(276f, 94f + pulse * 0.4f)
    val botR = Offset(276f, 206f - pulse * 0.4f)
    drawLine(EditorialColors.Ink, left, topR, 4f, StrokeCap.Round)
    drawLine(EditorialColors.Ink, left, botR, 4f, StrokeCap.Round)
    inkRect(left.x - 42f, left.y - 24f, 84f, 48f, 12f, EditorialColors.Gold, withShadow = true)
    inkRect(topR.x - 46f, topR.y - 24f, 92f, 48f, 12f, EditorialColors.Paper, withShadow = true)
    inkRect(botR.x - 46f, botR.y - 24f, 92f, 48f, 12f, EditorialColors.Pink, withShadow = true)
}

private fun DrawScope.drawEditorial3DScene(t: Float) {
    val bobY = sin(t * 2.1f) * 6f
    val cx = 200f
    val cy = 148f + bobY
    val r = 64f
    val sx = r * 0.86f
    drawOval(EditorialColors.Ink.copy(alpha = 0.25f), Offset(cx - 88f, 224f), Size(176f, 24f), style = Stroke(3.2f))
    val topF = Path().apply { moveTo(cx, cy - r); lineTo(cx + sx, cy - r * 0.46f); lineTo(cx, cy); lineTo(cx - sx, cy - r * 0.46f); close() }
    val leftF = Path().apply { moveTo(cx - sx, cy - r * 0.46f); lineTo(cx, cy); lineTo(cx, cy + r); lineTo(cx - sx, cy + r * 0.46f); close() }
    val rightF = Path().apply { moveTo(cx + sx, cy - r * 0.46f); lineTo(cx, cy); lineTo(cx, cy + r); lineTo(cx + sx, cy + r * 0.46f); close() }
    inkPath(topF, EditorialColors.Gold, withShadow = true)
    inkPath(leftF, EditorialColors.Paper)
    inkPath(rightF, EditorialColors.Pink)
}

private fun DrawScope.drawSurpriseBoxScene(t: Float) {
    val shake = if (t in 0.4f..1.3f) sin((t - 0.4f) * 32f) * 3f else 0f
    val flapOpen = easeOutCubic(segProgress(t, 1.35f, 1.85f)) * (1f - segProgress(t, 7.0f, 7.6f))
    withTransform({ rotate(shake, Offset(200f, 250f)) }) {
        // Left & right flaps
        withTransform({ scale(1f, 0.1f + 0.9f * flapOpen, Offset(142f, 152f)) }) {
            val lFlap = Path().apply { moveTo(112f, 152f); lineTo(84f, 124f); lineTo(158f, 114f); lineTo(172f, 152f); close() }
            inkPath(lFlap, Color(0xFFCF9244), withShadow = true)
        }
        withTransform({ scale(1f, 0.1f + 0.9f * flapOpen, Offset(258f, 152f)) }) {
            val rFlap = Path().apply { moveTo(288f, 152f); lineTo(316f, 124f); lineTo(242f, 114f); lineTo(228f, 152f); close() }
            inkPath(rFlap, Color(0xFFCF9244), withShadow = true)
        }

        // Bouncing geometric prizes
        val popP = easeOutCubic(segProgress(t, 1.5f, 2.5f)) * (1f - segProgress(t, 6.6f, 7.2f))
        if (popP > 0.02f) {
            val riseY = (1f - popP) * 58f + sin(t * 2.4f) * 5f
            withTransform({ translate(0f, riseY); scale(0.35f + 0.65f * popP, 0.35f + 0.65f * popP, Offset(200f, 150f)) }) {
                inkPath(buildStarPath(204f, 118f, 5, 34f, 15f), EditorialColors.Gold, withShadow = true)
                inkCircle(150f, 130f, 19f, EditorialColors.Pink, withShadow = true)
                val tri = Path().apply { moveTo(246f, 150f); lineTo(270f, 106f); lineTo(294f, 150f); close() }
                inkPath(tri, EditorialColors.Blue, withShadow = true)
                withTransform({ translate(124f, 102f); rotate(-18f, Offset.Zero) }) {
                    inkRect(-13f, -13f, 26f, 26f, 5f, EditorialColors.Green, withShadow = true)
                }
            }
        }

        // Box body
        inkRect(112f, 150f, 176f, 100f, 6f, Color(0xFFE3A85A), withShadow = true)
        drawRect(EditorialColors.Paper.copy(alpha = 0.55f), Offset(190f, 153f), Size(20f, 94f))
        inkRect(128f, 196f, 56f, 36f, 3f, EditorialColors.Paper)
        drawRoundRect(EditorialColors.Ink.copy(alpha = 0.6f), Offset(136f, 206f), Size(38f, 5f), CornerRadius(2.5f, 2.5f))
        drawRoundRect(EditorialColors.Ink.copy(alpha = 0.35f), Offset(136f, 216f), Size(26f, 5f), CornerRadius(2.5f, 2.5f))
    }
    listOf(70f to 66f, 336f to 104f, 320f to 246f).forEachIndexed { idx, (sx, sy) ->
        val twk = 0.35f + 0.65f * abs(sin(t * 1.4f + idx * 0.7f))
        drawPath(buildStarPath(sx, sy, 4, 11f, 3.5f), Color.White.copy(alpha = twk))
    }
}

private fun DrawScope.drawExternalFallbackMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Calm neutral architectural file container with folded corner
    val cardW = min(w * 0.36f, h * 0.52f)
    val cardH = cardW * 1.18f
    val x = (w - cardW) * 0.5f
    val y = (h - cardH) * 0.47f
    val fold = cardW * 0.26f

    val sheet = Path().apply {
        moveTo(x, y)
        lineTo(x + cardW - fold, y)
        lineTo(x + cardW, y + fold)
        lineTo(x + cardW, y + cardH)
        lineTo(x, y + cardH)
        close()
    }
    drawPath(sheet, color = Color.White.copy(alpha = 0.06f))
    drawPath(sheet, color = accent.copy(alpha = 0.42f), style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round))

    val foldPath = Path().apply {
        moveTo(x + cardW - fold, y)
        lineTo(x + cardW - fold, y + fold)
        lineTo(x + cardW, y + fold)
    }
    drawPath(foldPath, color = accent.copy(alpha = 0.42f), style = Stroke(width = 1.2.dp.toPx()))

    listOf(0.45f, 0.72f, 0.56f).forEachIndexed { i, frac ->
        drawRoundRect(
            color = secondary.copy(alpha = 0.35f),
            topLeft = Offset(x + cardW * 0.18f, y + cardH * (0.42f + i * 0.16f)),
            size = Size(cardW * 0.64f * frac, 4.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx())
        )
    }
}

object ArtifactViewerResolver {
    fun resolveRoute(
        mimeType: String,
        fileNameOrExt: String,
        mediaType: String = "",
        isRunnableHtmlOrAio: Boolean = false
    ): ArtifactViewRoute {
        if (isRunnableHtmlOrAio) return ArtifactViewRoute.InteractiveWebApp
        val typeLow = mediaType.uppercase()
        val mimeLow = mimeType.lowercase()
        val ext = fileNameOrExt.lowercase().substringAfterLast('.', fileNameOrExt.lowercase())
        return when {
            typeLow == "IMAGE" || mimeLow.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "gif") ->
                ArtifactViewRoute.ImageLightbox
            typeLow in setOf("AUDIO", "MUSIC") || mimeLow.startsWith("audio/") || ext in setOf("wav", "mp3", "m4a", "ogg", "aac") ->
                ArtifactViewRoute.AudioPlayer
            typeLow == "VIDEO" || mimeLow.startsWith("video/") || ext in setOf("mp4", "webm", "mkv", "mov") ->
                ArtifactViewRoute.VideoPlayer
            typeLow in setOf("TRANSCRIPT", "DOCUMENT") || ext in setOf("txt", "md", "json", "csv") ->
                ArtifactViewRoute.DocumentReader
            else -> ArtifactViewRoute.ExternalSystemChooser
        }
    }
}

object ArtifactFallbackHandler {

    fun openExternalOrShare(
        context: Context,
        filePath: String,
        title: String,
        mimeTypeHint: String = ""
    ) {
        val file = File(filePath)
        if (!file.exists()) {
            Toast.makeText(context, "File is no longer on device.", Toast.LENGTH_SHORT).show()
            return
        }
        val ext = file.extension.lowercase()
        val mime = mimeTypeHint.ifBlank {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        }
        val uri: Uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrElse {
            shareFallbackText(context, title, "Created with AIO Mobile: ${file.name}")
            return
        }

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val started = runCatching {
            context.startActivity(Intent.createChooser(viewIntent, "Open $title"))
            true
        }.getOrDefault(false)

        if (!started) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(Intent.createChooser(sendIntent, "Share $title"))
            }.onFailure {
                Toast.makeText(context, "No compatible viewer found for ${file.name}.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun shareFallbackText(context: Context, subject: String, text: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share $subject")) }
    }
}
