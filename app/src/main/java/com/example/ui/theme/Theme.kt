package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK
}

enum class ThemeProfile(
    val label: String,
    val tagline: String,
    val description: String,
    val previewPrimary: Color,
    val previewSecondary: Color,
    val previewBackdrop: Color
) {
    STONE_INDIGO(
        label = "Tactical Obsidian",
        tagline = "Precision Edge Default",
        description = "Deep obsidian surfaces, razor 1dp steel hairlines, and electric cyan-steel focus.",
        previewPrimary = Color(0xFF38BDF8),
        previewSecondary = Color(0xFF94A3B8),
        previewBackdrop = Color(0xFF0B0D10)
    ),
    COBALT_OBSIDIAN(
        label = "Cobalt Ops",
        tagline = "Enterprise Slate",
        description = "Obsidian slabs accented with high-contrast cobalt and steel borders.",
        previewPrimary = Color(0xFF38BDF8),
        previewSecondary = Color(0xFF60A5FA),
        previewBackdrop = Color(0xFF0B0D10)
    ),
    CYBERPUNK_NEON(
        label = "Signal Magenta",
        tagline = "High-Contrast Alert",
        description = "Deep carbon workspace with magenta primary signal and mint verification states.",
        previewPrimary = Color(0xFFF43F9E),
        previewSecondary = Color(0xFF10F5B5),
        previewBackdrop = Color(0xFF07050D)
    ),
    SUNSET_LUXE(
        label = "Amber Graphite",
        tagline = "Warm Telemetry",
        description = "Dark graphite surfaces paired with industrial amber and muted rose highlights.",
        previewPrimary = Color(0xFFF59E0B),
        previewSecondary = Color(0xFFFB7185),
        previewBackdrop = Color(0xFF120810)
    ),
    MATRIX_AMBER(
        label = "Phosphor Carbon",
        tagline = "Terminal Console",
        description = "Carbon-black terminal surfaces with phosphor amber focus and emerald status.",
        previewPrimary = Color(0xFFFBBF24),
        previewSecondary = Color(0xFF34D399),
        previewBackdrop = Color(0xFF060806)
    ),
    ARCTIC_AURORA(
        label = "Glacier Slate",
        tagline = "Clean Analytical",
        description = "Cold slate architecture with glacier cyan focus and teal status indicators.",
        previewPrimary = Color(0xFF38BDF8),
        previewSecondary = Color(0xFF2DD4BF),
        previewBackdrop = Color(0xFF061017)
    )
}

enum class IconCostume(
    val label: String,
    val subtitle: String
) {
    NEUMORPHIC_GLASS(
        label = "Tactical Frame",
        subtitle = "Crisp 4dp obsidian bezel with 1dp steel hairline"
    ),
    GLOWING_PRISM(
        label = "Cyber Reticle",
        subtitle = "Sharp accent hairline border with active telemetry highlight"
    ),
    LIQUID_CHROME(
        label = "Edge Steel",
        subtitle = "Brushed metallic rim contrast on flat obsidian tile"
    ),
    STEALTH_MATTE(
        label = "Stealth Matte",
        subtitle = "Low-glare carbon housing with minimal border"
    )
}

@Immutable
data class AioVisualTokens(
    val profile: ThemeProfile,
    val isDark: Boolean,
    val backdropTop: Color,
    val backdropBottom: Color,
    val ambientOrbPrimary: Color,
    val ambientOrbSecondary: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val highlightRim: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val neuShadowDark: Color,
    val neuHighlightLight: Color,
    val orbCoreInner: Color,
    val orbCoreMid: Color,
    val orbCoreOuter: Color,
    val voiceBackdrop: Color,
    val codeSurface: Color,
    val codeHeaderSurface: Color,
    val codeKeyword: Color,
    val codeTag: Color,
    val codeComment: Color,
    val freeBadge: Color,
    val paidBadge: Color
)

val LocalAioVisualTokens = compositionLocalOf {
    resolveAioVisualTokens(ThemeProfile.STONE_INDIGO, isDark = true)
}

val LocalIconCostume = compositionLocalOf { IconCostume.NEUMORPHIC_GLASS }

