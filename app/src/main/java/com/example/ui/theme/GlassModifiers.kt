package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Applies calm editorial container elevation and subtle hairline framing.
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
            else MaterialTheme.colorScheme.surface,
            shape
        )
        .border(borderWidth, MaterialTheme.colorScheme.outlineVariant, shape)
}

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
