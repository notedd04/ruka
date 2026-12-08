package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.WorkspaceEntity
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.LocalThemeProvider
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.aioGlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val LocalExtendedVisuals = compositionLocalOf { true }

enum class StudioGradientStyle {
    AURORA,
    PRISM,
    OCEAN,
    INDIGO
}

@Composable
fun studioGradientColors(style: StudioGradientStyle): List<Color> {
    val tokens = LocalAioVisualTokens.current
    return when (style) {
        StudioGradientStyle.AURORA -> listOf(tokens.glowSecondary, tokens.glowPrimary)
        StudioGradientStyle.PRISM -> listOf(tokens.glassSurfaceElevated, tokens.glowPrimary)
        StudioGradientStyle.OCEAN -> listOf(tokens.backdropBottom, tokens.glowSecondary)
        StudioGradientStyle.INDIGO -> listOf(tokens.glassSurface, tokens.glowPrimary)
    }
}

@Composable
fun studioGradientBrush(style: StudioGradientStyle): Brush {
    val tokens = LocalAioVisualTokens.current
    return when (style) {
        StudioGradientStyle.AURORA -> Brush.linearGradient(listOf(tokens.glowSecondary, tokens.glowPrimary))
        else -> Brush.linearGradient(listOf(tokens.glassSurfaceElevated, tokens.glassSurface))
    }
}

@Composable
fun AioOrbitalEmblem(
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    accent: Color = LocalAioVisualTokens.current.highlightRim
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.40f
        val strokeW = (size.minDimension * 0.095f).coerceAtLeast(1.5.dp.toPx())
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Subtle inner atmospheric sheen
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(cx - r * 0.25f, cy - r * 0.25f),
                radius = r * 1.15f
            ),
            radius = r,
            center = Offset(cx, cy)
        )

        // Outer orbital ring
        drawCircle(
            color = tint,
            radius = r,
            center = Offset(cx, cy),
            style = stroke
        )

        // Sweeping orbital arc 1 (upper-left to lower-right)
        val arc1 = Path().apply {
            moveTo(cx - 0.55f * r, cy - 0.835f * r)
            cubicTo(
                cx - 0.51f * r, cy + 0.02f * r,
                cx + 0.04f * r, cy + 0.37f * r,
                cx + 0.91f * r, cy + 0.415f * r
            )
        }
        drawPath(path = arc1, color = tint, style = stroke)

        // Intersecting orbital arc 2 (upper-right to lower-left)
        val arc2 = Path().apply {
            moveTo(cx + 0.67f * r, cy - 0.742f * r)
            cubicTo(
                cx - 0.43f * r, cy - 0.49f * r,
                cx - 0.65f * r, cy + 0.16f * r,
                cx - 0.34f * r, cy + 0.940f * r
            )
        }
        drawPath(path = arc2, color = accent.copy(alpha = 0.95f), style = stroke)
    }
}

@Composable
fun AioPrismMonogram(
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    accent: Color = LocalAioVisualTokens.current.highlightRim
) {
    AioOrbitalEmblem(
        modifier = modifier,
        tint = tint,
        accent = accent
    )
}

/**
 * Tier 1 — Hero Focal Deck:
 * Uses active ThemeProfile [LocalAioVisualTokens] for translucent glass backdrop,
 * glowing dual-orb corner aura, specular top edge, and sculpted [NeumorphicGlassIconBadge].
 */
