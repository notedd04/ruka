package com.example.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.components.LocalExtendedVisuals
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Applies translucent frosted-glass surface depth, top specular refraction highlight,
 * and diagonal glass rim border when More Visuals ([LocalExtendedVisuals]) is enabled.
 * Falls back cleanly to standard matte M3 surface tokens when More Visuals is disabled.
 */
fun Modifier.aioGlassSurface(
    shape: Shape = RoundedCornerShape(18.dp),
    elevated: Boolean = false,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp = 18.dp
): Modifier = composed {
    val extended = LocalExtendedVisuals.current
    val tokens = LocalAioVisualTokens.current

    if (!extended) {
        this
            .clip(shape)
            .background(
                if (elevated) MaterialTheme.colorScheme.surfaceContainerHigh
                else MaterialTheme.colorScheme.surfaceContainerLow,
                shape
            )
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    } else {
        val fillColor = if (elevated) tokens.glassSurfaceElevated else tokens.glassSurface
        this
            .clip(shape)
            .background(fillColor, shape)
            .drawBehind {
                val rPx = cornerRadius.toPx()
                // Volumetric top-left radial light well inside smoked glass
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tokens.neuHighlightLight.copy(alpha = if (elevated) 0.18f else 0.12f),
                            tokens.glowPrimary.copy(alpha = if (tokens.isDark) 0.08f else 0.05f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.10f),
                        radius = size.maxDimension * 0.85f
                    ),
                    cornerRadius = CornerRadius(rPx, rPx)
                )
                // Diagonal frosted glass sheen band (works cleanly on Android 7.0–8.1+ Hardware/Software Canvas)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            tokens.neuHighlightLight.copy(alpha = if (tokens.isDark) 0.055f else 0.16f),
                            Color.Transparent
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width * 0.85f, size.height * 0.85f)
                    ),
                    cornerRadius = CornerRadius(rPx, rPx)
                )
                // Soft inner lower depth shadow gradient
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            tokens.neuShadowDark.copy(alpha = if (tokens.isDark) 0.26f else 0.07f)
                        )
                    ),
                    cornerRadius = CornerRadius(rPx, rPx)
                )
                // Top horizontal glass specular rim
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            tokens.neuHighlightLight.copy(alpha = if (elevated) 0.58f else 0.38f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(16.dp.toPx(), 1.dp.toPx()),
                    end = Offset((size.width - 16.dp.toPx()).coerceAtLeast(18.dp.toPx()), 1.dp.toPx()),
                    strokeWidth = 1.15.dp.toPx()
                )
            }
            .border(
                width = borderWidth,
                brush = Brush.linearGradient(
                    listOf(tokens.glassBorderTop, tokens.glassBorderBottom)
                ),
                shape = shape
            )
    }
}

/**
 * Draws a soft luminous ambient aura bloom behind focal surfaces, composer bars,
 * and primary controls ONLY when More Visuals ([LocalExtendedVisuals]) and [enabled] are true.
 */
fun Modifier.aioGlow(
    enabled: Boolean = true,
    cornerRadius: Dp = 18.dp,
    glowSpread: Dp = 12.dp,
    intensity: Float = 0.28f,
    secondaryAccent: Boolean = false
): Modifier = composed {
    val extended = LocalExtendedVisuals.current
    val tokens = LocalAioVisualTokens.current
    val targetAlpha = if (extended && enabled) intensity.coerceIn(0f, 0.7f) else 0f
    val animAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "aio_glow_alpha"
    )

    if (animAlpha <= 0.005f) {
        this
    } else {
        val primaryGlow = if (secondaryAccent) tokens.glowSecondary else tokens.glowPrimary
        val secondaryGlow = if (secondaryAccent) tokens.glowPrimary else tokens.glowSecondary
        this.drawBehind {
            val spread = glowSpread.toPx()
            val rPx = cornerRadius.toPx() + spread * 0.45f
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = animAlpha),
                        secondaryGlow.copy(alpha = animAlpha * 0.65f)
                    ),
                    start = Offset(-spread, -spread),
                    end = Offset(size.width + spread, size.height + spread)
                ),
                topLeft = Offset(-spread * 0.45f, -spread * 0.35f),
                size = Size(size.width + spread * 0.90f, size.height + spread * 0.85f),
                cornerRadius = CornerRadius(rPx, rPx),
                style = Stroke(width = spread * 0.85f)
            )
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = animAlpha * 0.42f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                    radius = (size.maxDimension * 0.75f).coerceAtLeast(1f)
                ),
                topLeft = Offset(-spread * 0.2f, -spread * 0.2f),
                size = Size(size.width + spread * 0.4f, size.height + spread * 0.4f),
                cornerRadius = CornerRadius(rPx, rPx)
            )
        }
    }
}

/**
 * Gives creation cards, live drafting cards, and lower card chrome the fluid accent rim +
 * warm ambient under-glow when Extended Visuals ([LocalExtendedVisuals]) is enabled.
 * Falls back cleanly to a subtle standard hairline stroke when Extended Visuals is off.
 */
