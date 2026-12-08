package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class StreamingDraftInfo(
    val title: String,
    val kindLabel: String,
    val progressPercent: Int,
    val isFinalizing: Boolean = false,
    val isVerifying: Boolean = false
)

private val TITLE_JSON_REGEX = Regex(""""title"\s*:\s*"([^"]+)"""")
private val KIND_JSON_REGEX = Regex(""""kind"\s*:\s*"([^"]+)"""")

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
    val trimmedHead = partialBody.trimStart().take(320)
    val looksLikeWebOrAio = trimmedHead.contains("<!doctype", ignoreCase = true) ||
        trimmedHead.contains("<html", ignoreCase = true) ||
        trimmedHead.startsWith("@title") ||
        trimmedHead.contains("<svg", ignoreCase = true)
    val isArkOrWeb = cleanLang in setOf("aio-ark", "aio", "ark", "html", "svg", "htm") || looksLikeWebOrAio
    val isSubstantialCode = linesCount >= 3 && cleanLang != "json"
    if (!isArkOrWeb && !isSubstantialCode) return null

    val title = TITLE_JSON_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        .ifBlank { Regex("(?m)^(?:@title|title:)[ \\t]*(.+)$").find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank { Regex("<title>([^<\\n]{1,42})</title>", RegexOption.IGNORE_CASE).find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank {
            when (cleanLang) {
                "aio-ark", "aio" -> "Making your creation"
                "html", "htm" -> "HTML5 App Draft"
                "svg" -> "Vector Graphic"
                else -> "${cleanLang.uppercase().ifBlank { "Code" }} Draft"
            }
        }
    val rawKind = KIND_JSON_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        .ifBlank { Regex("(?m)^(?:@kind|kind:)[ \\t]*(\\S+)").find(partialBody)?.groupValues?.getOrNull(1).orEmpty() }
    val kindLabel = when (rawKind.lowercase()) {
        "game", "arcade", "arcade_game" -> "GAME"
        "story", "novel", "visual_novel" -> "STORY"
        "app", "mini_app", "widget" -> "APP"
        else -> com.example.engine.AioCreationCatalog.resolve(rawKind)?.label?.uppercase() ?: if (cleanLang == "aio-ark" || cleanLang == "aio") "CREATION" else cleanLang.uppercase().ifBlank { "DRAFT" }
    }
    return StreamingDraftInfo(
        title = title,
        kindLabel = kindLabel,
        progressPercent = estimateDraftProgressPercent(partialBody.length)
    )
}

/**
 * Reference-3 inspired Dot-Matrix Draft Card:
 * Displays "Making the first draft" headline above a softly-masked 2D animated dot matrix
 * with diagonal wave pulse modulation and a floating frosted percentage badge (`12%`..`99%`).
 */
@Composable
fun DotMatrixDraftCard(
    progressPercent: Int,
    draftTitle: String = "Making your creation",
    kindLabel: String = "DRAFT",
    isFinalizing: Boolean = false,
    isVerifying: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAioVisualTokens.current
    val infinite = rememberInfiniteTransition(label = "dot_matrix_wave")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dot_matrix_phase"
    )

    val cardBg = if (tokens.isDark) {
        tokens.glassSurface.copy(alpha = 0.72f)
    } else {
        Color(0xFFF7FAFF)
    }
    val cardBorder = if (tokens.isDark) {
        tokens.glowPrimary.copy(alpha = 0.24f)
    } else {
        tokens.glowPrimary.copy(alpha = 0.16f)
    }
    val dotBase = tokens.glowPrimary
    val dotAccent = tokens.highlightRim

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .testTag("dot_matrix_draft_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = buildAnnotatedString {
                    if (isVerifying) {
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)) {
                            append("Verifying ")
                        }
                        withStyle(
                            SpanStyle(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                                fontWeight = FontWeight.Normal
                            )
                        ) {
                            append("& fixing code…")
                        }
                    } else if (isFinalizing) {
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)) {
                            append("Finishing ")
                        }
                        withStyle(
                            SpanStyle(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                                fontWeight = FontWeight.Normal
                            )
                        ) {
                            append("package…")
                        }
                    } else {
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)) {
                            append("Building ")
                        }
                        withStyle(
                            SpanStyle(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.58f),
                                fontWeight = FontWeight.Normal
                            )
                        ) {
                            append("creation")
                        }
                    }
                },
                style = MaterialTheme.typography.titleMedium,
                fontFamily = SpaceGroteskFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (draftTitle.isNotBlank()) {
                Surface(
                    color = tokens.glowPrimary.copy(alpha = if (tokens.isDark) 0.16f else 0.10f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "$kindLabel · ${draftTitle.take(18)}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = tokens.glowPrimary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }

        Surface(
            color = cardBg,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(236.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                ) {
                    val cols = 18
                    val rows = 14
                    val stepX = size.width / (cols - 1).coerceAtLeast(1)
                    val stepY = size.height / (rows - 1).coerceAtLeast(1)
                    val maxR = (min(stepX, stepY) * 0.25f).coerceIn(1.5.dp.toPx(), 4.2.dp.toPx())
                    val minR = maxR * 0.26f

                    for (r in 0 until rows) {
                        val ny = r.toFloat() / (rows - 1).toFloat()
                        val edgeY = (sin(ny * PI)).toFloat().coerceIn(0.18f, 1f)
                        for (c in 0 until cols) {
                            val nx = c.toFloat() / (cols - 1).toFloat()
                            val edgeX = (sin(nx * PI)).toFloat().coerceIn(0.18f, 1f)
                            val edgeMask = (edgeX * 0.45f + edgeY * 0.55f).coerceIn(0.18f, 1f)

                            // Diagonal shimmer wave across the 2D dot matrix (Ref 3)
                            val waveArg = c * 0.40f + r * 0.34f - wavePhase
                            val waveNorm = ((sin(waveArg) + 1f) * 0.5f)
                            val directionalBias = (nx * 0.50f + ny * 0.50f).coerceIn(0.10f, 1f)
                            val radius = minR + (maxR - minR) * (0.28f + 0.72f * waveNorm) * edgeMask
                            val alpha = (0.14f + 0.80f * waveNorm * directionalBias) * edgeMask
                            val dotColor = lerp(dotBase, dotAccent, waveNorm * 0.45f)

                            drawCircle(
                                color = dotColor.copy(alpha = alpha.coerceIn(0.08f, 0.96f)),
                                radius = radius,
                                center = Offset(c * stepX, r * stepY)
                            )
                        }
                    }

                    if (tokens.isDark) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(dotBase.copy(alpha = 0.08f), Color.Transparent),
                                center = Offset(size.width * 0.75f, size.height * 0.75f),
                                radius = size.maxDimension * 0.7f
                            )
                        )
                    }
                }

                // Floating Frosted Percentage Pill (Ref 3 bottom-right corner)
                Surface(
                    color = if (tokens.isDark) Color(0xFF0E1422).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.96f),
                    border = BorderStroke(
                        1.dp,
                        if (tokens.isDark) tokens.glowPrimary.copy(alpha = 0.35f) else Color(0xFFE2E8F0)
                    ),
                    shadowElevation = 4.dp,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                        .testTag("dot_matrix_progress_pill")
                ) {
                    Text(
                        text = if (isFinalizing) "READY" else "${progressPercent.coerceIn(1, 99)}%",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (isFinalizing) 11.sp else 13.sp,
                        color = if (isFinalizing) tokens.highlightRim else if (tokens.isDark) Color.White else Color(0xFF475569),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