@Composable
fun VibrantStudioHeroBanner(
    title: String,
    subtitle: String,
    badge: String,
    icon: ImageVector = Icons.Outlined.GridView,
    studioIconKind: StudioIconKind? = null,
    style: StudioGradientStyle = StudioGradientStyle.AURORA,
    modifier: Modifier = Modifier,
    leadingBadgeContent: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val extended = LocalExtendedVisuals.current
    val tokens = LocalAioVisualTokens.current
    val isAccentBadge = style == StudioGradientStyle.AURORA
    val accentColor = MaterialTheme.colorScheme.primary
    val surfaceColor = if (extended) tokens.glassSurfaceElevated else MaterialTheme.colorScheme.surfaceContainerLow
    val borderBrush = if (extended) {
        Brush.linearGradient(
            listOf(
                tokens.glassBorderTop,
                accentColor.copy(alpha = 0.42f),
                tokens.glassBorderBottom
            )
        )
    } else {
        SolidColor(MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        color = surfaceColor,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.1.dp, borderBrush),
        modifier = modifier
            .fillMaxWidth()
            .aioGlow(
                enabled = extended,
                cornerRadius = 26.dp,
                glowSpread = 16.dp,
                intensity = 0.28f
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (extended) {
                        Modifier.drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        tokens.glowPrimary.copy(alpha = if (tokens.isDark) 0.26f else 0.16f),
                                        tokens.glowSecondary.copy(alpha = 0.08f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.88f, size.height * 0.14f),
                                    radius = size.maxDimension * 0.72f
                                ),
                                center = Offset(size.width * 0.88f, size.height * 0.14f),
                                radius = size.maxDimension * 0.72f
                            )
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        tokens.neuHighlightLight,
                                        Color.Transparent
                                    )
                                ),
                                start = Offset(22.dp.toPx(), 1.dp.toPx()),
                                end = Offset(size.width - 22.dp.toPx(), 1.dp.toPx()),
                                strokeWidth = 1.1.dp.toPx()
                            )
                        }
                    } else Modifier
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                NeumorphicGlassIconBadge(
                    size = 52.dp,
                    cornerRadius = 17.dp,
                    highlighted = isAccentBadge,
                    studioIconKind = if (leadingBadgeContent == null) studioIconKind else null,
                    customContent = if (leadingBadgeContent != null) {
                        leadingBadgeContent
                    } else if (studioIconKind == null) {
                        {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isAccentBadge) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    } else null
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = badge,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.0.sp,
                        color = if (tokens.isDark) tokens.highlightRim else accentColor
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        fontFamily = SpaceGroteskFamily,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (trailingAction != null) {
                    trailingAction()
                }
            }
        }
    }
}