fun resolveAioVisualTokens(profile: ThemeProfile, isDark: Boolean): AioVisualTokens {
    val accentPrimary = when (profile) {
        ThemeProfile.STONE_INDIGO -> if (isDark) StoneDarkAccent else StoneLightAccent
        ThemeProfile.COBALT_OBSIDIAN -> if (isDark) CobaltDarkPrimary else CobaltLightPrimary
        ThemeProfile.CYBERPUNK_NEON -> if (isDark) CyberDarkPrimary else CyberLightPrimary
        ThemeProfile.SUNSET_LUXE -> if (isDark) SunsetDarkPrimary else SunsetLightPrimary
        ThemeProfile.MATRIX_AMBER -> if (isDark) MatrixDarkPrimary else MatrixLightPrimary
        ThemeProfile.ARCTIC_AURORA -> if (isDark) ArcticDarkPrimary else ArcticLightPrimary
    }
    val accentSecondary = when (profile) {
        ThemeProfile.STONE_INDIGO -> if (isDark) StoneDarkMuted else StoneLightMuted
        ThemeProfile.COBALT_OBSIDIAN -> if (isDark) CobaltDarkTertiary else CobaltLightTertiary
        ThemeProfile.CYBERPUNK_NEON -> if (isDark) CyberDarkSecondary else CyberLightSecondary
        ThemeProfile.SUNSET_LUXE -> if (isDark) SunsetDarkSecondary else SunsetLightSecondary
        ThemeProfile.MATRIX_AMBER -> if (isDark) MatrixDarkSecondary else MatrixLightSecondary
        ThemeProfile.ARCTIC_AURORA -> if (isDark) ArcticDarkSecondary else ArcticLightSecondary
    }
    val highlight = if (isDark) accentSecondary else accentPrimary

    return if (isDark) {
        AioVisualTokens(
            profile = profile,
            isDark = true,
            backdropTop = SlateDarkCanvas,
            backdropBottom = SlateDarkCanvas,
            ambientOrbPrimary = accentPrimary,
            ambientOrbSecondary = accentSecondary,
            glowPrimary = accentPrimary,
            glowSecondary = accentSecondary,
            highlightRim = highlight,
            glassSurface = SlateDarkSurface,
            glassSurfaceElevated = SlateDarkSurfaceElevated,
            glassBorderTop = SlateDarkDivider,
            glassBorderBottom = SlateDarkDivider,
            neuShadowDark = Color(0xFF010409).copy(alpha = 0.72f),
            neuHighlightLight = Color.White.copy(alpha = 0.08f),
            orbCoreInner = Color(0xFFE6EDF3),
            orbCoreMid = accentPrimary,
            orbCoreOuter = SlateDarkCanvas,
            voiceBackdrop = SlateDarkCanvas,
            codeSurface = SlateDarkCanvas,
            codeHeaderSurface = SlateDarkSurface,
            codeKeyword = accentPrimary,
            codeTag = accentSecondary,
            codeComment = SlateDarkOnSurfaceVariant,
            freeBadge = accentPrimary,
            paidBadge = SlateDarkOnSurfaceVariant
        )
    } else {
        AioVisualTokens(
            profile = profile,
            isDark = false,
            backdropTop = SlateLightCanvas,
            backdropBottom = SlateLightCanvas,
            ambientOrbPrimary = accentPrimary,
            ambientOrbSecondary = accentSecondary,
            glowPrimary = accentPrimary,
            glowSecondary = accentSecondary,
            highlightRim = accentPrimary,
            glassSurface = SlateLightSurface,
            glassSurfaceElevated = SlateLightSurfaceLow,
            glassBorderTop = SlateLightDivider,
            glassBorderBottom = SlateLightOutline,
            neuShadowDark = Color(0xFF94A3B8).copy(alpha = 0.20f),
            neuHighlightLight = Color.White.copy(alpha = 0.90f),
            orbCoreInner = Color(0xFFE2E8F0),
            orbCoreMid = accentPrimary,
            orbCoreOuter = SlateLightOnSurface,
            voiceBackdrop = StoneLightCanvas,
            codeSurface = StoneLightSurfaceLow,
            codeHeaderSurface = StoneLightSurfaceHigh,
            codeKeyword = accentPrimary,
            codeTag = StoneLightInk,
            codeComment = StoneLightMuted,
            freeBadge = accentPrimary,
            paidBadge = StoneLightMuted
        )
    }
}

