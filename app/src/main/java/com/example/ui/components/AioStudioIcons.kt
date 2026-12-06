package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.IconCostume
import com.example.ui.theme.LauncherIconCostume
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.LocalIconCostume
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class StudioIconKind {
    CHAT,
    HUB,
    ARK,
    RESEARCH,
    LANGUAGE,
    KNOWLEDGE,
    WORKFLOW,
    MODELS,
    CREATIVE,
    WORKSPACES,
    EXTENSIONS,
    SETTINGS,
    VOICE_WAVE,
    OVERLAY_ORB,
    KEY_SHIELD,
    AUDITION_SPEAKER,
    SYNC_CLOUD,
    DEV_FORGE
}

/**
 * Tactile Neumorphic Glassmorphic Icon Badge:
 * Wraps any studio icon, provider emblem, or monogram inside a sculpted 3D glass cushion
 * featuring directional bevel lighting, dual-stop inner refraction, top-left specular arc,
 * and theme-reactive outer glow aligned with the active [IconCostume] and [ThemeProfile].
 */
@Composable
fun NeumorphicGlassIconBadge(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    cornerRadius: Dp = 14.dp,
    highlighted: Boolean = false,
    costume: IconCostume = LocalIconCostume.current,
    studioIconKind: StudioIconKind? = null,
    providerId: String? = null,
    isMonogram: Boolean = false,
    iconSize: Dp = size * 0.52f,
    customContent: (@Composable () -> Unit)? = null
) {
    val tokens = LocalAioVisualTokens.current
    val extended = LocalExtendedVisuals.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface

    val glyphTint = when {
        highlighted && costume != IconCostume.STEALTH_MATTE -> onPrimary
        costume == IconCostume.LIQUID_CHROME -> lerp(onSurface, tokens.highlightRim, 0.25f)
        else -> onSurface
    }
    val glyphAccent = when {
        highlighted -> Color.White
        costume == IconCostume.GLOWING_PRISM -> tokens.glowSecondary
        else -> tokens.highlightRim
    }

    val shape = RoundedCornerShape(cornerRadius)
    val shadowElev = when {
        !extended -> 0.dp
        costume == IconCostume.STEALTH_MATTE -> 3.dp
        highlighted -> 10.dp
        else -> 6.dp
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .shadow(
                elevation = shadowElev,
                shape = shape,
                ambientColor = if (highlighted || costume == IconCostume.GLOWING_PRISM) tokens.glowPrimary else tokens.neuShadowDark,
                spotColor = if (highlighted || costume == IconCostume.GLOWING_PRISM) tokens.glowPrimary else tokens.neuShadowDark
            )
            .clip(shape)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cr = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            val strokePx = 1.15.dp.toPx()

            // 1. Base sculpted body fill by Costume
            val bodyBrush = when {
                highlighted -> Brush.linearGradient(
                    colors = listOf(
                        lerp(primary, Color.White, 0.22f),
                        primary,
                        lerp(tokens.glowSecondary, Color.Black, 0.18f)
                    ),
                    start = Offset.Zero,
                    end = Offset(this.size.width, this.size.height)
                )
                costume == IconCostume.GLOWING_PRISM -> Brush.linearGradient(
                    colors = listOf(
                        tokens.glowPrimary.copy(alpha = 0.28f),
                        tokens.glassSurfaceElevated,
                        tokens.glowSecondary.copy(alpha = 0.22f)
                    ),
                    start = Offset.Zero,
                    end = Offset(this.size.width, this.size.height)
                )
                costume == IconCostume.LIQUID_CHROME -> Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (tokens.isDark) 0.22f else 0.92f),
                        tokens.glassSurfaceElevated,
                        Color(0xFF0F172A).copy(alpha = if (tokens.isDark) 0.65f else 0.14f)
                    ),
                    start = Offset.Zero,
                    end = Offset(this.size.width, this.size.height)
                )
                costume == IconCostume.STEALTH_MATTE -> Brush.linearGradient(
                    colors = listOf(
                        tokens.glassSurfaceElevated,
                        tokens.backdropTop
                    ),
                    start = Offset.Zero,
                    end = Offset(this.size.width, this.size.height)
                )
                else -> Brush.linearGradient(
                    colors = listOf(
                        lerp(tokens.glassSurfaceElevated, Color.White, if (tokens.isDark) 0.08f else 0.25f),
                        tokens.glassSurface,
                        lerp(tokens.glassSurface, Color.Black, if (tokens.isDark) 0.24f else 0.04f)
                    ),
                    start = Offset.Zero,
                    end = Offset(this.size.width, this.size.height)
                )
            }
            drawRoundRect(brush = bodyBrush, cornerRadius = cr)

            // 2. Subtle inner radial glow bloom for glass/prism costumes
            if (extended && (costume == IconCostume.NEUMORPHIC_GLASS || costume == IconCostume.GLOWING_PRISM || highlighted)) {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            (if (highlighted) Color.White else tokens.glowPrimary).copy(
                                alpha = when {
                                    highlighted -> 0.24f
                                    costume == IconCostume.GLOWING_PRISM -> 0.26f
                                    else -> 0.14f
                                }
                            ),
                            Color.Transparent
                        ),
                        center = Offset(this.size.width * 0.28f, this.size.height * 0.24f),
                        radius = this.size.maxDimension * 0.85f
                    ),
                    cornerRadius = cr
                )
            }

            // 3. Upper-left glass refraction sheen slice
            if (extended && costume != IconCostume.STEALTH_MATTE) {
                val w = this.size.width
                val h = this.size.height
                val sheenPath = Path().apply {
                    moveTo(0f, h * 0.56f)
                    quadraticTo(
                        w * 0.34f,
                        h * 0.16f,
                        w * 0.92f,
                        0f
                    )
                    lineTo(0f, 0f)
                    close()
                }
                drawPath(
                    path = sheenPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (costume == IconCostume.LIQUID_CHROME) 0.22f else 0.14f),
                            Color.Transparent
                        )
                    )
                )
            }

            // 4. Sculpted bevel rim (top-left bright specular -> bottom-right shadow edge)
            val rimBrush = Brush.linearGradient(
                colors = when (costume) {
                    IconCostume.GLOWING_PRISM -> listOf(
                        tokens.highlightRim.copy(alpha = 0.82f),
                        tokens.glowPrimary.copy(alpha = 0.45f),
                        tokens.glowSecondary.copy(alpha = 0.55f)
                    )
                    IconCostume.LIQUID_CHROME -> listOf(
                        Color.White.copy(alpha = 0.72f),
                        tokens.highlightRim.copy(alpha = 0.35f),
                        tokens.neuShadowDark
                    )
                    IconCostume.STEALTH_MATTE -> listOf(
                        tokens.glassBorderTop.copy(alpha = 0.35f),
                        tokens.neuShadowDark.copy(alpha = 0.65f)
                    )
                    IconCostume.NEUMORPHIC_GLASS -> listOf(
                        if (highlighted) Color.White.copy(alpha = 0.65f) else tokens.neuHighlightLight,
                        tokens.glassBorderTop.copy(alpha = 0.32f),
                        tokens.neuShadowDark.copy(alpha = 0.65f)
                    )
                },
                start = Offset.Zero,
                end = Offset(this.size.width, this.size.height)
            )
            drawRoundRect(
                brush = rimBrush,
                cornerRadius = cr,
                style = Stroke(width = strokePx)
            )
        }

        when {
            customContent != null -> customContent()
            isMonogram -> AioPrismMonogram(
                tint = glyphTint,
                accent = glyphAccent,
                modifier = Modifier.size(iconSize)
            )
            studioIconKind != null -> AioStudioIcon(
                kind = studioIconKind,
                tint = glyphTint,
                accent = glyphAccent,
                modifier = Modifier.size(iconSize)
            )
            providerId != null -> ProviderEmblemIcon(
                providerId = providerId,
                tint = glyphTint,
                accent = glyphAccent,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Miniature preview badge for the 4 Home-Screen Launcher Icon Costumes.
 */
@Composable
fun LauncherCostumeEmblem(
    costume: LauncherIconCostume,
    modifier: Modifier = Modifier
) {
    val bg = Color(costume.bgHex)
    val primary = Color(costume.primaryHex)
    val accent = Color(costume.accentHex)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cr = CornerRadius(size.minDimension * 0.24f, size.minDimension * 0.24f)

        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.26f), bg),
                center = Offset(w * 0.36f, h * 0.30f),
                radius = size.maxDimension * 0.95f
            ),
            cornerRadius = cr
        )

        // Subtle architectural blueprint grid & guide ring (Ref 2)
        val gridPaintColor = Color.White.copy(alpha = 0.08f)
        for (frac in listOf(0.28f, 0.50f, 0.72f)) {
            drawLine(gridPaintColor, Offset(w * frac, 0f), Offset(w * frac, h), strokeWidth = 0.7.dp.toPx())
            drawLine(gridPaintColor, Offset(0f, h * frac), Offset(w, h * frac), strokeWidth = 0.7.dp.toPx())
        }
        val cx = w / 2f
        val cy = h / 2f
        drawCircle(
            color = accent.copy(alpha = 0.16f),
            radius = size.minDimension * 0.40f,
            center = Offset(cx, cy),
            style = Stroke(width = 0.8.dp.toPx())
        )

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(accent.copy(alpha = 0.65f), primary.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.5f))
            ),
            cornerRadius = cr,
            style = Stroke(width = 1.2.dp.toPx())
        )

        // Pure Geometric Orbital Circle Emblem
        val r = size.minDimension * 0.27f
        val strokeW = (size.minDimension * 0.065f).coerceAtLeast(1.8.dp.toPx())
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val ringColor = if (costume == LauncherIconCostume.OBSIDIAN_PRISM) Color.White else accent

        drawCircle(
            color = ringColor,
            radius = r,
            center = Offset(cx, cy),
            style = stroke
        )
        val arc1 = Path().apply {
            moveTo(cx - 0.55f * r, cy - 0.835f * r)
            cubicTo(
                cx - 0.51f * r, cy + 0.02f * r,
                cx + 0.04f * r, cy + 0.37f * r,
                cx + 0.91f * r, cy + 0.415f * r
            )
        }
        val arc2 = Path().apply {
            moveTo(cx + 0.67f * r, cy - 0.742f * r)
            cubicTo(
                cx - 0.43f * r, cy - 0.49f * r,
                cx - 0.65f * r, cy + 0.16f * r,
                cx - 0.34f * r, cy + 0.940f * r
            )
        }
        drawPath(path = arc1, color = Color.White, style = stroke)
        drawPath(
            path = arc2,
            color = if (costume == LauncherIconCostume.OBSIDIAN_PRISM) Color.White.copy(alpha = 0.92f) else primary,
            style = stroke
        )
    }
}

