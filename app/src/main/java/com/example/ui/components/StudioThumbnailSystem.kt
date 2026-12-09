package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.ArkCategory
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

    fun fromArkCategory(category: ArkCategory?): ArtifactCategory = when (category) {
        ArkCategory.GAME, ArkCategory.SIMULATION -> ArtifactCategory.GAME
        ArkCategory.OPEN_WORLD -> ArtifactCategory.THREE_D_MODEL
        ArkCategory.WEBSITE -> ArtifactCategory.WEBSITE
        ArkCategory.MINI_APP, ArkCategory.PRODUCTION_APP, ArkCategory.UTILITY_DASHBOARD, ArkCategory.AI_PLAYGROUND -> ArtifactCategory.APP_SOFTWARE
        ArkCategory.DOCUMENT, ArkCategory.PRESENTATION, ArkCategory.VISUAL_NOVEL -> ArtifactCategory.DOCUMENT
        ArkCategory.MUSIC_PLAYER -> ArtifactCategory.MUSIC_AUDIO
        ArkCategory.QUIZ_FORM -> ArtifactCategory.STUDY_MATERIAL
        ArkCategory.MOTION_GRAPHIC -> ArtifactCategory.ANIMATION_MOTION
        ArkCategory.DIAGRAM, ArkCategory.DATA_VISUAL, ArkCategory.GEOMETRY -> ArtifactCategory.DIAGRAM
        null -> ArtifactCategory.GENERAL_AIO
    }

    fun classify(
        title: String = "",
        rawKind: String = "",
        arkCategory: ArkCategory? = null,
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
            // Refine ArkCategory edge cases with prompt/title/source signals
            if (titleLow.contains("comic") || titleLow.contains("manga") || sample.contains("speech-bubble") || sample.contains("comic-panel")) {
                return ArtifactClassification(ArtifactCategory.COMIC, 0.88f, "Sequential comic")
            }
            if (sample.contains("webgl") || sample.contains("three.js") || sample.contains("voxel") || sample.contains("pointscape")) {
                return ArtifactClassification(ArtifactCategory.THREE_D_MODEL, 0.90f, "3D scene")
            }
            val mapped = fromArkCategory(arkCategory)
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
                bgStart = Color(0xFF0A1228), bgMid = Color(0xFF15254A), bgEnd = Color(0xFF080E1F),
                accent = Color(0xFF38BDF8), secondary = Color(0xFFF59E0B),
                surfaceHighlight = Color(0xFFE0F2FE), layoutCue = "Arcade stage + kinetic horizon"
            )
            ArtifactCategory.ART_IMAGE -> ThumbnailSpec(
                category, "ART",
                bgStart = Color(0xFF1B1022), bgMid = Color(0xFF31193B), bgEnd = Color(0xFF120B17),
                accent = Color(0xFFF472B6), secondary = Color(0xFFFBBF24),
                surfaceHighlight = Color(0xFFFCE7F3), layoutCue = "Gallery matte + expressive strokes"
            )
            ArtifactCategory.VIDEO -> ThumbnailSpec(
                category, "VIDEO",
                bgStart = Color(0xFF140D1B), bgMid = Color(0xFF281736), bgEnd = Color(0xFF0B0812),
                accent = Color(0xFFFB7185), secondary = Color(0xFF60A5FA),
                surfaceHighlight = Color(0xFFFFE4E6), layoutCue = "Widescreen cinema frame + timeline"
            )
            ArtifactCategory.WEBSITE -> ThumbnailSpec(
                category, "WEB",
                bgStart = Color(0xFF0A1923), bgMid = Color(0xFF113142), bgEnd = Color(0xFF071118),
                accent = Color(0xFF2DD4BF), secondary = Color(0xFF38BDF8),
                surfaceHighlight = Color(0xFFCCFBF1), layoutCue = "Browser chrome + multi-column layout"
            )
            ArtifactCategory.APP_SOFTWARE -> ThumbnailSpec(
                category, "APP",
                bgStart = Color(0xFF0D1426), bgMid = Color(0xFF192746), bgEnd = Color(0xFF090E1B),
                accent = Color(0xFF818CF8), secondary = Color(0xFF22D3EE),
                surfaceHighlight = Color(0xFFE0E7FF), layoutCue = "Bento utility panels + controls"
            )
            ArtifactCategory.DOCUMENT -> ThumbnailSpec(
                category, "DOC",
                bgStart = Color(0xFF151922), bgMid = Color(0xFF232936), bgEnd = Color(0xFF10131B),
                accent = Color(0xFFFBBF24), secondary = Color(0xFF94A3B8),
                surfaceHighlight = Color(0xFFF8FAFC), layoutCue = "Editorial folio sheet + typographic hierarchy"
            )
            ArtifactCategory.MUSIC_AUDIO -> ThumbnailSpec(
                category, "AUDIO",
                bgStart = Color(0xFF091B18), bgMid = Color(0xFF11342D), bgEnd = Color(0xFF06120F),
                accent = Color(0xFF34D399), secondary = Color(0xFF2DD4BF),
                surfaceHighlight = Color(0xFFD1FAE5), layoutCue = "Harmonic curves + resonance wheel"
            )
            ArtifactCategory.STUDY_MATERIAL -> ThumbnailSpec(
                category, "STUDY",
                bgStart = Color(0xFF1A160B), bgMid = Color(0xFF2F2611), bgEnd = Color(0xFF120E07),
                accent = Color(0xFFF59E0B), secondary = Color(0xFFFB923C),
                surfaceHighlight = Color(0xFFFEF3C7), layoutCue = "Fanned study cards + mastery ring"
            )
            ArtifactCategory.COMIC -> ThumbnailSpec(
                category, "COMIC",
                bgStart = Color(0xFF1D1119), bgMid = Color(0xFF371C2D), bgEnd = Color(0xFF130B10),
                accent = Color(0xFFFB7185), secondary = Color(0xFFFDE047),
                surfaceHighlight = Color(0xFFFFF1F2), layoutCue = "Slanted panel gutters + dialogue bubble"
            )
            ArtifactCategory.ANIMATION_MOTION -> ThumbnailSpec(
                category, "MOTION",
                bgStart = Color(0xFF111229), bgMid = Color(0xFF22234F), bgEnd = Color(0xFF0A0B1B),
                accent = Color(0xFFA78BFA), secondary = Color(0xFF38BDF8),
                surfaceHighlight = Color(0xFFEDE9FE), layoutCue = "Bezier trajectory + echo keyframes"
            )
            ArtifactCategory.DIAGRAM -> ThumbnailSpec(
                category, "DIAGRAM",
                bgStart = Color(0xFF0A1920), bgMid = Color(0xFF13303C), bgEnd = Color(0xFF071116),
                accent = Color(0xFF22D3EE), secondary = Color(0xFF34D399),
                surfaceHighlight = Color(0xFFCFFAFE), layoutCue = "Node topology + clean flow connectors"
            )
            ArtifactCategory.THREE_D_MODEL -> ThumbnailSpec(
                category, "3D",
                bgStart = Color(0xFF0D1726), bgMid = Color(0xFF182C46), bgEnd = Color(0xFF080E18),
                accent = Color(0xFF60A5FA), secondary = Color(0xFFA78BFA),
                surfaceHighlight = Color(0xFFDBEAFE), layoutCue = "Isometric faceted prism + axis"
            )
            ArtifactCategory.GENERAL_AIO -> generalSpec
            ArtifactCategory.EXTERNAL_UNCLASSIFIED -> externalFallbackSpec
        }
    }

    private val generalSpec = ThumbnailSpec(
        ArtifactCategory.GENERAL_AIO, "AIO",
        bgStart = Color(0xFF0C1221), bgMid = Color(0xFF16213B), bgEnd = Color(0xFF080D18),
        accent = Color(0xFF38BDF8), secondary = Color(0xFF818CF8),
        surfaceHighlight = Color(0xFFE0F2FE), layoutCue = "General AIO crystal fold"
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
    config: ShineEffectConfig = ShineEffectConfig()
): Modifier = composed {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = remember(context) { ShineEffectRenderer.isReducedMotionEnabled(context) }
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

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
    val active = isOnScreen && isResumed && !reducedMotion

    LaunchedEffect(active, seedKey, config) {
        if (!active) {
            progress.snapTo(-0.35f)
            return@LaunchedEffect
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

    drawWithContent {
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

/**
 * Renders distinct, art-directed vector artwork for any [ArtifactCategory] and [ThumbnailLifecycleState]
 * with zero dot-matrix patterns.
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
    modifier: Modifier = Modifier
) {
    val spec = remember(category, lifecycleState) { ThumbnailRegistry.specFor(category, lifecycleState) }
    val accent = accentOverride ?: spec.accent
    val secondary = secondaryOverride ?: spec.secondary
    val bgStart = bgDeepOverride ?: spec.bgStart
    val bgMid = bgMidOverride ?: spec.bgMid
    val bgEnd = bgDeepOverride ?: spec.bgEnd
    val seed = remember(seedKey, category) { abs((seedKey + category.name).hashCode()) }

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 2f || h <= 2f) return@Canvas

            // Base directional surface wash
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(bgStart, bgMid, bgEnd),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )

            // Ambient lighting pools (softly off-center so composition feels authored, not a flat void)
            val glowX = w * (0.22f + (seed % 4) * 0.14f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(glowX, h * 0.28f),
                    radius = w * 0.62f
                ),
                center = Offset(glowX, h * 0.28f),
                radius = w * 0.62f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = 0.20f), Color.Transparent),
                    center = Offset(w * 0.84f, h * 0.74f),
                    radius = w * 0.50f
                ),
                center = Offset(w * 0.84f, h * 0.74f),
                radius = w * 0.50f
            )

            // Category-specific signature artwork
            when {
                lifecycleState == ThumbnailLifecycleState.GENERAL || lifecycleState == ThumbnailLifecycleState.CLASSIFYING || category == ArtifactCategory.GENERAL_AIO ->
                    drawGeneralAioMotif(w, h, accent, secondary)
                category == ArtifactCategory.EXTERNAL_UNCLASSIFIED || lifecycleState == ThumbnailLifecycleState.FALLBACK ->
                    drawExternalFallbackMotif(w, h, accent, secondary)
                category == ArtifactCategory.GAME -> drawGameMotif(w, h, accent, secondary, seed)
                category == ArtifactCategory.ART_IMAGE -> drawArtImageMotif(w, h, accent, secondary, seed)
                category == ArtifactCategory.VIDEO -> drawVideoMotif(w, h, accent, secondary)
                category == ArtifactCategory.WEBSITE -> drawWebsiteMotif(w, h, accent, secondary)
                category == ArtifactCategory.APP_SOFTWARE -> drawAppMotif(w, h, accent, secondary)
                category == ArtifactCategory.DOCUMENT -> drawDocumentMotif(w, h, accent, secondary)
                category == ArtifactCategory.MUSIC_AUDIO -> drawMusicAudioMotif(w, h, accent, secondary, seed)
                category == ArtifactCategory.STUDY_MATERIAL -> drawStudyMotif(w, h, accent, secondary)
                category == ArtifactCategory.COMIC -> drawComicMotif(w, h, accent, secondary)
                category == ArtifactCategory.ANIMATION_MOTION -> drawMotionMotif(w, h, accent, secondary)
                category == ArtifactCategory.DIAGRAM -> drawDiagramMotif(w, h, accent, secondary)
                category == ArtifactCategory.THREE_D_MODEL -> draw3DModelMotif(w, h, accent, secondary)
                else -> drawGeneralAioMotif(w, h, accent, secondary)
            }

            // Crisp top specular edge highlight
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

private fun DrawScope.drawGeneralAioMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Architectural folded glass ribbon + faceted AIO prism
    val ribbon = Path().apply {
        moveTo(0f, h * 0.78f)
        cubicTo(w * 0.28f, h * 0.42f, w * 0.56f, h * 0.84f, w, h * 0.28f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(
        path = ribbon,
        brush = Brush.verticalGradient(listOf(accent.copy(alpha = 0.20f), Color.Transparent))
    )
    val cx = w * 0.50f
    val cy = h * 0.46f
    val r = min(w, h) * 0.22f
    val diamond = Path().apply {
        moveTo(cx, cy - r)
        lineTo(cx + r * 0.92f, cy)
        lineTo(cx, cy + r)
        lineTo(cx - r * 0.92f, cy)
        close()
    }
    drawPath(
        path = diamond,
        brush = Brush.linearGradient(listOf(accent.copy(alpha = 0.34f), secondary.copy(alpha = 0.14f)))
    )
    drawPath(
        path = diamond,
        color = Color.White.copy(alpha = 0.38f),
        style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round)
    )
    drawLine(Color.White.copy(alpha = 0.24f), Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = 1.dp.toPx())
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

    // Three restrained content bars inside the neutral container
    listOf(0.45f, 0.72f, 0.56f).forEachIndexed { i, frac ->
        drawRoundRect(
            color = secondary.copy(alpha = 0.35f),
            topLeft = Offset(x + cardW * 0.18f, y + cardH * (0.42f + i * 0.16f)),
            size = Size(cardW * 0.64f * frac, 4.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx())
        )
    }
}

private fun DrawScope.drawGameMotif(w: Float, h: Float, accent: Color, secondary: Color, seed: Int) {
    // Layered mountain silhouettes + sculpted play arc + controller silhouette
    val hill1 = Path().apply {
        moveTo(0f, h * 0.74f)
        lineTo(w * 0.22f, h * 0.54f)
        lineTo(w * 0.44f, h * 0.68f)
        lineTo(w * 0.72f, h * 0.48f)
        lineTo(w, h * 0.70f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(hill1, color = accent.copy(alpha = 0.16f))

    val hill2 = Path().apply {
        moveTo(0f, h * 0.84f)
        cubicTo(w * 0.30f, h * 0.66f, w * 0.64f, h * 0.90f, w, h * 0.74f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(hill2, color = secondary.copy(alpha = 0.18f))

    // Hero kinetic arc & orb
    val arcPath = Path().apply {
        moveTo(w * 0.14f, h * 0.70f)
        quadraticTo(w * 0.50f, h * 0.16f, w * 0.82f, h * 0.46f)
    }
    drawPath(arcPath, color = accent.copy(alpha = 0.55f), style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))

    val targetX = w * (0.68f + (seed % 2) * 0.08f)
    val targetY = h * 0.38f
    drawCircle(color = secondary.copy(alpha = 0.85f), radius = 9.dp.toPx(), center = Offset(targetX, targetY))
    drawCircle(color = Color.White.copy(alpha = 0.55f), radius = 15.dp.toPx(), center = Offset(targetX, targetY), style = Stroke(1.3.dp.toPx()))

    // Sculptural gamepad contour
    val padW = w * 0.26f
    val padH = h * 0.19f
    val px = w * 0.16f
    val py = h * 0.34f
    drawRoundRect(
        color = Color.White.copy(alpha = 0.10f),
        topLeft = Offset(px, py),
        size = Size(padW, padH),
        cornerRadius = CornerRadius(padH * 0.5f)
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.62f),
        topLeft = Offset(px, py),
        size = Size(padW, padH),
        cornerRadius = CornerRadius(padH * 0.5f),
        style = Stroke(width = 1.4.dp.toPx())
    )
    drawCircle(Color.White.copy(alpha = 0.82f), 2.5.dp.toPx(), Offset(px + padW * 0.72f, py + padH * 0.40f))
    drawCircle(secondary.copy(alpha = 0.90f), 2.5.dp.toPx(), Offset(px + padW * 0.82f, py + padH * 0.60f))
}

private fun DrawScope.drawArtImageMotif(w: Float, h: Float, accent: Color, secondary: Color, seed: Int) {
    // Asymmetric framed gallery canvas with organic painterly ribbons & palette swatches
    val fw = w * 0.56f
    val fh = h * 0.64f
    val fx = w * 0.18f
    val fy = h * 0.18f
    withTransform({ rotate(degrees = if (seed % 2 == 0) -2.2f else 2.2f, pivot = Offset(fx + fw * 0.5f, fy + fh * 0.5f)) }) {
        drawRoundRect(
            color = Color.White.copy(alpha = 0.08f),
            topLeft = Offset(fx, fy),
            size = Size(fw, fh),
            cornerRadius = CornerRadius(14.dp.toPx())
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.34f),
            topLeft = Offset(fx, fy),
            size = Size(fw, fh),
            cornerRadius = CornerRadius(14.dp.toPx()),
            style = Stroke(width = 1.3.dp.toPx())
        )
        val stroke = Path().apply {
            moveTo(fx + fw * 0.12f, fy + fh * 0.72f)
            cubicTo(fx + fw * 0.34f, fy + fh * 0.18f, fx + fw * 0.64f, fy + fh * 0.82f, fx + fw * 0.88f, fy + fh * 0.30f)
        }
        drawPath(
            stroke,
            brush = Brush.horizontalGradient(listOf(accent.copy(alpha = 0.88f), secondary.copy(alpha = 0.85f))),
            style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
        )
        drawCircle(secondary.copy(alpha = 0.82f), radius = fh * 0.15f, center = Offset(fx + fw * 0.30f, fy + fh * 0.32f))
    }
    // Floating swatch pills on right
    listOf(accent, secondary, Color.White.copy(alpha = 0.78f)).forEachIndexed { i, c ->
        drawCircle(
            color = c,
            radius = 7.dp.toPx(),
            center = Offset(w * 0.84f, h * (0.34f + i * 0.14f))
        )
    }
}

private fun DrawScope.drawVideoMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Cinema letterbox bars + centered play emblem + timeline scrubber bar
    drawRect(color = Color.Black.copy(alpha = 0.28f), topLeft = Offset.Zero, size = Size(w, h * 0.14f))
    drawRect(color = Color.Black.copy(alpha = 0.28f), topLeft = Offset(0f, h * 0.84f), size = Size(w, h * 0.16f))

    val cx = w * 0.50f
    val cy = h * 0.45f
    val ringR = min(w, h) * 0.18f
    drawCircle(color = Color.White.copy(alpha = 0.12f), radius = ringR, center = Offset(cx, cy))
    drawCircle(color = accent.copy(alpha = 0.72f), radius = ringR, center = Offset(cx, cy), style = Stroke(width = 1.8.dp.toPx()))

    val triR = ringR * 0.45f
    val tri = Path().apply {
        moveTo(cx - triR * 0.55f, cy - triR * 0.85f)
        lineTo(cx + triR * 1.0f, cy)
        lineTo(cx - triR * 0.55f, cy + triR * 0.85f)
        close()
    }
    drawPath(tri, color = Color.White.copy(alpha = 0.92f), style = Fill)

    // Scrubber bar in lower frame
    val barY = h * 0.75f
    drawRoundRect(
        color = Color.White.copy(alpha = 0.18f),
        topLeft = Offset(w * 0.16f, barY),
        size = Size(w * 0.68f, 4.dp.toPx()),
        cornerRadius = CornerRadius(2.dp.toPx())
    )
    drawRoundRect(
        color = accent,
        topLeft = Offset(w * 0.16f, barY),
        size = Size(w * 0.28f, 4.dp.toPx()),
        cornerRadius = CornerRadius(2.dp.toPx())
    )
    drawCircle(secondary, 4.5.dp.toPx(), Offset(w * 0.44f, barY + 2.dp.toPx()))
}

private fun DrawScope.drawWebsiteMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Crisp browser window with top URL bar + hero split + modular columns
    val bx = w * 0.13f
    val by = h * 0.16f
    val bw = w * 0.74f
    val bh = h * 0.68f
    drawRoundRect(Color.White.copy(alpha = 0.06f), Offset(bx, by), Size(bw, bh), CornerRadius(12.dp.toPx()))
    drawRoundRect(accent.copy(alpha = 0.36f), Offset(bx, by), Size(bw, bh), CornerRadius(12.dp.toPx()), style = Stroke(1.2.dp.toPx()))
    // Address pill
    drawRoundRect(
        color = Color.White.copy(alpha = 0.16f),
        topLeft = Offset(bx + 12.dp.toPx(), by + 10.dp.toPx()),
        size = Size(bw - 24.dp.toPx(), 10.dp.toPx()),
        cornerRadius = CornerRadius(5.dp.toPx())
    )
    // Hero banner inside page
    drawRoundRect(
        brush = Brush.horizontalGradient(listOf(accent.copy(alpha = 0.35f), secondary.copy(alpha = 0.22f))),
        topLeft = Offset(bx + 12.dp.toPx(), by + 28.dp.toPx()),
        size = Size(bw - 24.dp.toPx(), bh * 0.36f),
        cornerRadius = CornerRadius(8.dp.toPx())
    )
    // 2 bottom grid cards
    val colW = (bw - 32.dp.toPx()) * 0.5f
    drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(bx + 12.dp.toPx(), by + bh * 0.66f), Size(colW, bh * 0.24f), CornerRadius(7.dp.toPx()))
    drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(bx + 20.dp.toPx() + colW, by + bh * 0.66f), Size(colW, bh * 0.24f), CornerRadius(7.dp.toPx()))
}

private fun DrawScope.drawAppMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Bento UI cards + elevated foreground action tile
    val x0 = w * 0.16f
    val y0 = h * 0.20f
    val cw = w * 0.32f
    val ch = h * 0.26f
    drawRoundRect(Color.White.copy(alpha = 0.09f), Offset(x0, y0), Size(cw, ch), CornerRadius(11.dp.toPx()))
    drawRoundRect(accent.copy(alpha = 0.32f), Offset(x0, y0 + ch + 10.dp.toPx()), Size(cw, ch * 1.1f), CornerRadius(11.dp.toPx()))
    drawRoundRect(
        color = Color.White.copy(alpha = 0.12f),
        topLeft = Offset(x0 + cw + 12.dp.toPx(), y0),
        size = Size(w * 0.35f, h * 0.58f),
        cornerRadius = CornerRadius(14.dp.toPx())
    )
    drawRoundRect(
        color = secondary.copy(alpha = 0.45f),
        topLeft = Offset(x0 + cw + 12.dp.toPx(), y0),
        size = Size(w * 0.35f, h * 0.58f),
        cornerRadius = CornerRadius(14.dp.toPx()),
        style = Stroke(1.3.dp.toPx())
    )
    // Toggle pill inside large pane
    drawRoundRect(accent.copy(alpha = 0.85f), Offset(x0 + cw + 24.dp.toPx(), y0 + 18.dp.toPx()), Size(w * 0.16f, 10.dp.toPx()), CornerRadius(5.dp.toPx()))
    drawRoundRect(Color.White.copy(alpha = 0.30f), Offset(x0 + cw + 24.dp.toPx(), y0 + 38.dp.toPx()), Size(w * 0.24f, 6.dp.toPx()), CornerRadius(3.dp.toPx()))
}

private fun DrawScope.drawDocumentMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Stacked manuscript folio pages with crisp editorial lines + bookmark tab
    val dw = w * 0.44f
    val dh = h * 0.72f
    val dx = w * 0.28f
    val dy = h * 0.14f
    drawRoundRect(secondary.copy(alpha = 0.18f), Offset(dx + 12.dp.toPx(), dy + 8.dp.toPx()), Size(dw, dh), CornerRadius(10.dp.toPx()))
    drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(dx, dy), Size(dw, dh), CornerRadius(10.dp.toPx()))
    drawRoundRect(Color.White.copy(alpha = 0.34f), Offset(dx, dy), Size(dw, dh), CornerRadius(10.dp.toPx()), style = Stroke(1.2.dp.toPx()))

    // Bookmark accent
    drawRect(accent.copy(alpha = 0.88f), topLeft = Offset(dx + dw * 0.74f, dy), size = Size(10.dp.toPx(), 20.dp.toPx()))

    // Headline + body lines
    drawRoundRect(accent.copy(alpha = 0.80f), Offset(dx + 16.dp.toPx(), dy + 22.dp.toPx()), Size(dw * 0.46f, 7.dp.toPx()), CornerRadius(3.dp.toPx()))
    listOf(0.76f, 0.68f, 0.78f, 0.52f).forEachIndexed { idx, frac ->
        drawRoundRect(
            color = Color.White.copy(alpha = 0.32f),
            topLeft = Offset(dx + 16.dp.toPx(), dy + 42.dp.toPx() + idx * 14.dp.toPx()),
            size = Size((dw - 32.dp.toPx()) * frac, 4.5.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx())
        )
    }
}

private fun DrawScope.drawMusicAudioMotif(w: Float, h: Float, accent: Color, secondary: Color, seed: Int) {
    // Layered harmonic waveform ribbons + vinyl resonance wheel
    val path1 = Path()
    val path2 = Path()
    val steps = 44
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val x = t * w
        val env = sin(t * PI).toFloat()
        val y1 = h * 0.50f + sin(t * PI * 4.0 + seed).toFloat() * h * 0.22f * env
        val y2 = h * 0.52f + cos(t * PI * 3.0 + seed * 0.4).toFloat() * h * 0.15f * env
        if (i == 0) {
            path1.moveTo(x, y1)
            path2.moveTo(x, y2)
        } else {
            path1.lineTo(x, y1)
            path2.lineTo(x, y2)
        }
    }
    drawPath(path1, accent.copy(alpha = 0.80f), style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
    drawPath(path2, secondary.copy(alpha = 0.46f), style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
    drawCircle(Color.White.copy(alpha = 0.14f), radius = h * 0.16f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(1.2.dp.toPx()))
    drawCircle(accent, radius = 5.dp.toPx(), center = Offset(w * 0.5f, h * 0.5f))
}

private fun DrawScope.drawStudyMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Fanned overlapping study flashcards + progress arc
    val cw = w * 0.42f
    val ch = h * 0.48f
    val cx = w * 0.46f
    val cy = h * 0.52f
    withTransform({ rotate(-8f, pivot = Offset(cx, cy)) }) {
        drawRoundRect(secondary.copy(alpha = 0.26f), Offset(cx - cw * 0.52f, cy - ch * 0.52f), Size(cw, ch), CornerRadius(12.dp.toPx()))
    }
    withTransform({ rotate(4f, pivot = Offset(cx, cy)) }) {
        drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(cx - cw * 0.42f, cy - ch * 0.52f), Size(cw, ch), CornerRadius(12.dp.toPx()))
        drawRoundRect(accent.copy(alpha = 0.72f), Offset(cx - cw * 0.42f, cy - ch * 0.52f), Size(cw, ch), CornerRadius(12.dp.toPx()), style = Stroke(1.4.dp.toPx()))
        drawRoundRect(accent.copy(alpha = 0.85f), Offset(cx - cw * 0.26f, cy - ch * 0.26f), Size(cw * 0.52f, 6.dp.toPx()), CornerRadius(3.dp.toPx()))
        drawRoundRect(Color.White.copy(alpha = 0.40f), Offset(cx - cw * 0.26f, cy - ch * 0.06f), Size(cw * 0.64f, 4.5.dp.toPx()), CornerRadius(2.dp.toPx()))
    }
}

private fun DrawScope.drawComicMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Dynamic multi-panel comic spread + clean speech bubble silhouette
    val padX = w * 0.16f
    val padY = h * 0.18f
    val gw = w * 0.68f
    val gh = h * 0.64f
    val topH = gh * 0.46f
    drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(padX, padY), Size(gw * 0.58f, topH), CornerRadius(8.dp.toPx()))
    drawRoundRect(accent.copy(alpha = 0.62f), Offset(padX, padY), Size(gw * 0.58f, topH), CornerRadius(8.dp.toPx()), style = Stroke(1.5.dp.toPx()))
    drawRoundRect(secondary.copy(alpha = 0.28f), Offset(padX + gw * 0.62f, padY), Size(gw * 0.38f, topH), CornerRadius(8.dp.toPx()))
    drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(padX, padY + topH + 8.dp.toPx()), Size(gw, gh - topH - 8.dp.toPx()), CornerRadius(8.dp.toPx()))
    // Crisp speech bubble inside bottom panel
    drawOval(Color.White.copy(alpha = 0.82f), Offset(padX + gw * 0.14f, padY + topH + 16.dp.toPx()), Size(gw * 0.30f, 22.dp.toPx()))
}

private fun DrawScope.drawMotionMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Bezier motion curve with 3 echoing keyframe silhouettes
    val trajectory = Path().apply {
        moveTo(w * 0.14f, h * 0.68f)
        cubicTo(w * 0.34f, h * 0.20f, w * 0.66f, h * 0.78f, w * 0.86f, h * 0.28f)
    }
    drawPath(trajectory, accent.copy(alpha = 0.52f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    listOf(
        Triple(0.26f, 0.50f, 0.25f),
        Triple(0.50f, 0.48f, 0.52f),
        Triple(0.76f, 0.38f, 0.92f)
    ).forEach { (fx, fy, al) ->
        drawCircle(secondary.copy(alpha = al * 0.5f), radius = 14.dp.toPx(), center = Offset(w * fx, h * fy))
        drawCircle(Color.White.copy(alpha = al), radius = 7.dp.toPx(), center = Offset(w * fx, h * fy))
    }
}

private fun DrawScope.drawDiagramMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Connected architecture nodes with clean orthogonal/smooth links
    val left = Offset(w * 0.22f, h * 0.48f)
    val topRight = Offset(w * 0.70f, h * 0.30f)
    val botRight = Offset(w * 0.70f, h * 0.68f)
    drawLine(accent.copy(alpha = 0.55f), left, topRight, strokeWidth = 1.8.dp.toPx())
    drawLine(secondary.copy(alpha = 0.55f), left, botRight, strokeWidth = 1.8.dp.toPx())

    listOf(left to accent, topRight to secondary, botRight to accent).forEach { (pos, col) ->
        val nw = 54.dp.toPx()
        val nh = 26.dp.toPx()
        drawRoundRect(
            color = Color.White.copy(alpha = 0.10f),
            topLeft = Offset(pos.x - nw * 0.5f, pos.y - nh * 0.5f),
            size = Size(nw, nh),
            cornerRadius = CornerRadius(8.dp.toPx())
        )
        drawRoundRect(
            color = col.copy(alpha = 0.72f),
            topLeft = Offset(pos.x - nw * 0.5f, pos.y - nh * 0.5f),
            size = Size(nw, nh),
            cornerRadius = CornerRadius(8.dp.toPx()),
            style = Stroke(width = 1.3.dp.toPx())
        )
    }
}

private fun DrawScope.draw3DModelMotif(w: Float, h: Float, accent: Color, secondary: Color) {
    // Lit isometric cube + floor plane grid cues (clean geometric 3D, zero neon dot clutter)
    val cx = w * 0.50f
    val cy = h * 0.46f
    val r = min(w, h) * 0.23f
    val topY = cy - r
    val midUpY = cy - r * 0.46f
    val midDnY = cy + r * 0.46f
    val botY = cy + r
    val sideX = r * 0.86f

    // Horizon ring on floor
    drawOval(
        color = accent.copy(alpha = 0.22f),
        topLeft = Offset(cx - r * 1.45f, botY - r * 0.24f),
        size = Size(r * 2.90f, r * 0.52f),
        style = Stroke(1.2.dp.toPx())
    )
    val topFace = Path().apply {
        moveTo(cx, topY); lineTo(cx + sideX, midUpY); lineTo(cx, cy); lineTo(cx - sideX, midUpY); close()
    }
    val leftFace = Path().apply {
        moveTo(cx - sideX, midUpY); lineTo(cx, cy); lineTo(cx, botY); lineTo(cx - sideX, midDnY); close()
    }
    val rightFace = Path().apply {
        moveTo(cx + sideX, midUpY); lineTo(cx, cy); lineTo(cx, botY); lineTo(cx + sideX, midDnY); close()
    }
    drawPath(topFace, color = accent.copy(alpha = 0.34f))
    drawPath(leftFace, color = secondary.copy(alpha = 0.24f))
    drawPath(rightFace, color = Color.White.copy(alpha = 0.12f))
    drawPath(topFace, Color.White.copy(alpha = 0.65f), style = Stroke(1.3.dp.toPx(), join = StrokeJoin.Round))
    drawPath(leftFace, accent.copy(alpha = 0.65f), style = Stroke(1.2.dp.toPx(), join = StrokeJoin.Round))
    drawPath(rightFace, secondary.copy(alpha = 0.65f), style = Stroke(1.2.dp.toPx(), join = StrokeJoin.Round))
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