@Composable
fun KineticIntroOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(320, easing = FastOutSlowInEasing)) +
            scaleOut(targetScale = 1.02f, animationSpec = tween(320)),
        modifier = modifier
    ) {
        val strokeProgress = remember { Animatable(0f) }
        val prismFacetsAlpha = remember { Animatable(0f) }
        val aioLetters = remember { listOf("A", "I", "O") }
        val dropY = remember { List(3) { Animatable(-128f) } }
        val scaleX = remember { List(3) { Animatable(0.70f) } }
        val scaleY = remember { List(3) { Animatable(1.48f) } }
        val letterAlpha = remember { List(3) { Animatable(0f) } }
        val mobileAlpha = remember { Animatable(0f) }
        val mobileSpacing = remember { Animatable(10f) }

        LaunchedEffect(visible) {
            if (!visible) return@LaunchedEffect
            strokeProgress.snapTo(0f)
            prismFacetsAlpha.snapTo(0f)
            mobileAlpha.snapTo(0f)
            mobileSpacing.snapTo(10f)
            for (i in 0..2) {
                dropY[i].snapTo(-128f)
                scaleX[i].snapTo(0.70f)
                scaleY[i].snapTo(1.48f)
                letterAlpha[i].snapTo(0f)
            }

            // Step 1: Precision vector stroke trace of the AIO Prism
            strokeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
            )
            launch {
                prismFacetsAlpha.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
            }

            // Step 2: Staggered falling squash-and-stretch kinetic letters (A -> I -> O)
            for (i in 0..2) {
                launch {
                    delay(i * 95L)
                    launch { letterAlpha[i].animateTo(1f, tween(110)) }
                    dropY[i].animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    )
                    // Impact squash compression
                    launch { scaleX[i].animateTo(1.26f, tween(70, easing = FastOutSlowInEasing)) }
                    scaleY[i].animateTo(0.76f, tween(70, easing = FastOutSlowInEasing))
                    // Elastic recovery bounce to natural proportion
                    launch {
                        scaleX[i].animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                    scaleY[i].animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
            }

            // Step 3: Crisp "MOBILE" subtitle settle + clean auto-exit
            delay(460L)
            launch { mobileAlpha.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
            launch { mobileSpacing.animateTo(4f, tween(340, easing = FastOutSlowInEasing)) }
            delay(950L)
            onDismiss()
        }

        val tokens = LocalAioVisualTokens.current
        val extended = LocalExtendedVisuals.current
        val introBg = if (tokens.isDark) tokens.voiceBackdrop else tokens.backdropTop
        val strokePrimary = if (tokens.isDark) Color(0xFFF1F5F9) else MaterialTheme.colorScheme.onSurface
        val letterColor = if (tokens.isDark) Color(0xFFF8FAFC) else MaterialTheme.colorScheme.onBackground

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(introBg, tokens.backdropBottom))
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .testTag("kinetic_intro_overlay"),
            contentAlignment = Alignment.Center
        ) {
            if (extended) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                tokens.glowPrimary.copy(alpha = 0.22f * prismFacetsAlpha.value.coerceAtLeast(0.25f)),
                                tokens.glowSecondary.copy(alpha = 0.10f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = size.minDimension * 0.56f
                        ),
                        center = center,
                        radius = size.minDimension * 0.56f
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                // Progressive Vector Orbital Circle Stroke-Draw Canvas (Ref 2)
                Canvas(modifier = Modifier.size(88.dp)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = size.minDimension * 0.39f
                    val strokeW = 3.4.dp.toPx()

                    // Outer circle progressive arc
                    drawArc(
                        color = strokePrimary,
                        startAngle = -90f,
                        sweepAngle = 360f * strokeProgress.value,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )

                    val arcAlpha = prismFacetsAlpha.value
                    if (arcAlpha > 0.01f) {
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
                        val traced1 = Path()
                        PathMeasure().apply {
                            setPath(arc1, false)
                            getSegment(0f, length * arcAlpha, traced1, true)
                        }
                        val traced2 = Path()
                        PathMeasure().apply {
                            setPath(arc2, false)
                            getSegment(0f, length * arcAlpha, traced2, true)
                        }
                        drawPath(
                            path = traced1,
                            color = strokePrimary.copy(alpha = 0.95f),
                            style = Stroke(width = strokeW * 0.92f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = traced2,
                            color = tokens.highlightRim.copy(alpha = 0.96f),
                            style = Stroke(width = strokeW * 0.92f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        aioLetters.forEachIndexed { idx, ch ->
                            Text(
                                text = ch,
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 42.sp,
                                color = letterColor,
                                modifier = Modifier.graphicsLayer {
                                    translationY = dropY[idx].value
                                    this.scaleX = scaleX[idx].value
                                    this.scaleY = scaleY[idx].value
                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                    alpha = letterAlpha[idx].value
                                }
                            )
                        }
                    }
                    Text(
                        text = "MOBILE",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = mobileSpacing.value.sp,
                        color = tokens.highlightRim.copy(alpha = mobileAlpha.value)
                    )
                }
            }
        }
    }
}

