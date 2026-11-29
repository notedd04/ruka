package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val RukaDarkColorScheme = darkColorScheme(
    primary = DiscordBlurple,
    onPrimary = Color.White,
    primaryContainer = DiscordBlurplePressed,
    onPrimaryContainer = Color.White,
    secondary = DiscordCyan,
    onSecondary = Color.White,
    secondaryContainer = DiscordSurfaceElevated,
    onSecondaryContainer = DiscordTextPrimary,
    tertiary = DiscordOnline,
    onTertiary = Color.White,
    background = DiscordCanvas,
    onBackground = DiscordTextPrimary,
    surface = DiscordSurface,
    onSurface = DiscordTextPrimary,
    surfaceVariant = DiscordRail,
    onSurfaceVariant = DiscordTextSecondary,
    surfaceContainerLowest = DiscordObsidian,
    surfaceContainerLow = DiscordRail,
    surfaceContainer = DiscordSurface,
    surfaceContainerHigh = DiscordSurfaceElevated,
    outline = DiscordDivider,
    outlineVariant = DiscordTextMuted,
    error = DiscordDanger,
    onError = Color.White
)

private val RukaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RukaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = RukaDarkColorScheme,
        typography = RukaTypography,
        shapes = RukaShapes,
        content = content
    )
}
