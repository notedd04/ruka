package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.aioFluidCardAura
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class StreamingDraftInfo(
    val title: String,
    val kindLabel: String,
    val progressPercent: Int,
    val isFinalizing: Boolean = false,
    val isVerifying: Boolean = false,
    val category: ArtifactCategory = ArtifactCategory.GENERAL_AIO,
    val lifecycleState: ThumbnailLifecycleState = ThumbnailLifecycleState.CLASSIFYING
)

private val TITLE_JSON_REGEX = Regex(""""title"\s*:\s*"([^"]+)"""")
private val KIND_JSON_REGEX = Regex(""""kind"\s*:\s*"([^"]+)"""")

private val INLINE_AIO_TITLE_REGEX = Regex(
    """(?:^|\s)@title[ \t]+(.+?)(?=\s+@(?:kind|subtitle|base|use|theme|palette|font|orientation)\b|\s*<|\r|\n|$)""",
    RegexOption.IGNORE_CASE
)
private val INLINE_AIO_KIND_REGEX = Regex("""(?:^|\s)@kind[ \t]+(\S+)""", RegexOption.IGNORE_CASE)

fun estimateDraftProgressPercent(bodyLength: Int): Int {
    if (bodyLength <= 0) return 12
    val scaled = 12 + (sqrt(bodyLength.toFloat()) * 2.15f).roundToInt()
    return scaled.coerceIn(12, 99)
}

fun detectStreamingDraftInfo(lang: String, partialBody: String): StreamingDraftInfo? {
    val cleanLang = lang.lowercase().trim()
    val linesCount = partialBody.lines().size
    val isActionFence = cleanLang in setOf("aio-action", "action", "tool", "device-action", "aio-widget", "widget")
    if (isActionFence) return null
    val trimmedHead = partialBody.trimStart().take(360)
    val looksLikeWebOrAio = trimmedHead.contains("<!doctype", ignoreCase = true) ||
        trimmedHead.contains("<html", ignoreCase = true) ||
        trimmedHead.contains("@title", ignoreCase = true) ||
        trimmedHead.contains("@kind", ignoreCase = true) ||
        trimmedHead.contains("<svg", ignoreCase = true)
    val isArkOrWeb = cleanLang in setOf("aio-ark", "aio", "ark", "html", "svg", "htm") || looksLikeWebOrAio
    val isSubstantialCode = linesCount >= 3 && cleanLang != "json"
    if (!isArkOrWeb && !isSubstantialCode) return null

    val title = TITLE_JSON_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        .ifBlank { INLINE_AIO_TITLE_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank { Regex("(?m)^title:[ \\t]*(.+)$", RegexOption.IGNORE_CASE).find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank { Regex("<title>([^<\\n]{1,42})</title>", RegexOption.IGNORE_CASE).find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank {
            when (cleanLang) {
                "aio-ark", "aio" -> ""
                "html", "htm" -> "Interactive Draft"
                "svg" -> "Vector Graphic"
                else -> "${cleanLang.uppercase().ifBlank { "Code" }} Draft"
            }
        }
    val rawKind = KIND_JSON_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        .ifBlank { INLINE_AIO_KIND_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank { Regex("(?m)^kind:[ \\t]*(\\S+)", RegexOption.IGNORE_CASE).find(partialBody)?.groupValues?.getOrNull(1).orEmpty() }

    val resolvedArk = com.example.engine.AioCreationCatalog.resolve(rawKind)
    val classified = ArtifactClassifier.classify(
        title = title,
        rawKind = rawKind,
        arkCategory = resolvedArk,
        fileNameOrExt = cleanLang,
        partialSource = partialBody
    )
    val pct = estimateDraftProgressPercent(partialBody.length)
    val lifecycle = when {
        classified.category == ArtifactCategory.GENERAL_AIO && partialBody.length < 180 -> ThumbnailLifecycleState.GENERAL
        classified.category == ArtifactCategory.GENERAL_AIO -> ThumbnailLifecycleState.CLASSIFYING
        pct < 40 -> ThumbnailLifecycleState.CATEGORY_ASSIGNED
        else -> ThumbnailLifecycleState.PROVISIONAL
    }

    val kindLabel = if (classified.category != ArtifactCategory.GENERAL_AIO) {
        classified.category.badge
    } else if (cleanLang == "aio-ark" || cleanLang == "aio") {
        "AIO"
    } else {
        cleanLang.uppercase().ifBlank { "DRAFT" }
    }

    return StreamingDraftInfo(
        title = title,
        kindLabel = kindLabel,
        progressPercent = pct,
        category = classified.category,
        lifecycleState = lifecycle
    )
}

/**
 * Editorial 4:3 live-creation card shown while AIO builds an artifact:
 * animated category artwork, top-down progress reveal with glowing scanline,
 * twinkling 4-point sparkles, celebratory burst on finish, and Extended Visuals fluid accent aura.
 */
@Composable
fun DotMatrixDraftCard(
    progressPercent: Int,
    draftTitle: String = "Making your creation",
    kindLabel: String = "DRAFT",
    isFinalizing: Boolean = false,
    isVerifying: Boolean = false,
    modifier: Modifier = Modifier,
    categoryHint: ArtifactCategory? = null,
    lifecycleHint: ThumbnailLifecycleState? = null
) {
    val tokens = LocalAioVisualTokens.current
    val extendedVisuals = LocalExtendedVisuals.current
    val resolvedCategory = remember(categoryHint, kindLabel, draftTitle) {
        categoryHint ?: ArtifactClassifier.classify(title = draftTitle, rawKind = kindLabel).category
    }
    val resolvedState = remember(lifecycleHint, isVerifying, isFinalizing, resolvedCategory, progressPercent) {
        when {
            lifecycleHint != null -> lifecycleHint
            isVerifying -> ThumbnailLifecycleState.REGENERATING
            isFinalizing -> ThumbnailLifecycleState.FINAL
            resolvedCategory == ArtifactCategory.GENERAL_AIO && progressPercent < 25 -> ThumbnailLifecycleState.GENERAL
            resolvedCategory == ArtifactCategory.GENERAL_AIO -> ThumbnailLifecycleState.CLASSIFYING
            progressPercent < 40 -> ThumbnailLifecycleState.CATEGORY_ASSIGNED
            else -> ThumbnailLifecycleState.PROVISIONAL
        }
    }

    val spec = remember(resolvedCategory, resolvedState) {
        ThumbnailRegistry.specFor(resolvedCategory, resolvedState)
    }

    val targetReveal = when {
        isFinalizing -> 1f
        isVerifying -> 0.94f
        else -> (progressPercent.coerceIn(4, 98) / 100f)
    }
    val revealFraction by animateFloatAsState(
        targetValue = targetReveal,
        animationSpec = tween(durationMillis = 360, easing = LinearEasing),
        label = "draft_top_down_reveal"
    )

    val shape = RoundedCornerShape(22.dp)
    val borderStrokeColor = if (tokens.isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    }

    val pctDisplay = if (isFinalizing) 100 else progressPercent.coerceIn(1, 99)
    val statusReadout = "$pctDisplay%"
    val headline = draftTitle.trim().takeIf {
        it.isNotBlank() &&
            !it.equals("Making your creation", ignoreCase = true) &&
            !it.startsWith("Drafting ", ignoreCase = true)
    }

    Surface(
        color = if (tokens.isDark) Color(0xFF0B0E17) else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = shape,
        border = BorderStroke(1.dp, borderStrokeColor),
        shadowElevation = if (tokens.isDark) 10.dp else 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .aioFluidCardAura(
                cornerRadius = 22.dp,
                accentOverride = spec.accent,
                secondaryOverride = spec.secondary,
                activePulse = true,
                enabled = extendedVisuals,
                highlightLowerEdge = true
            )
            .testTag("creation_draft_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val coverShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(coverShape)
                    .background(if (tokens.isDark) Color(0xFF070910) else Color(0xFF0E1424))
                    .subtleCardShine(
                        seedKey = "$draftTitle-$kindLabel",
                        shineBurstKey = if (isFinalizing) 1 else 0
                    )
            ) {
                ThumbnailRenderer(
                    category = resolvedCategory,
                    lifecycleState = resolvedState,
                    seedKey = draftTitle,
                    formatTag = kindLabel,
                    animated = true,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-down materialization curtain + glowing horizontal scanline + 2.dp flush bottom track
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 2f || h <= 2f) return@Canvas

                    val revealY = (h * revealFraction).coerceIn(0f, h)
                    if (revealFraction < 0.995f) {
                        // Unrevealed lower canvas veil with subtle hairline drafting slats
                        drawRect(
                            color = if (tokens.isDark) Color(0xD407090F) else Color(0xCC0D1322),
                            topLeft = Offset(0f, revealY),
                            size = Size(w, h - revealY)
                        )
                        val pitch = 11.dp.toPx()
                        var yLine = ((revealY / pitch).toInt() + 1) * pitch
                        while (yLine < h) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.045f),
                                start = Offset(0f, yLine),
                                end = Offset(w, yLine),
                                strokeWidth = 1f
                            )
                            yLine += pitch
                        }

                        // Soft scanline bloom at the live reveal edge
                        val bandHalf = 10.dp.toPx()
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    spec.accent.copy(alpha = 0.26f),
                                    Color.White.copy(alpha = 0.48f),
                                    spec.accent.copy(alpha = 0.18f),
                                    Color.Transparent
                                ),
                                startY = (revealY - bandHalf).coerceAtLeast(0f),
                                endY = (revealY + bandHalf).coerceAtMost(h)
                            ),
                            topLeft = Offset(0f, (revealY - bandHalf).coerceAtLeast(0f)),
                            size = Size(w, bandHalf * 2f)
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.78f),
                            start = Offset(0f, revealY),
                            end = Offset(w, revealY),
                            strokeWidth = 1.2.dp.toPx()
                        )
                    }

                    // Flush 2.dp bottom progress edge track (exact gallery parity)
                    val trackH = 2.dp.toPx()
                    drawRect(
                        color = Color.White.copy(alpha = 0.10f),
                        topLeft = Offset(0f, h - trackH),
                        size = Size(w, trackH)
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(listOf(spec.accent, spec.secondary)),
                        topLeft = Offset(0f, h - trackH),
                        size = Size(w * revealFraction, trackH)
                    )
                }

                // Editorial 4-point twinkling sparkles while building + celebratory burst when ready
                TwinklingSparkleOverlay(
                    active = !isFinalizing,
                    burstKey = if (isFinalizing) 1 else 0,
                    seedKey = draftTitle.ifBlank { resolvedCategory.name },
                    accent = spec.accent,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = resolvedCategory.label.uppercase(),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusReadout,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.6.sp,
                        color = spec.accent,
                        modifier = Modifier.testTag("creation_draft_progress_pill")
                    )
                }
                if (headline != null) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