@Composable
fun AuroraOrbitalHalo(
    size: Dp = 84.dp,
    isActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val extended = LocalExtendedVisuals.current
    val tokens = LocalAioVisualTokens.current
    val infinite = rememberInfiniteTransition(label = "halo_orbit")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 2200 else 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "halo_angle"
    )
    val breathe by infinite.animateFloat(
        initialValue = if (extended) 0.94f else 0.99f,
        targetValue = if (extended) 1.06f else 1.01f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_breathe"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val orbitR = this.size.minDimension * 0.39f * breathe
            if (extended) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tokens.glowPrimary.copy(alpha = if (isActive) 0.34f else 0.20f),
                            tokens.glowSecondary.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = c,
                        radius = this.size.minDimension * 0.50f
                    ),
                    center = c,
                    radius = this.size.minDimension * 0.50f
                )
            }
            drawCircle(
                color = if (extended) primaryColor.copy(alpha = 0.52f) else outlineColor.copy(alpha = 0.55f),
                radius = orbitR,
                center = c,
                style = Stroke(width = 1.25.dp.toPx())
            )
            val dot = Offset(c.x + cos(angle) * orbitR, c.y + sin(angle) * orbitR)
            drawCircle(color = tokens.highlightRim, radius = 3.6.dp.toPx(), center = dot)
        }
        NeumorphicGlassIconBadge(
            size = size * 0.56f,
            cornerRadius = size * 0.28f,
            highlighted = isActive,
            isMonogram = true,
            iconSize = size * 0.29f
        )
    }
}

/**
 * Tier 2/3 — Layered Glass Card Depth:
 * Consumes [LocalAioVisualTokens] so every Theme Profile gives cards frosted surface tint,
 * angled specular rim border, and inner top sheen.
 */
@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val extended = LocalExtendedVisuals.current
    val tokens = LocalAioVisualTokens.current
    val primary = MaterialTheme.colorScheme.primary
    val containerColor = when {
        highlighted && extended -> tokens.glassSurfaceElevated
        highlighted -> MaterialTheme.colorScheme.surface
        extended -> if (tokens.isDark) tokens.glassSurface else tokens.glassSurface
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderBrush: Brush = when {
        highlighted -> Brush.linearGradient(
            listOf(tokens.highlightRim.copy(alpha = 0.88f), primary.copy(alpha = 0.58f))
        )
        extended -> Brush.linearGradient(
            listOf(tokens.glassBorderTop, tokens.glassBorderBottom)
        )
        else -> SolidColor(MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = if (highlighted) 1.15.dp else 0.85.dp,
            brush = borderBrush
        ),
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .aioGlow(
                enabled = extended && highlighted,
                cornerRadius = 20.dp,
                glowSpread = 10.dp,
                intensity = 0.16f
            )
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
    ) {
        Box(
            modifier = if (extended) {
                Modifier.drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                tokens.glowPrimary.copy(alpha = if (highlighted) 0.11f else 0.04f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.15f, size.height * 0.10f),
                            radius = size.maxDimension * 0.65f
                        ),
                        center = Offset(size.width * 0.15f, size.height * 0.10f),
                        radius = size.maxDimension * 0.65f
                    )
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                tokens.neuHighlightLight.copy(alpha = if (highlighted) 0.36f else 0.16f),
                                Color.Transparent
                            )
                        ),
                        start = Offset(18.dp.toPx(), 1.dp.toPx()),
                        end = Offset(size.width - 18.dp.toPx(), 1.dp.toPx()),
                        strokeWidth = 0.8.dp.toPx()
                    )
                }
            } else Modifier
        ) {
            content()
        }
    }
}

@Composable
fun SegmentedPillRow(
    items: List<Pair<String, String>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val extended = LocalExtendedVisuals.current
    Surface(
        color = if (extended) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val isDense = items.size >= 4
            items.forEachIndexed { idx, (tagSuffix, label) ->
                val selected = idx == selectedIndex
                val bgAlpha by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "pill_alpha"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = bgAlpha)
                            else Color.Transparent
                        )
                        .clickable { onSelect(idx) }
                        .testTag("${testTagPrefix}_$tagSuffix"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = if (isDense) 12.sp else 12.5.sp,
                            letterSpacing = 0.sp
                        ),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = if (isDense) 4.dp else 6.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ShimmerWaveLoader(
    label: String,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "shimmer_wave")
    val shift by infinite.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_shift"
    )
    val accent = MaterialTheme.colorScheme.primary

    StudioCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AuroraOrbitalHalo(size = 38.dp, isActive = true)
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Processing request...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val x = size.width * shift
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, accent.copy(alpha = 0.65f), accent, Color.Transparent),
                            startX = x - size.width * 0.35f,
                            endX = x + size.width * 0.35f
                        )
                    )
                }
            }
        }
    }
}