fun resolveColorScheme(profile: ThemeProfile, isDark: Boolean): ColorScheme = when (profile) {
    ThemeProfile.STONE_INDIGO -> if (isDark) {
        darkColorScheme(
            primary = StoneDarkAccent,
            onPrimary = StoneDarkCanvas,
            primaryContainer = StoneDarkAccentSoft,
            onPrimaryContainer = StoneDarkInk,
            secondary = StoneDarkMuted,
            onSecondary = StoneDarkCanvas,
            secondaryContainer = StoneDarkSurfaceHigh,
            onSecondaryContainer = StoneDarkInk,
            tertiary = StoneDarkAccent,
            tertiaryContainer = StoneDarkAccentSoft,
            onTertiaryContainer = StoneDarkInk,
            background = StoneDarkCanvas,
            onBackground = StoneDarkInk,
            surface = StoneDarkSurface,
            onSurface = StoneDarkInk,
            surfaceVariant = StoneDarkSurfaceLow,
            onSurfaceVariant = StoneDarkMuted,
            surfaceContainerLowest = StoneDarkCanvas,
            surfaceContainerLow = StoneDarkSurfaceLow,
            surfaceContainer = StoneDarkSurface,
            surfaceContainerHigh = StoneDarkSurfaceHigh,
            outline = StoneDarkOutline,
            outlineVariant = StoneDarkHairline,
            error = StoneDarkDanger
        )
    } else {
        lightColorScheme(
            primary = StoneLightAccent,
            onPrimary = StoneLightSurface,
            primaryContainer = StoneLightAccentSoft,
            onPrimaryContainer = StoneLightAccent,
            secondary = StoneLightMuted,
            onSecondary = StoneLightSurface,
            secondaryContainer = StoneLightSurfaceLow,
            onSecondaryContainer = StoneLightInk,
            tertiary = StoneLightAccent,
            tertiaryContainer = StoneLightAccentSoft,
            onTertiaryContainer = StoneLightAccent,
            background = StoneLightCanvas,
            onBackground = StoneLightInk,
            surface = StoneLightSurface,
            onSurface = StoneLightInk,
            surfaceVariant = StoneLightSurfaceLow,
            onSurfaceVariant = StoneLightMuted,
            surfaceContainerLowest = StoneLightSurface,
            surfaceContainerLow = StoneLightSurfaceLow,
            surfaceContainer = StoneLightSurface,
            surfaceContainerHigh = StoneLightSurfaceHigh,
            outline = StoneLightOutline,
            outlineVariant = StoneLightHairline,
            error = StoneLightDanger
        )
    }

    ThemeProfile.COBALT_OBSIDIAN -> if (isDark) {
        darkColorScheme(
            primary = CobaltDarkPrimary,
            onPrimary = CobaltDarkOnPrimary,
            primaryContainer = CobaltDarkPrimaryContainer,
            onPrimaryContainer = CobaltDarkOnPrimaryContainer,
            secondary = CobaltDarkSecondary,
            onSecondary = CobaltDarkOnSecondary,
            secondaryContainer = CobaltDarkSecondaryContainer,
            onSecondaryContainer = CobaltDarkOnSecondaryContainer,
            tertiary = CobaltDarkTertiary,
            tertiaryContainer = CobaltDarkTertiaryContainer,
            onTertiaryContainer = CobaltDarkOnTertiaryContainer,
            background = CobaltDarkBackground,
            onBackground = CobaltDarkOnSurface,
            surface = CobaltDarkSurface,
            onSurface = CobaltDarkOnSurface,
            surfaceVariant = CobaltDarkSurfaceLow,
            onSurfaceVariant = CobaltDarkOnSurfaceVariant,
            surfaceContainerLowest = CobaltDarkBackground,
            surfaceContainerLow = CobaltDarkSurfaceLow,
            surfaceContainer = CobaltDarkSurface,
            surfaceContainerHigh = CobaltDarkSurfaceHigh,
            outline = CobaltDarkOutline,
            outlineVariant = CobaltDarkOutlineVariant,
            error = CobaltDarkError
        )
    } else {
        lightColorScheme(
            primary = CobaltLightPrimary,
            onPrimary = CobaltLightOnPrimary,
            primaryContainer = CobaltLightPrimaryContainer,
            onPrimaryContainer = CobaltLightOnPrimaryContainer,
            secondary = CobaltLightSecondary,
            onSecondary = CobaltLightOnSecondary,
            secondaryContainer = CobaltLightSecondaryContainer,
            onSecondaryContainer = CobaltLightOnSecondaryContainer,
            tertiary = CobaltLightTertiary,
            tertiaryContainer = CobaltLightTertiaryContainer,
            onTertiaryContainer = CobaltLightOnTertiaryContainer,
            background = CobaltLightBackground,
            onBackground = CobaltLightOnSurface,
            surface = CobaltLightSurface,
            onSurface = CobaltLightOnSurface,
            surfaceVariant = CobaltLightSurfaceLow,
            onSurfaceVariant = CobaltLightOnSurfaceVariant,
            surfaceContainerLowest = CobaltLightSurface,
            surfaceContainerLow = CobaltLightSurfaceLow,
            surfaceContainer = CobaltLightSurface,
            surfaceContainerHigh = CobaltLightSurfaceHigh,
            outline = CobaltLightOutline,
            outlineVariant = CobaltLightOutlineVariant,
            error = CobaltLightError
        )
    }

    ThemeProfile.CYBERPUNK_NEON -> if (isDark) {
        darkColorScheme(
            primary = CyberDarkPrimary,
            onPrimary = CyberDarkOnPrimary,
            primaryContainer = CyberDarkPrimaryContainer,
            onPrimaryContainer = CyberDarkOnPrimaryContainer,
            secondary = CyberDarkSecondary,
            onSecondary = CyberDarkOnSecondary,
            secondaryContainer = CyberDarkSecondaryContainer,
            onSecondaryContainer = CyberDarkOnSecondaryContainer,
            tertiary = CyberDarkTertiary,
            tertiaryContainer = CyberDarkTertiaryContainer,
            onTertiaryContainer = CyberDarkOnTertiaryContainer,
            background = CyberDarkBackground,
            onBackground = CyberDarkOnSurface,
            surface = CyberDarkSurface,
            onSurface = CyberDarkOnSurface,
            surfaceVariant = CyberDarkSurfaceLow,
            onSurfaceVariant = CyberDarkOnSurfaceVariant,
            surfaceContainerLowest = CyberDarkBackground,
            surfaceContainerLow = CyberDarkSurfaceLow,
            surfaceContainer = CyberDarkSurface,
            surfaceContainerHigh = CyberDarkSurfaceHigh,
            outline = CyberDarkOutline,
            outlineVariant = CyberDarkOutlineVariant,
            error = CyberDarkError
        )
    } else {
        lightColorScheme(
            primary = CyberLightPrimary,
            onPrimary = CyberLightOnPrimary,
            primaryContainer = CyberLightPrimaryContainer,
            onPrimaryContainer = CyberLightOnPrimaryContainer,
            secondary = CyberLightSecondary,
            onSecondary = CyberLightOnSecondary,
            secondaryContainer = CyberLightSecondaryContainer,
            onSecondaryContainer = CyberLightOnSecondaryContainer,
            tertiary = CyberLightTertiary,
            tertiaryContainer = CyberLightTertiaryContainer,
            onTertiaryContainer = CyberLightOnTertiaryContainer,
            background = CyberLightBackground,
            onBackground = CyberLightOnSurface,
            surface = CyberLightSurface,
            onSurface = CyberLightOnSurface,
            surfaceVariant = CyberLightSurfaceLow,
            onSurfaceVariant = CyberLightOnSurfaceVariant,
            surfaceContainerLowest = CyberLightSurface,
            surfaceContainerLow = CyberLightSurfaceLow,
            surfaceContainer = CyberLightSurface,
            surfaceContainerHigh = CyberLightSurfaceHigh,
            outline = CyberLightOutline,
            outlineVariant = CyberLightOutlineVariant,
            error = CyberLightError
        )
    }

    ThemeProfile.SUNSET_LUXE -> if (isDark) {
        darkColorScheme(
            primary = SunsetDarkPrimary,
            onPrimary = SunsetDarkOnPrimary,
            primaryContainer = SunsetDarkPrimaryContainer,
            onPrimaryContainer = SunsetDarkOnPrimaryContainer,
            secondary = SunsetDarkSecondary,
            onSecondary = SunsetDarkOnSecondary,
            secondaryContainer = SunsetDarkSecondaryContainer,
            onSecondaryContainer = SunsetDarkOnSecondaryContainer,
            tertiary = SunsetDarkTertiary,
            tertiaryContainer = SunsetDarkTertiaryContainer,
            onTertiaryContainer = SunsetDarkOnTertiaryContainer,
            background = SunsetDarkBackground,
            onBackground = SunsetDarkOnSurface,
            surface = SunsetDarkSurface,
            onSurface = SunsetDarkOnSurface,
            surfaceVariant = SunsetDarkSurfaceLow,
            onSurfaceVariant = SunsetDarkOnSurfaceVariant,
            surfaceContainerLowest = SunsetDarkBackground,
            surfaceContainerLow = SunsetDarkSurfaceLow,
            surfaceContainer = SunsetDarkSurface,
            surfaceContainerHigh = SunsetDarkSurfaceHigh,
            outline = SunsetDarkOutline,
            outlineVariant = SunsetDarkOutlineVariant,
            error = SunsetDarkError
        )
    } else {
        lightColorScheme(
            primary = SunsetLightPrimary,
            onPrimary = SunsetLightOnPrimary,
            primaryContainer = SunsetLightPrimaryContainer,
            onPrimaryContainer = SunsetLightOnPrimaryContainer,
            secondary = SunsetLightSecondary,
            onSecondary = SunsetLightOnSecondary,
            secondaryContainer = SunsetLightSecondaryContainer,
            onSecondaryContainer = SunsetLightOnSecondaryContainer,
            tertiary = SunsetLightTertiary,
            tertiaryContainer = SunsetLightTertiaryContainer,
            onTertiaryContainer = SunsetLightOnTertiaryContainer,
            background = SunsetLightBackground,
            onBackground = SunsetLightOnSurface,
            surface = SunsetLightSurface,
            onSurface = SunsetLightOnSurface,
            surfaceVariant = SunsetLightSurfaceLow,
            onSurfaceVariant = SunsetLightOnSurfaceVariant,
            surfaceContainerLowest = SunsetLightSurface,
            surfaceContainerLow = SunsetLightSurfaceLow,
            surfaceContainer = SunsetLightSurface,
            surfaceContainerHigh = SunsetLightSurfaceHigh,
            outline = SunsetLightOutline,
            outlineVariant = SunsetLightOutlineVariant,
            error = SunsetLightError
        )
    }

    ThemeProfile.MATRIX_AMBER -> if (isDark) {
        darkColorScheme(
            primary = MatrixDarkPrimary,
            onPrimary = MatrixDarkOnPrimary,
            primaryContainer = MatrixDarkPrimaryContainer,
            onPrimaryContainer = MatrixDarkOnPrimaryContainer,
            secondary = MatrixDarkSecondary,
            onSecondary = MatrixDarkOnSecondary,
            secondaryContainer = MatrixDarkSecondaryContainer,
            onSecondaryContainer = MatrixDarkOnSecondaryContainer,
            tertiary = MatrixDarkTertiary,
            tertiaryContainer = MatrixDarkTertiaryContainer,
            onTertiaryContainer = MatrixDarkOnTertiaryContainer,
            background = MatrixDarkBackground,
            onBackground = MatrixDarkOnSurface,
            surface = MatrixDarkSurface,
            onSurface = MatrixDarkOnSurface,
            surfaceVariant = MatrixDarkSurfaceLow,
            onSurfaceVariant = MatrixDarkOnSurfaceVariant,
            surfaceContainerLowest = MatrixDarkBackground,
            surfaceContainerLow = MatrixDarkSurfaceLow,
            surfaceContainer = MatrixDarkSurface,
            surfaceContainerHigh = MatrixDarkSurfaceHigh,
            outline = MatrixDarkOutline,
            outlineVariant = MatrixDarkOutlineVariant,
            error = MatrixDarkError
        )
    } else {
        lightColorScheme(
            primary = MatrixLightPrimary,
            onPrimary = MatrixLightOnPrimary,
            primaryContainer = MatrixLightPrimaryContainer,
            onPrimaryContainer = MatrixLightOnPrimaryContainer,
            secondary = MatrixLightSecondary,
            onSecondary = MatrixLightOnSecondary,
            secondaryContainer = MatrixLightSecondaryContainer,
            onSecondaryContainer = MatrixLightOnSecondaryContainer,
            tertiary = MatrixLightTertiary,
            tertiaryContainer = MatrixLightTertiaryContainer,
            onTertiaryContainer = MatrixLightOnTertiaryContainer,
            background = MatrixLightBackground,
            onBackground = MatrixLightOnSurface,
            surface = MatrixLightSurface,
            onSurface = MatrixLightOnSurface,
            surfaceVariant = MatrixLightSurfaceLow,
            onSurfaceVariant = MatrixLightOnSurfaceVariant,
            surfaceContainerLowest = MatrixLightSurface,
            surfaceContainerLow = MatrixLightSurfaceLow,
            surfaceContainer = MatrixLightSurface,
            surfaceContainerHigh = MatrixLightSurfaceHigh,
            outline = MatrixLightOutline,
            outlineVariant = MatrixLightOutlineVariant,
            error = MatrixLightError
        )
    }

    ThemeProfile.ARCTIC_AURORA -> if (isDark) {
        darkColorScheme(
            primary = ArcticDarkPrimary,
            onPrimary = ArcticDarkOnPrimary,
            primaryContainer = ArcticDarkPrimaryContainer,
            onPrimaryContainer = ArcticDarkOnPrimaryContainer,
            secondary = ArcticDarkSecondary,
            onSecondary = ArcticDarkOnSecondary,
            secondaryContainer = ArcticDarkSecondaryContainer,
            onSecondaryContainer = ArcticDarkOnSecondaryContainer,
            tertiary = ArcticDarkTertiary,
            tertiaryContainer = ArcticDarkTertiaryContainer,
            onTertiaryContainer = ArcticDarkOnTertiaryContainer,
            background = ArcticDarkBackground,
            onBackground = ArcticDarkOnSurface,
            surface = ArcticDarkSurface,
            onSurface = ArcticDarkOnSurface,
            surfaceVariant = ArcticDarkSurfaceLow,
            onSurfaceVariant = ArcticDarkOnSurfaceVariant,
            surfaceContainerLowest = ArcticDarkBackground,
            surfaceContainerLow = ArcticDarkSurfaceLow,
            surfaceContainer = ArcticDarkSurface,
            surfaceContainerHigh = ArcticDarkSurfaceHigh,
            outline = ArcticDarkOutline,
            outlineVariant = ArcticDarkOutlineVariant,
            error = ArcticDarkError
        )
    } else {
        lightColorScheme(
            primary = ArcticLightPrimary,
            onPrimary = ArcticLightOnPrimary,
            primaryContainer = ArcticLightPrimaryContainer,
            onPrimaryContainer = ArcticLightOnPrimaryContainer,
            secondary = ArcticLightSecondary,
            onSecondary = ArcticLightOnSecondary,
            secondaryContainer = ArcticLightSecondaryContainer,
            onSecondaryContainer = ArcticLightOnSecondaryContainer,
            tertiary = ArcticLightTertiary,
            tertiaryContainer = ArcticLightTertiaryContainer,
            onTertiaryContainer = ArcticLightOnTertiaryContainer,
            background = ArcticLightBackground,
            onBackground = ArcticLightOnSurface,
            surface = ArcticLightSurface,
            onSurface = ArcticLightOnSurface,
            surfaceVariant = ArcticLightSurfaceLow,
            onSurfaceVariant = ArcticLightOnSurfaceVariant,
            surfaceContainerLowest = ArcticLightSurface,
            surfaceContainerLow = ArcticLightSurfaceLow,
            surfaceContainer = ArcticLightSurface,
            surfaceContainerHigh = ArcticLightSurfaceHigh,
            outline = ArcticLightOutline,
            outlineVariant = ArcticLightOutlineVariant,
            error = ArcticLightError
        )
    }
}

