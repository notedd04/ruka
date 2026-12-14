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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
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
    shape: Shape = RoundedCornerShape(12.dp),
    elevated: Boolean = false,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp = 12.dp
): Modifier = composed {
    this
        .clip(shape)
        .background(
            if (elevated) MaterialTheme.colorScheme.surfaceContainerHigh
            else MaterialTheme.colorScheme.surfaceContainerLow,
            shape
        )
        .border(borderWidth, MaterialTheme.colorScheme.outlineVariant, shape)
}

@Suppress("UNUSED_PARAMETER")
fun Modifier.aioGlow(
    enabled: Boolean = true,
    cornerRadius: Dp = 12.dp,
    glowSpread: Dp = 0.dp,
    intensity: Float = 0f,
    secondaryAccent: Boolean = false
): Modifier = this

@Suppress("UNUSED_PARAMETER")
fun Modifier.aioFluidCardAura(
    cornerRadius: Dp = 12.dp,
    accentOverride: Color? = null,
    secondaryOverride: Color? = null,
    activePulse: Boolean = false,
    enabled: Boolean = true,
    highlightLowerEdge: Boolean = false
): Modifier = composed {
    this.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(cornerRadius))
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun AioAmbientBackdrop(
    extendedVisuals: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        content()
    }
}