data class StudioSheetEntry(
    val route: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val iconKind: StudioIconKind
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FloatingStudiosSheet(
    currentRoute: String,
    workspaces: List<WorkspaceEntity>,
    activeWorkspaceId: String,
    signedInEmail: String?,
    isVoiceCallActive: Boolean = false,
    syncStatusLabel: String? = null,
    onSelectWorkspace: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onReturnToVoiceCall: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    val studios = remember {
        listOf(
            StudioSheetEntry("creative", "Creative Studio", "Generate images, voice & transcripts", "Everyday Tools", StudioIconKind.CREATIVE),
            StudioSheetEntry("models", "Model Library", "Providers, API keys & live health", "Everyday Tools", StudioIconKind.MODELS),
            StudioSheetEntry("research", "Deep Research", "Grounded web synthesis & citations", "Everyday Tools", StudioIconKind.RESEARCH),
            StudioSheetEntry("workspaces", "Workspaces", "Organize threads & instructions", "Everyday Tools", StudioIconKind.WORKSPACES),
            StudioSheetEntry("dev", "Create", "Build games, apps, decks, sites & more", "Builder & Labs", StudioIconKind.ARK),
            StudioSheetEntry("knowledge", "Knowledge Map", "Interactive graph of saved concepts", "Builder & Labs", StudioIconKind.KNOWLEDGE),
            StudioSheetEntry("workflows", "Workflows", "Multi-step model automation runs", "Builder & Labs", StudioIconKind.WORKFLOW),
            StudioSheetEntry("extensions", "Extensions", "Custom endpoints & monitors", "Preferences", StudioIconKind.EXTENSIONS),
            StudioSheetEntry("settings", "Settings", "Voice, overlay, visuals & keys", "Preferences", StudioIconKind.SETTINGS)
        )
    }
    val filteredStudios = remember(studios, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) studios
        else studios.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.subtitle.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true)
        }
    }

    val tokens = LocalAioVisualTokens.current
    val extendedVisuals = LocalExtendedVisuals.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (tokens.isDark) Color(0xFF040711) else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        SyncSheetSystemBars(isDark = tokens.isDark)
        Box(modifier = Modifier.fillMaxWidth()) {
            if (extendedVisuals) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                tokens.glowPrimary.copy(alpha = if (tokens.isDark) 0.22f else 0.12f),
                                tokens.glowSecondary.copy(alpha = if (tokens.isDark) 0.10f else 0.06f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.82f, size.height * 0.14f),
                            radius = size.maxDimension * 0.62f
                        ),
                        center = Offset(size.width * 0.82f, size.height * 0.14f),
                        radius = size.maxDimension * 0.62f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                tokens.ambientOrbSecondary.copy(alpha = if (tokens.isDark) 0.18f else 0.09f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.18f, size.height * 0.72f),
                            radius = size.maxDimension * 0.56f
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.72f),
                        radius = size.maxDimension * 0.56f
                    )
                }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 34.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
            item {
                VibrantStudioHeroBanner(
                    title = "Explore Studios",
                    subtitle = when {
                        !syncStatusLabel.isNullOrBlank() && signedInEmail != null -> "$syncStatusLabel · $signedInEmail"
                        signedInEmail != null -> "Synced · $signedInEmail"
                        else -> "Ready on this device"
                    },
                    badge = "STUDIO WORKSPACE",
                    studioIconKind = StudioIconKind.HUB,
                    style = StudioGradientStyle.AURORA,
                    leadingBadgeContent = {
                        AioPrismMonogram(
                            tint = MaterialTheme.colorScheme.onPrimary,
                            accent = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    trailingAction = {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, tokens.glassBorderTop),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onDismiss()
                                    onNavigate("settings")
                                }
                                .testTag("sheet_settings_pill")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AioStudioIcon(
                                    kind = StudioIconKind.SETTINGS,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                )
            }

            if (isVoiceCallActive) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .aioGlow(cornerRadius = 999.dp, glowSpread = 10.dp, intensity = 0.25f)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                onDismiss()
                                onReturnToVoiceCall()
                            }
                            .testTag("sheet_active_voice_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AioStudioIcon(
                                kind = StudioIconKind.VOICE_WAVE,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Live Voice Session Active",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tap to return to full-screen call & transcript",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "Return to Voice Call",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Filter studios...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear filter")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("studios_sheet_search_input")
                )
            }

            item {
                val themeController = LocalThemeProvider.current
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ATMOSPHERE & VISUALS",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = if (themeController.moreVisualsEnabled) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (themeController.moreVisualsEnabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    themeController.onSetMoreVisuals(!themeController.moreVisualsEnabled)
                                }
                                .testTag("sheet_more_visuals_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = "Toggle glass and glow",
                                    tint = if (themeController.moreVisualsEnabled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (themeController.moreVisualsEnabled) "Glass & Glow ON" else "Matte Clean",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (themeController.moreVisualsEnabled) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(themeController.availableProfiles, key = { it.name }) { profile ->
                            val selected = profile == themeController.themeProfile
                            Surface(
                                color = if (selected) profile.previewPrimary.copy(alpha = 0.22f)
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(
                                    width = if (selected) 1.4.dp else 1.dp,
                                    color = if (selected) profile.previewPrimary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { themeController.onSetThemeProfile(profile) }
                                    .testTag("sheet_theme_${profile.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(profile.previewPrimary, profile.previewSecondary)
                                                )
                                            )
                                    )
                                    Text(
                                        text = profile.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (workspaces.size > 1) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "WORKSPACE",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(workspaces, key = { it.id }) { ws ->
                                val selected = ws.id == activeWorkspaceId
                                Surface(
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { onSelectWorkspace(ws.id) }
                                        .testTag("sheet_ws_${ws.id}")
                                ) {
                                    Text(
                                        text = ws.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val grouped = filteredStudios.groupBy { it.category }
            if (grouped.isEmpty()) {
                item {
                    Text(
                        text = "No tools match \"$searchQuery\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                grouped.forEach { (category, entries) ->
                    item(key = "cat_$category") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = category.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                letterSpacing = 1.1.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            // Asymmetric volumetric bento layout: wide spotlight card + staggered pairs + pill row
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (entries.size >= 4) {
                                    // Featured full-width floating card
                                    val featured = entries.first()
                                    StudioBentoSpotlightTile(
                                        entry = featured,
                                        isCurrent = currentRoute == featured.route,
                                        onClick = {
                                            onDismiss()
                                            onNavigate(featured.route)
                                        }
                                    )
                                    // Asymmetric 1.18f : 0.92f pair
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        val left = entries[1]
                                        val right = entries[2]
                                        val flip = category == "Builder & Labs"
                                        StudioLauncherTile(
                                            entry = left,
                                            isCurrent = currentRoute == left.route,
                                            onClick = {
                                                onDismiss()
                                                onNavigate(left.route)
                                            },
                                            modifier = Modifier.weight(if (flip) 0.92f else 1.18f)
                                        )
                                        StudioLauncherTile(
                                            entry = right,
                                            isCurrent = currentRoute == right.route,
                                            onClick = {
                                                onDismiss()
                                                onNavigate(right.route)
                                            },
                                            modifier = Modifier.weight(if (flip) 1.18f else 0.92f)
                                        )
                                    }
                                    // Remaining items as floating wide pill deck(s)
                                    entries.drop(3).forEach { entry ->
                                        StudioBentoSpotlightTile(
                                            entry = entry,
                                            isCurrent = currentRoute == entry.route,
                                            compact = true,
                                            onClick = {
                                                onDismiss()
                                                onNavigate(entry.route)
                                            }
                                        )
                                    }
                                } else {
                                    val rows = entries.chunked(2)
                                    rows.forEachIndexed { rowIdx, pair ->
                                        if (pair.size == 1) {
                                            val single = pair.first()
                                            StudioBentoSpotlightTile(
                                                entry = single,
                                                isCurrent = currentRoute == single.route,
                                                compact = true,
                                                onClick = {
                                                    onDismiss()
                                                    onNavigate(single.route)
                                                }
                                            )
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                pair.forEachIndexed { colIdx, entry ->
                                                    val weight = if ((rowIdx + colIdx) % 2 == 0) 1.12f else 0.94f
                                                    StudioLauncherTile(
                                                        entry = entry,
                                                        isCurrent = currentRoute == entry.route,
                                                        onClick = {
                                                            onDismiss()
                                                            onNavigate(entry.route)
                                                        },
                                                        modifier = Modifier.weight(weight)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun StudioBentoSpotlightTile(
    entry: StudioSheetEntry,
    isCurrent: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    val isDark = tokens.isDark
    val primary = MaterialTheme.colorScheme.primary
    val corner = if (compact) 14.dp else 18.dp

    // Industry color tint per route
    val badgeColor = when (entry.route) {
        "dev" -> Color(0xFF2563EB) // Cobalt
        "creative" -> Color(0xFFD97706) // Amber
        "research", "extensions" -> Color(0xFF0D9488) // Teal
        "knowledge", "workspaces" -> Color(0xFF7C3AED) // Violet
        "workflows" -> Color(0xFF059669) // Emerald
        else -> primary
    }

    Surface(
        color = when {
            isCurrent -> primary.copy(alpha = if (isDark) 0.22f else 0.12f)
            isDark -> Color(0xFF0C111D)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(corner),
        border = BorderStroke(
            width = if (isCurrent) 1.5.dp else 1.dp,
            color = if (isCurrent) badgeColor else if (isDark) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(corner))
            .clickable(onClick = onClick)
            .testTag("studio_tile_${entry.route}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (compact) 12.dp.also {} else 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                color = badgeColor.copy(alpha = if (isDark) 0.22f else 0.16f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(if (compact) 38.dp else 44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AioStudioIcon(
                        kind = entry.iconKind,
                        tint = badgeColor,
                        modifier = Modifier.size(if (compact) 19.dp else 22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.title,
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = "Open ${entry.title}",
                tint = if (isCurrent) badgeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun StudioLauncherTile(
    entry: StudioSheetEntry,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAioVisualTokens.current
    val isDark = tokens.isDark
    val primary = MaterialTheme.colorScheme.primary

    val badgeColor = when (entry.route) {
        "dev" -> Color(0xFF2563EB)
        "creative" -> Color(0xFFD97706)
        "research", "extensions" -> Color(0xFF0D9488)
        "knowledge", "workspaces" -> Color(0xFF7C3AED)
        "workflows" -> Color(0xFF059669)
        else -> primary
    }

    Surface(
        color = when {
            isCurrent -> primary.copy(alpha = if (isDark) 0.22f else 0.12f)
            isDark -> Color(0xFF0C111D)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isCurrent) 1.5.dp else 1.dp,
            color = if (isCurrent) badgeColor else if (isDark) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("studio_tile_${entry.route}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = badgeColor.copy(alpha = if (isDark) 0.22f else 0.16f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AioStudioIcon(
                        kind = entry.iconKind,
                        tint = badgeColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