fun Modifier.aioFluidCardAura(
    cornerRadius: Dp = 22.dp,
    accentOverride: Color? = null,
    secondaryOverride: Color? = null,
    activePulse: Boolean = false,
    enabled: Boolean = true
): Modifier = composed {
    val extended = LocalExtendedVisuals.current
    val tokens = LocalAioVisualTokens.current
    val cPrimary = accentOverride ?: tokens.glowPrimary
    val cSecondary = secondaryOverride ?: tokens.glowSecondary

    if (!extended || !enabled) {
        val fallbackBorder = if (tokens.isDark) {
            Color.White.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        }
        return@composed this.border(1.dp, fallbackBorder, RoundedCornerShape(cornerRadius))
    }

    val pulseAlpha = if (activePulse) {
        val infinite = rememberInfiniteTransition(label = "fluid_card_aura")
        infinite.animateFloat(
            initialValue = 0.52f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "aura_pulse"
        ).value
    } else {
        0.72f
    }

    this
        .drawBehind {
            val rPx = cornerRadius.toPx()
            val expand = 8.dp.toPx()
            // Fluid lower-edge and corner wash halo underneath card
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        cPrimary.copy(alpha = (if (tokens.isDark) 0.26f else 0.14f) * pulseAlpha),
                        cSecondary.copy(alpha = (if (tokens.isDark) 0.14f else 0.08f) * pulseAlpha),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.94f),
                    radius = (size.maxDimension * 0.86f).coerceAtLeast(1f)
                ),
                topLeft = Offset(-expand, -expand * 0.45f),
                size = Size(size.width + expand * 2f, size.height + expand * 1.9f),
                cornerRadius = CornerRadius(rPx + expand * 0.5f, rPx + expand * 0.5f)
            )
            // Upper-right subtle secondary harmonic glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        cSecondary.copy(alpha = (if (tokens.isDark) 0.18f else 0.10f) * pulseAlpha),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.86f, size.height * 0.12f),
                    radius = (size.minDimension * 0.65f).coerceAtLeast(1f)
                ),
                center = Offset(size.width * 0.86f, size.height * 0.12f),
                radius = (size.minDimension * 0.65f).coerceAtLeast(1f)
            )
        }
        .border(
            width = 1.15.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    cPrimary.copy(alpha = (if (tokens.isDark) 0.55f else 0.36f) * pulseAlpha),
                    tokens.highlightRim.copy(alpha = (if (tokens.isDark) 0.42f else 0.28f) * pulseAlpha),
                    cSecondary.copy(alpha = (if (tokens.isDark) 0.62f else 0.40f) * pulseAlpha)
                ),
                start = Offset.Zero,
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
            ),
            shape = RoundedCornerShape(cornerRadius)
        )
}

/**
 * Full-screen atmospheric backdrop driven by the active [ThemeProfile] and [AioVisualTokens].
 * When [extendedVisuals] ("More Visuals") is true, gently animates dual orbital aurora blooms,
 * subtle diagonal glass veil sheen, and profile depth gradients so switching theme profiles
 * transforms the entire workspace canvas.
 */
@Composable
fun AioAmbientBackdrop(
    extendedVisuals: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalAioVisualTokens.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                if (extendedVisuals) {
                    Brush.verticalGradient(listOf(tokens.backdropTop, tokens.backdropBottom))
                } else {
                    SolidColor(MaterialTheme.colorScheme.background)
                }
            )
    ) {
        if (extendedVisuals) {
            val infinite = rememberInfiniteTransition(label = "ambient_backdrop")
            val drift by infinite.animateFloat(
                initialValue = 0f,
                targetValue = (2f * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 16_000, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "backdrop_drift"
            )
            val pulse by infinite.animateFloat(
                initialValue = 0.88f,
                targetValue = 1.12f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 7_500, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "backdrop_pulse"
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val primaryAlpha = if (tokens.isDark) 0.24f else 0.13f
                val secondaryAlpha = if (tokens.isDark) 0.22f else 0.10f

                val c1 = Offset(
                    x = w * (0.80f + 0.08f * cos(drift)),
                    y = h * (0.14f + 0.05f * sin(drift))
                )
                val r1 = size.minDimension * 0.94f * pulse
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tokens.ambientOrbPrimary.copy(alpha = primaryAlpha),
                            tokens.ambientOrbPrimary.copy(alpha = primaryAlpha * 0.30f),
                            Color.Transparent
                        ),
                        center = c1,
                        radius = r1
                    ),
                    center = c1,
                    radius = r1
                )

                val c2 = Offset(
                    x = w * (0.24f + 0.07f * sin(drift * 0.8f)),
                    y = h * (0.86f + 0.04f * cos(drift * 0.8f))
                )
                val r2 = size.minDimension * 0.92f * (2f - pulse)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tokens.ambientOrbSecondary.copy(alpha = secondaryAlpha),
                            tokens.ambientOrbPrimary.copy(alpha = secondaryAlpha * 0.32f),
                            Color.Transparent
                        ),
                        center = c2,
                        radius = r2
                    ),
                    center = c2,
                    radius = r2
                )

                // Soft diagonal glass light wash when More Visuals is enabled
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            tokens.neuHighlightLight.copy(alpha = if (tokens.isDark) 0.035f else 0.14f),
                            Color.Transparent,
                            tokens.glowSecondary.copy(alpha = if (tokens.isDark) 0.04f else 0.03f)
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                )
            }
        }
        content()
    }
}