/**
 * Multi-pass sculptural geometric iconography suite:
 * Every glyph renders a subtle recessed drop-shadow pass, optional prism aura bloom,
 * and directional gradient stroke/fill so icons feel tangible rather than flat wireframe.
 */
@Composable
fun AioStudioIcon(
    kind: StudioIconKind,
    tint: Color,
    modifier: Modifier = Modifier,
    accent: Color = LocalAioVisualTokens.current.highlightRim
) {
    val costume = LocalIconCostume.current
    val tokens = LocalAioVisualTokens.current

    Canvas(modifier = modifier) {
        val d = size.minDimension
        val shadowOffset = (d * 0.048f).coerceAtLeast(0.85.dp.toPx())
        val strokeW = (d * 0.106f).coerceAtLeast(1.75.dp.toPx())
        val thinW = (strokeW * 0.78f).coerceAtLeast(1.25.dp.toPx())

        val shadowColor = Color.Black.copy(alpha = if (tokens.isDark) 0.48f else 0.20f)
        val glowColor = accent.copy(
            alpha = when (costume) {
                IconCostume.GLOWING_PRISM -> 0.42f
                IconCostume.NEUMORPHIC_GLASS -> 0.24f
                IconCostume.LIQUID_CHROME -> 0.18f
                IconCostume.STEALTH_MATTE -> 0.08f
            }
        )

        val primaryBrush = Brush.linearGradient(
            colors = listOf(lerp(tint, Color.White, 0.18f), tint, lerp(tint, accent, 0.28f)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        val accentBrush = Brush.linearGradient(
            colors = listOf(lerp(accent, Color.White, 0.26f), accent, tokens.glowPrimary),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )

        // Pass 1: Tactile depth shadow
        translate(left = shadowOffset * 0.65f, top = shadowOffset) {
            drawStudioGlyph(
                kind = kind,
                primaryBrush = Brush.linearGradient(listOf(shadowColor, shadowColor)),
                accentBrush = Brush.linearGradient(listOf(shadowColor, shadowColor)),
                primaryFlat = shadowColor,
                accentFlat = shadowColor,
                strokeW = strokeW,
                thinW = thinW
            )
        }

        // Pass 2: Soft prism halo
        if (costume == IconCostume.GLOWING_PRISM || costume == IconCostume.NEUMORPHIC_GLASS) {
            drawStudioGlyph(
                kind = kind,
                primaryBrush = Brush.linearGradient(listOf(glowColor, glowColor)),
                accentBrush = Brush.linearGradient(listOf(glowColor, glowColor)),
                primaryFlat = glowColor,
                accentFlat = glowColor,
                strokeW = strokeW * 1.95f,
                thinW = thinW * 1.8f
            )
        }

        // Pass 3: Crisp gradient foreground body
        drawStudioGlyph(
            kind = kind,
            primaryBrush = primaryBrush,
            accentBrush = accentBrush,
            primaryFlat = tint,
            accentFlat = accent,
            strokeW = strokeW,
            thinW = thinW
        )
    }
}

private fun DrawScope.drawStudioGlyph(
    kind: StudioIconKind,
    primaryBrush: Brush,
    accentBrush: Brush,
    primaryFlat: Color,
    accentFlat: Color,
    strokeW: Float,
    thinW: Float
) {
    val w = size.width
    val h = size.height
    val d = size.minDimension
    val cx = w / 2f
    val cy = h / 2f
    val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val thinStroke = Stroke(width = thinW, cap = StrokeCap.Round, join = StrokeJoin.Round)

    when (kind) {
        StudioIconKind.CHAT -> {
            val boxPath = Path().apply {
                moveTo(w * 0.22f, h * 0.20f)
                lineTo(w * 0.78f, h * 0.20f)
                quadraticTo(w * 0.87f, h * 0.20f, w * 0.87f, h * 0.30f)
                lineTo(w * 0.87f, h * 0.63f)
                quadraticTo(w * 0.87f, h * 0.73f, w * 0.78f, h * 0.73f)
                lineTo(w * 0.41f, h * 0.73f)
                lineTo(w * 0.22f, h * 0.88f)
                lineTo(w * 0.23f, h * 0.73f)
                quadraticTo(w * 0.13f, h * 0.73f, w * 0.13f, h * 0.63f)
                lineTo(w * 0.13f, h * 0.30f)
                quadraticTo(w * 0.13f, h * 0.20f, w * 0.22f, h * 0.20f)
                close()
            }
            drawPath(boxPath, brush = Brush.linearGradient(listOf(primaryFlat.copy(alpha = 0.16f), accentFlat.copy(alpha = 0.10f))))
            drawPath(boxPath, brush = primaryBrush, style = stroke)
            drawCircle(brush = accentBrush, radius = d * 0.068f, center = Offset(w * 0.36f, h * 0.465f))
            drawCircle(brush = primaryBrush, radius = d * 0.068f, center = Offset(w * 0.51f, h * 0.465f))
            drawCircle(brush = accentBrush, radius = d * 0.068f, center = Offset(w * 0.66f, h * 0.465f))
        }

        StudioIconKind.HUB -> {
            val cell = d * 0.27f
            val gap = d * 0.10f
            val rad = CornerRadius(d * 0.09f, d * 0.09f)
            val left = cx - cell - gap * 0.5f
            val right = cx + gap * 0.5f
            val top = cy - cell - gap * 0.5f
            val bottom = cy + gap * 0.5f
            drawRoundRect(primaryFlat.copy(alpha = 0.18f), Offset(left, top), Size(cell, cell), rad)
            drawRoundRect(primaryBrush, Offset(left, top), Size(cell, cell), rad, style = stroke)
            drawRoundRect(accentFlat.copy(alpha = 0.22f), Offset(right, top), Size(cell, cell), rad)
            drawRoundRect(accentBrush, Offset(right, top), Size(cell, cell), rad, style = stroke)
            drawRoundRect(primaryBrush, Offset(left, bottom), Size(cell, cell), rad, style = stroke)
            drawCircle(accentBrush, radius = cell * 0.46f, center = Offset(right + cell * 0.5f, bottom + cell * 0.5f))
        }

        StudioIconKind.ARK -> {
            val outer = Path().apply {
                moveTo(cx, h * 0.12f)
                lineTo(w * 0.88f, cy)
                lineTo(cx, h * 0.88f)
                lineTo(w * 0.12f, cy)
                close()
            }
            drawPath(outer, color = accentFlat.copy(alpha = 0.14f))
            drawPath(outer, brush = primaryBrush, style = stroke)
            val play = Path().apply {
                moveTo(w * 0.43f, h * 0.36f)
                lineTo(w * 0.67f, cy)
                lineTo(w * 0.43f, h * 0.64f)
                close()
            }
            drawPath(play, brush = accentBrush)
        }

        StudioIconKind.RESEARCH -> {
            val r = d * 0.30f
            val center = Offset(cx - d * 0.05f, cy - d * 0.05f)
            drawCircle(accentFlat.copy(alpha = 0.14f), radius = r, center = center)
            drawCircle(primaryBrush, radius = r, center = center, style = stroke)
            drawOval(
                brush = accentBrush,
                topLeft = Offset(cx - d * 0.20f, cy - d * 0.35f),
                size = Size(d * 0.30f, d * 0.60f),
                style = thinStroke
            )
            drawLine(
                brush = primaryBrush,
                start = Offset(cx + r * 0.55f, cy + r * 0.55f),
                end = Offset(w * 0.87f, h * 0.87f),
                strokeWidth = strokeW * 1.2f,
                cap = StrokeCap.Round
            )
        }

        StudioIconKind.LANGUAGE -> {
            val leftBrace = Path().apply {
                moveTo(w * 0.33f, h * 0.20f)
                lineTo(w * 0.22f, h * 0.20f)
                quadraticTo(w * 0.15f, h * 0.20f, w * 0.15f, h * 0.30f)
                lineTo(w * 0.15f, h * 0.70f)
                quadraticTo(w * 0.15f, h * 0.80f, w * 0.22f, h * 0.80f)
                lineTo(w * 0.33f, h * 0.80f)
            }
            val rightBrace = Path().apply {
                moveTo(w * 0.67f, h * 0.20f)
                lineTo(w * 0.78f, h * 0.20f)
                quadraticTo(w * 0.85f, h * 0.20f, w * 0.85f, h * 0.30f)
                lineTo(w * 0.85f, h * 0.70f)
                quadraticTo(w * 0.85f, h * 0.80f, w * 0.78f, h * 0.80f)
                lineTo(w * 0.67f, h * 0.80f)
            }
            drawPath(leftBrace, brush = primaryBrush, style = stroke)
            drawPath(rightBrace, brush = primaryBrush, style = stroke)
            val chevron1 = Path().apply {
                moveTo(w * 0.36f, h * 0.36f)
                lineTo(w * 0.50f, cy)
                lineTo(w * 0.36f, h * 0.64f)
            }
            val chevron2 = Path().apply {
                moveTo(w * 0.52f, h * 0.36f)
                lineTo(w * 0.66f, cy)
                lineTo(w * 0.52f, h * 0.64f)
            }
            drawPath(chevron1, brush = accentBrush, style = stroke)
            drawPath(chevron2, brush = primaryBrush, style = thinStroke)
        }

        StudioIconKind.KNOWLEDGE -> {
            val n1 = Offset(cx, h * 0.19f)
            val n2 = Offset(w * 0.21f, h * 0.74f)
            val n3 = Offset(w * 0.79f, h * 0.74f)
            drawLine(primaryBrush, n1, n2, strokeWidth = thinW, cap = StrokeCap.Round)
            drawLine(primaryBrush, n2, n3, strokeWidth = thinW, cap = StrokeCap.Round)
            drawLine(primaryBrush, n3, n1, strokeWidth = thinW, cap = StrokeCap.Round)
            drawLine(accentBrush, Offset(cx, cy + d * 0.04f), n1, strokeWidth = thinW, cap = StrokeCap.Round)
            drawCircle(accentBrush, radius = d * 0.10f, center = n1)
            drawCircle(primaryBrush, radius = d * 0.09f, center = n2)
            drawCircle(primaryBrush, radius = d * 0.09f, center = n3)
            drawCircle(accentBrush, radius = d * 0.085f, center = Offset(cx, cy + d * 0.04f))
        }

        StudioIconKind.WORKFLOW -> {
            val p = Path().apply {
                moveTo(w * 0.21f, h * 0.28f)
                lineTo(w * 0.56f, h * 0.28f)
                cubicTo(w * 0.77f, h * 0.28f, w * 0.23f, h * 0.72f, w * 0.46f, h * 0.72f)
                lineTo(w * 0.79f, h * 0.72f)
            }
            drawPath(p, brush = primaryBrush, style = stroke)
            drawCircle(accentBrush, radius = d * 0.10f, center = Offset(w * 0.21f, h * 0.28f))
            drawCircle(primaryBrush, radius = d * 0.09f, center = Offset(w * 0.56f, h * 0.28f))
            drawCircle(accentBrush, radius = d * 0.10f, center = Offset(w * 0.79f, h * 0.72f))
        }

        StudioIconKind.MODELS -> {
            val bladeH = h * 0.17f
            val r = CornerRadius(d * 0.07f, d * 0.07f)
            drawRoundRect(primaryFlat.copy(alpha = 0.14f), Offset(w * 0.15f, h * 0.19f), Size(w * 0.70f, bladeH), r)
            drawRoundRect(primaryBrush, Offset(w * 0.15f, h * 0.19f), Size(w * 0.70f, bladeH), r, style = stroke)
            drawRoundRect(accentFlat.copy(alpha = 0.16f), Offset(w * 0.15f, h * 0.42f), Size(w * 0.70f, bladeH), r)
            drawRoundRect(accentBrush, Offset(w * 0.15f, h * 0.42f), Size(w * 0.70f, bladeH), r, style = stroke)
            drawRoundRect(primaryBrush, Offset(w * 0.15f, h * 0.65f), Size(w * 0.70f, bladeH), r, style = stroke)
            drawCircle(accentBrush, radius = d * 0.05f, center = Offset(w * 0.73f, h * 0.275f))
            drawCircle(primaryBrush, radius = d * 0.05f, center = Offset(w * 0.73f, h * 0.735f))
        }

        StudioIconKind.CREATIVE -> {
            val cr = CornerRadius(d * 0.13f, d * 0.13f)
            drawRoundRect(accentFlat.copy(alpha = 0.13f), Offset(w * 0.16f, h * 0.18f), Size(w * 0.68f, h * 0.64f), cr)
            drawRoundRect(primaryBrush, Offset(w * 0.16f, h * 0.18f), Size(w * 0.68f, h * 0.64f), cr, style = stroke)
            val wave = Path().apply {
                moveTo(w * 0.22f, h * 0.67f)
                lineTo(w * 0.42f, h * 0.46f)
                lineTo(w * 0.56f, h * 0.61f)
                lineTo(w * 0.76f, h * 0.40f)
            }
            drawPath(wave, brush = accentBrush, style = stroke)
            drawCircle(accentBrush, radius = d * 0.075f, center = Offset(w * 0.34f, h * 0.34f))
        }

        StudioIconKind.WORKSPACES -> {
            val folder = Path().apply {
                moveTo(w * 0.14f, h * 0.27f)
                lineTo(w * 0.42f, h * 0.27f)
                lineTo(w * 0.50f, h * 0.36f)
                lineTo(w * 0.86f, h * 0.36f)
                lineTo(w * 0.86f, h * 0.77f)
                lineTo(w * 0.14f, h * 0.77f)
                close()
            }
            drawPath(folder, color = primaryFlat.copy(alpha = 0.15f))
            drawPath(folder, brush = primaryBrush, style = stroke)
            drawLine(accentBrush, Offset(w * 0.28f, h * 0.56f), Offset(w * 0.72f, h * 0.56f), strokeWidth = strokeW * 0.9f, cap = StrokeCap.Round)
        }

        StudioIconKind.EXTENSIONS -> {
            val r = CornerRadius(d * 0.12f, d * 0.12f)
            drawRoundRect(primaryFlat.copy(alpha = 0.14f), Offset(w * 0.17f, h * 0.24f), Size(w * 0.52f, h * 0.52f), r)
            drawRoundRect(primaryBrush, Offset(w * 0.17f, h * 0.24f), Size(w * 0.52f, h * 0.52f), r, style = stroke)
            drawCircle(accentFlat.copy(alpha = 0.20f), radius = d * 0.13f, center = Offset(w * 0.75f, h * 0.50f))
            drawCircle(accentBrush, radius = d * 0.13f, center = Offset(w * 0.75f, h * 0.50f), style = stroke)
            drawCircle(accentBrush, radius = d * 0.068f, center = Offset(w * 0.43f, h * 0.50f))
        }

        StudioIconKind.SETTINGS -> {
            drawCircle(primaryFlat.copy(alpha = 0.16f), radius = d * 0.16f, center = Offset(cx, cy))
            drawCircle(primaryBrush, radius = d * 0.16f, center = Offset(cx, cy), style = stroke)
            for (k in 0 until 6) {
                val a = (k * PI / 3.0).toFloat()
                drawLine(
                    brush = if (k % 2 == 0) accentBrush else primaryBrush,
                    start = Offset(cx + cos(a) * d * 0.22f, cy + sin(a) * d * 0.22f),
                    end = Offset(cx + cos(a) * d * 0.37f, cy + sin(a) * d * 0.37f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }

        StudioIconKind.VOICE_WAVE -> {
            val heights = listOf(0.24f, 0.52f, 0.78f, 0.52f, 0.24f)
            val xs = listOf(0.20f, 0.35f, 0.50f, 0.65f, 0.80f)
            heights.forEachIndexed { i, frac ->
                val half = h * frac * 0.5f
                drawLine(
                    brush = if (i in 1..3) accentBrush else primaryBrush,
                    start = Offset(w * xs[i], cy - half),
                    end = Offset(w * xs[i], cy + half),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }

        StudioIconKind.OVERLAY_ORB -> {
            drawRoundRect(
                brush = primaryBrush,
                topLeft = Offset(w * 0.14f, h * 0.18f),
                size = Size(w * 0.72f, h * 0.64f),
                cornerRadius = CornerRadius(d * 0.14f, d * 0.14f),
                style = thinStroke
            )
            drawCircle(accentFlat.copy(alpha = 0.24f), radius = d * 0.17f, center = Offset(w * 0.62f, h * 0.56f))
            drawCircle(accentBrush, radius = d * 0.17f, center = Offset(w * 0.62f, h * 0.56f), style = stroke)
            drawCircle(accentBrush, radius = d * 0.07f, center = Offset(w * 0.62f, h * 0.56f))
        }

        StudioIconKind.KEY_SHIELD -> {
            val shield = Path().apply {
                moveTo(cx, h * 0.14f)
                lineTo(w * 0.82f, h * 0.26f)
                lineTo(w * 0.80f, h * 0.54f)
                cubicTo(w * 0.78f, h * 0.73f, cx, h * 0.86f, cx, h * 0.86f)
                cubicTo(cx, h * 0.86f, w * 0.22f, h * 0.73f, w * 0.20f, h * 0.54f)
                lineTo(w * 0.18f, h * 0.26f)
                close()
            }
            drawPath(shield, color = accentFlat.copy(alpha = 0.14f))
            drawPath(shield, brush = primaryBrush, style = stroke)
            drawCircle(accentBrush, radius = d * 0.09f, center = Offset(cx, h * 0.45f), style = thinStroke)
            drawLine(accentBrush, Offset(cx, h * 0.54f), Offset(cx, h * 0.68f), strokeWidth = thinW, cap = StrokeCap.Round)
        }

        StudioIconKind.AUDITION_SPEAKER -> {
            val cone = Path().apply {
                moveTo(w * 0.17f, h * 0.40f)
                lineTo(w * 0.34f, h * 0.40f)
                lineTo(w * 0.53f, h * 0.23f)
                lineTo(w * 0.53f, h * 0.77f)
                lineTo(w * 0.34f, h * 0.60f)
                lineTo(w * 0.17f, h * 0.60f)
                close()
            }
            drawPath(cone, color = primaryFlat.copy(alpha = 0.18f))
            drawPath(cone, brush = primaryBrush, style = stroke)
            drawArc(
                brush = accentBrush,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.49f, h * 0.33f),
                size = Size(w * 0.24f, h * 0.34f),
                style = thinStroke
            )
            drawArc(
                brush = primaryBrush,
                startAngle = -50f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(w * 0.56f, h * 0.21f),
                size = Size(w * 0.30f, h * 0.58f),
                style = thinStroke
            )
        }

        StudioIconKind.SYNC_CLOUD -> {
            drawArc(
                brush = primaryBrush,
                startAngle = -150f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.18f),
                size = Size(w * 0.64f, h * 0.64f),
                style = stroke
            )
            drawArc(
                brush = accentBrush,
                startAngle = 30f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.18f),
                size = Size(w * 0.64f, h * 0.64f),
                style = stroke
            )
            drawCircle(accentBrush, radius = d * 0.09f, center = Offset(cx, cy))
        }

        StudioIconKind.DEV_FORGE -> {
            val leftAngle = Path().apply {
                moveTo(w * 0.36f, h * 0.28f)
                lineTo(w * 0.16f, cy)
                lineTo(w * 0.36f, h * 0.72f)
            }
            val rightAngle = Path().apply {
                moveTo(w * 0.64f, h * 0.28f)
                lineTo(w * 0.84f, cy)
                lineTo(w * 0.64f, h * 0.72f)
            }
            drawPath(leftAngle, brush = primaryBrush, style = stroke)
            drawPath(rightAngle, brush = primaryBrush, style = stroke)
            drawLine(accentBrush, Offset(w * 0.56f, h * 0.22f), Offset(w * 0.44f, h * 0.78f), strokeWidth = strokeW, cap = StrokeCap.Round)
        }
    }
}

/**
 * Distinct sculptural brand emblems per connected intelligence provider.
 */
@Composable
fun ProviderEmblemIcon(
    providerId: String,
    tint: Color,
    modifier: Modifier = Modifier,
    accent: Color = LocalAioVisualTokens.current.highlightRim
) {
    val costume = LocalIconCostume.current
    val tokens = LocalAioVisualTokens.current

    Canvas(modifier = modifier) {
        val d = size.minDimension
        val shadowOffset = (d * 0.048f).coerceAtLeast(0.75.dp.toPx())
        val strokeW = (d * 0.105f).coerceAtLeast(1.6.dp.toPx())
        val shadowColor = Color.Black.copy(alpha = if (tokens.isDark) 0.48f else 0.18f)
        val glowColor = accent.copy(
            alpha = if (costume == IconCostume.GLOWING_PRISM) 0.40f else 0.22f
        )

        val primaryBrush = Brush.linearGradient(
            colors = listOf(lerp(tint, Color.White, 0.18f), tint, lerp(tint, accent, 0.25f)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        val accentBrush = Brush.linearGradient(
            colors = listOf(lerp(accent, Color.White, 0.24f), accent, tokens.glowPrimary),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )

        translate(left = shadowOffset * 0.6f, top = shadowOffset) {
            drawProviderGlyph(
                providerId = providerId,
                primaryBrush = Brush.linearGradient(listOf(shadowColor, shadowColor)),
                accentBrush = Brush.linearGradient(listOf(shadowColor, shadowColor)),
                accentFlat = shadowColor,
                strokeW = strokeW
            )
        }
        if (costume == IconCostume.GLOWING_PRISM || costume == IconCostume.NEUMORPHIC_GLASS) {
            drawProviderGlyph(
                providerId = providerId,
                primaryBrush = Brush.linearGradient(listOf(glowColor, glowColor)),
                accentBrush = Brush.linearGradient(listOf(glowColor, glowColor)),
                accentFlat = glowColor,
                strokeW = strokeW * 1.9f
            )
        }
        drawProviderGlyph(
            providerId = providerId,
            primaryBrush = primaryBrush,
            accentBrush = accentBrush,
            accentFlat = accent,
            strokeW = strokeW
        )
    }
}

private fun DrawScope.drawProviderGlyph(
    providerId: String,
    primaryBrush: Brush,
    accentBrush: Brush,
    accentFlat: Color,
    strokeW: Float
) {
    val w = size.width
    val h = size.height
    val d = size.minDimension
    val cx = w / 2f
    val cy = h / 2f
    val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val normalized = providerId.lowercase()

    when {
        "gemini" in normalized -> {
            val r = d * 0.38f
            val star = Path().apply {
                moveTo(cx, cy - r)
                quadraticTo(cx, cy, cx + r, cy)
                quadraticTo(cx, cy, cx, cy + r)
                quadraticTo(cx, cy, cx - r, cy)
                quadraticTo(cx, cy, cx, cy - r)
                close()
            }
            drawPath(star, color = accentFlat.copy(alpha = 0.22f))
            drawPath(star, brush = accentBrush, style = stroke)
            drawCircle(primaryBrush, radius = d * 0.085f, center = Offset(cx, cy))
        }

        "pollinations" in normalized -> {
            // Radiant geometric bloom with 4 volumetric petals + luminous core
            for (k in 0 until 4) {
                val angle = (k * PI / 2.0 + PI / 4.0).toFloat()
                val px = cx + cos(angle) * d * 0.19f
                val py = cy + sin(angle) * d * 0.19f
                drawCircle(accentFlat.copy(alpha = 0.18f), radius = d * 0.15f, center = Offset(px, py))
                drawCircle(
                    brush = if (k % 2 == 0) accentBrush else primaryBrush,
                    radius = d * 0.15f,
                    center = Offset(px, py),
                    style = stroke
                )
            }
            drawCircle(accentBrush, radius = d * 0.105f, center = Offset(cx, cy))
        }

        "puter" in normalized -> {
            val hex = Path().apply {
                for (k in 0 until 6) {
                    val a = (-PI / 2.0 + k * PI / 3.0).toFloat()
                    val px = cx + cos(a) * d * 0.37f
                    val py = cy + sin(a) * d * 0.37f
                    if (k == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(hex, color = accentFlat.copy(alpha = 0.14f))
            drawPath(hex, brush = primaryBrush, style = stroke)
            drawCircle(accentBrush, radius = d * 0.14f, center = Offset(cx, cy), style = stroke)
        }

        "deepseek" in normalized -> {
            drawCircle(accentFlat.copy(alpha = 0.13f), radius = d * 0.36f, center = Offset(cx, cy))
            drawCircle(primaryBrush, radius = d * 0.36f, center = Offset(cx, cy), style = stroke)
            val fin = Path().apply {
                moveTo(w * 0.25f, cy + d * 0.05f)
                quadraticTo(cx, h * 0.22f, w * 0.76f, cy - d * 0.04f)
                quadraticTo(cx, h * 0.64f, w * 0.25f, cy + d * 0.05f)
                close()
            }
            drawPath(fin, brush = accentBrush, style = stroke)
        }

        "anthropic" in normalized || "claude" in normalized -> {
            drawLine(primaryBrush, Offset(cx, h * 0.18f), Offset(w * 0.22f, h * 0.82f), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawLine(primaryBrush, Offset(cx, h * 0.18f), Offset(w * 0.78f, h * 0.82f), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawLine(accentBrush, Offset(w * 0.33f, h * 0.60f), Offset(w * 0.67f, h * 0.60f), strokeWidth = strokeW, cap = StrokeCap.Round)
        }

        "openai" in normalized -> {
            drawCircle(primaryBrush, radius = d * 0.20f, center = Offset(cx, cy), style = stroke)
            for (k in 0 until 6) {
                val a = (k * PI / 3.0).toFloat()
                drawCircle(
                    brush = if (k % 2 == 0) accentBrush else primaryBrush,
                    radius = d * 0.11f,
                    center = Offset(cx + cos(a) * d * 0.26f, cy + sin(a) * d * 0.26f),
                    style = stroke
                )
            }
        }

        "openrouter" in normalized -> {
            val p1 = Path().apply {
                moveTo(w * 0.18f, h * 0.32f)
                lineTo(w * 0.46f, h * 0.32f)
                lineTo(w * 0.78f, h * 0.68f)
            }
            val p2 = Path().apply {
                moveTo(w * 0.18f, h * 0.68f)
                lineTo(w * 0.46f, h * 0.68f)
                lineTo(w * 0.78f, h * 0.32f)
            }
            drawPath(p1, brush = primaryBrush, style = stroke)
            drawPath(p2, brush = accentBrush, style = stroke)
            drawCircle(accentBrush, radius = d * 0.085f, center = Offset(w * 0.80f, h * 0.32f))
            drawCircle(primaryBrush, radius = d * 0.085f, center = Offset(w * 0.80f, h * 0.68f))
        }

        "xai" in normalized || "grok" in normalized -> {
            drawLine(primaryBrush, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawLine(accentBrush, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawCircle(accentBrush, radius = d * 0.39f, center = Offset(cx, cy), style = stroke)
        }

        "groq" in normalized -> {
            val bolt = Path().apply {
                moveTo(w * 0.56f, h * 0.16f)
                lineTo(w * 0.26f, h * 0.54f)
                lineTo(w * 0.50f, h * 0.54f)
                lineTo(w * 0.42f, h * 0.84f)
                lineTo(w * 0.74f, h * 0.46f)
                lineTo(w * 0.50f, h * 0.46f)
                close()
            }
            drawPath(bolt, color = accentFlat.copy(alpha = 0.20f))
            drawPath(bolt, brush = accentBrush, style = stroke)
        }

        "cerebras" in normalized -> {
            val cr = CornerRadius(d * 0.10f, d * 0.10f)
            drawRoundRect(accentFlat.copy(alpha = 0.14f), Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.64f), cr)
            drawRoundRect(primaryBrush, Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.64f), cr, style = stroke)
            drawRoundRect(accentBrush, Offset(w * 0.34f, h * 0.34f), Size(w * 0.32f, h * 0.32f), CornerRadius(d * 0.05f, d * 0.05f), style = stroke)
        }

        "cloudflare" in normalized -> {
            drawArc(
                brush = accentBrush,
                startAngle = 160f,
                sweepAngle = 220f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.28f),
                size = Size(w * 0.64f, h * 0.44f),
                style = stroke
            )
            drawLine(primaryBrush, Offset(w * 0.24f, h * 0.68f), Offset(w * 0.78f, h * 0.68f), strokeWidth = strokeW, cap = StrokeCap.Round)
            drawCircle(accentBrush, radius = d * 0.08f, center = Offset(cx, h * 0.50f))
        }

        else -> {
            val cr = CornerRadius(d * 0.16f, d * 0.16f)
            drawRoundRect(accentFlat.copy(alpha = 0.14f), Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.64f), cr)
            drawRoundRect(primaryBrush, Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.64f), cr, style = stroke)
            drawCircle(accentBrush, radius = d * 0.125f, center = Offset(cx, cy))
        }
    }
}