@Composable
fun AioMobileTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    themeProfile: ThemeProfile = ThemeProfile.STONE_INDIGO,
    iconCostume: IconCostume = IconCostume.NEUMORPHIC_GLASS,
    moreVisualsEnabled: Boolean = true,
    dynamicColor: Boolean = false,
    useGoogleAvatarAccent: Boolean = false,
    avatarAccentPrimaryArgb: Long = 0L,
    avatarAccentSecondaryArgb: Long = 0L,
    customWallpaperPrimaryArgb: Long = 0L,
    customWallpaperSecondaryArgb: Long = 0L,
    renderAmbientBackdrop: Boolean = false,
    content: @Composable () -> Unit
) {
    ThemeProvider(
        themePreference = themePreference,
        themeProfile = themeProfile,
        iconCostume = iconCostume,
        moreVisualsEnabled = moreVisualsEnabled,
        dynamicColor = dynamicColor,
        useGoogleAvatarAccent = useGoogleAvatarAccent,
        avatarAccentPrimaryArgb = avatarAccentPrimaryArgb,
        avatarAccentSecondaryArgb = avatarAccentSecondaryArgb,
        customWallpaperPrimaryArgb = customWallpaperPrimaryArgb,
        customWallpaperSecondaryArgb = customWallpaperSecondaryArgb,
        renderAmbientBackdrop = renderAmbientBackdrop,
        content = content
    )
}

