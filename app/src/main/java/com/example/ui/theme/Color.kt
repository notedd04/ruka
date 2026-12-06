package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeProfile(val label: String) {
    COBALT_OBSIDIAN("Cobalt Obsidian"),
    CYBERPUNK_NEON("Neon Cyberpunk"),
    SUNSET_LUXE("Sunset Luxe"),
    MATRIX_AMBER("Matrix Amber"),
    ARCTIC_AURORA("Arctic Aurora");

    val description: String get() = "Optimized dark theme profile for $label"
    val tagline: String get() = "Immersive $label interface"
    val previewPrimary: Color get() = when(this) {
        CYBERPUNK_NEON -> Color(0xFFEC4899)
        SUNSET_LUXE -> Color(0xFFF97316)
        MATRIX_AMBER -> Color(0xFFF59E0B)
        ARCTIC_AURORA -> Color(0xFF06B6D4)
        else -> Color(0xFF3B82F6)
    }
    val previewSecondary: Color get() = when(this) {
        CYBERPUNK_NEON -> Color(0xFF8B5CF6)
        SUNSET_LUXE -> Color(0xFFE11D48)
        MATRIX_AMBER -> Color(0xFF10B981)
        ARCTIC_AURORA -> Color(0xFF3B82F6)
        else -> Color(0xFF6366F1)
    }
    val previewBackdrop: Color get() = when(this) {
        CYBERPUNK_NEON -> Color(0xFF0F051D)
        SUNSET_LUXE -> Color(0xFF1C0A04)
        MATRIX_AMBER -> Color(0xFF0B140B)
        ARCTIC_AURORA -> Color(0xFF041522)
        else -> Color(0xFF111827)
    }
}

enum class ThemePreference { SYSTEM, LIGHT, DARK }

enum class IconCostume(val label: String) {
    NEUMORPHIC_GLASS("Neumorphic Glass"),
    MINIMAL_FLAT("Minimal Flat"),
    CYBER_GLOW("Cyber Glow"),
    OBSIDIAN_CORE("Obsidian Core"),
    GLOWING_PRISM("Glowing Prism"),
    LIQUID_CHROME("Liquid Chrome"),
    STEALTH_MATTE("Stealth Matte");

    val subtitle: String get() = "Custom icon style"
}

enum class LauncherIconCostume(val label: String, val aliasClassName: String) {
    OBSIDIAN_PRISM("Obsidian Prism", "com.example.ObsidianPrismLauncher"),
    CYBER_NEON("Cyber Neon", "com.example.CyberNeonLauncher"),
    SUNSET_GOLD("Sunset Gold", "com.example.SunsetGoldLauncher"),
    STEALTH_TITANIUM("Stealth Titanium", "com.example.StealthTitaniumLauncher");

    val subtitle: String get() = "Home screen app icon theme"
    val bgHex: String get() = "#111214"
    val primaryHex: String get() = "#5865F2"
    val accentHex: String get() = "#00A8FC"
}

@Immutable
data class AioVisualTokens(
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
    val isDark: Boolean
) {
    val codeSurface: Color get() = glassSurfaceElevated
    val codeHeaderSurface: Color get() = glassSurface
    val codeComment: Color get() = Color(0xFF80848E)
    val codeKeyword: Color get() = Color(0xFF38BDF8)
    val codeTag: Color get() = Color(0xFFEC4899)
    val freeBadge: Color get() = Color(0xFF23A55A)
    val paidBadge: Color get() = Color(0xFFF23F43)
}

val LocalAioVisualTokens = compositionLocalOf {
    resolveAioVisualTokens(ThemeProfile.COBALT_OBSIDIAN, isDark = true)
}

val LocalIconCostume = compositionLocalOf { IconCostume.NEUMORPHIC_GLASS }

// Sleek Palette Constants
val DiscordBlurple = Color(0xFF5865F2)
val DiscordBlurplePressed = Color(0xFF4752C4)
val DiscordObsidian = Color(0xFF111214)
val DiscordRail = Color(0xFF17181B)
val DiscordCanvas = Color(0xFF1E1F22)
val DiscordSurface = Color(0xFF26282D)
val DiscordSurfaceElevated = Color(0xFF313338)
val DiscordDivider = Color(0x18FFFFFF)
val DiscordOnline = Color(0xFF23A55A)
val DiscordIdle = Color(0xFFF0B232)
val DiscordDanger = Color(0xFFF23F43)
val DiscordGold = Color(0xFFFEE75C)
val DiscordCyan = Color(0xFF00A8FC)
val DiscordTextPrimary = Color(0xFFF2F3F5)
val DiscordTextSecondary = Color(0xFFB5BAC1)
val DiscordTextMuted = Color(0xFF80848E)

val PaidGuardColor = Color(0xFFF23F43)
val StudioDarkBackground = Color(0xFF0B0F19)

fun resolveColorScheme(profile: ThemeProfile, isDark: Boolean): ColorScheme {
    return if (isDark) {
        darkColorScheme(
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
    } else {
        lightColorScheme(
            primary = DiscordBlurple,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE0E5FF),
            onPrimaryContainer = Color(0xFF1A227E),
            secondary = Color(0xFF0077B6),
            onSecondary = Color.White,
            background = Color(0xFFF8F9FA),
            onBackground = Color(0xFF111214),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF111214),
            surfaceVariant = Color(0xFFEFEFF1),
            onSurfaceVariant = Color(0xFF4F545C),
            outline = Color(0x22000000),
            error = Color(0xFFD32F2F),
            onError = Color.White
        )
    }
}

fun resolveAioVisualTokens(profile: ThemeProfile, isDark: Boolean): AioVisualTokens {
    return when (profile) {
        ThemeProfile.CYBERPUNK_NEON -> AioVisualTokens(
            backdropTop = if (isDark) Color(0xFF0F051D) else Color(0xFFF3E8FF),
            backdropBottom = if (isDark) Color(0xFF030712) else Color(0xFFFAF5FF),
            ambientOrbPrimary = Color(0xFFEC4899),
            ambientOrbSecondary = Color(0xFF8B5CF6),
            glowPrimary = Color(0xFFF43F5E),
            glowSecondary = Color(0xFFA855F7),
            highlightRim = Color(0xFFF72585),
            glassSurface = if (isDark) Color(0xCC181028) else Color(0xEEFFFFFF),
            glassSurfaceElevated = if (isDark) Color(0xEE2A1B3D) else Color(0xFFFFFFFF),
            glassBorderTop = Color(0x66F43F5E),
            glassBorderBottom = Color(0x22FFFFFF),
            neuShadowDark = Color(0x66000000),
            neuHighlightLight = Color(0x22FFFFFF),
            orbCoreInner = Color(0xFFF43F5E),
            orbCoreMid = Color(0xFF9333EA),
            orbCoreOuter = Color(0xFF3B82F6),
            voiceBackdrop = Color(0xFF130826),
            isDark = isDark
        )
        ThemeProfile.SUNSET_LUXE -> AioVisualTokens(
            backdropTop = if (isDark) Color(0xFF1C0A04) else Color(0xFFFFF7ED),
            backdropBottom = if (isDark) Color(0xFF0A0301) else Color(0xFFFFFBEB),
            ambientOrbPrimary = Color(0xFFF97316),
            ambientOrbSecondary = Color(0xFFE11D48),
            glowPrimary = Color(0xFFFB923C),
            glowSecondary = Color(0xFFF43F5E),
            highlightRim = Color(0xFFFFA500),
            glassSurface = if (isDark) Color(0xCC241008) else Color(0xEEFFFFFF),
            glassSurfaceElevated = if (isDark) Color(0xEE3D1C12) else Color(0xFFFFFFFF),
            glassBorderTop = Color(0x66FB923C),
            glassBorderBottom = Color(0x22FFFFFF),
            neuShadowDark = Color(0x66000000),
            neuHighlightLight = Color(0x22FFFFFF),
            orbCoreInner = Color(0xFFFDBA74),
            orbCoreMid = Color(0xFFEA580C),
            orbCoreOuter = Color(0xFF9F1239),
            voiceBackdrop = Color(0xFF1A0A04),
            isDark = isDark
        )
        ThemeProfile.MATRIX_AMBER -> AioVisualTokens(
            backdropTop = if (isDark) Color(0xFF0B140B) else Color(0xFFF0FDF4),
            backdropBottom = if (isDark) Color(0xFF030703) else Color(0xFFDCFCE7),
            ambientOrbPrimary = Color(0xFFF59E0B),
            ambientOrbSecondary = Color(0xFF10B981),
            glowPrimary = Color(0xFFFBBF24),
            glowSecondary = Color(0xFF34D399),
            highlightRim = Color(0xFFD97706),
            glassSurface = if (isDark) Color(0xCC0D1F12) else Color(0xEEFFFFFF),
            glassSurfaceElevated = if (isDark) Color(0xEE163820) else Color(0xFFFFFFFF),
            glassBorderTop = Color(0x66F59E0B),
            glassBorderBottom = Color(0x22FFFFFF),
            neuShadowDark = Color(0x66000000),
            neuHighlightLight = Color(0x22FFFFFF),
            orbCoreInner = Color(0xFFFDE68A),
            orbCoreMid = Color(0xFFD97706),
            orbCoreOuter = Color(0xFF047857),
            voiceBackdrop = Color(0xFF08120A),
            isDark = isDark
        )
        ThemeProfile.ARCTIC_AURORA -> AioVisualTokens(
            backdropTop = if (isDark) Color(0xFF041522) else Color(0xFFECFEFF),
            backdropBottom = if (isDark) Color(0xFF01060C) else Color(0xFFCFFAFE),
            ambientOrbPrimary = Color(0xFF06B6D4),
            ambientOrbSecondary = Color(0xFF3B82F6),
            glowPrimary = Color(0xFF22D3EE),
            glowSecondary = Color(0xFF60A5FA),
            highlightRim = Color(0xFF00E5FF),
            glassSurface = if (isDark) Color(0xCC0A2233) else Color(0xEEFFFFFF),
            glassSurfaceElevated = if (isDark) Color(0xEE123652) else Color(0xFFFFFFFF),
            glassBorderTop = Color(0x6606B6D4),
            glassBorderBottom = Color(0x22FFFFFF),
            neuShadowDark = Color(0x66000000),
            neuHighlightLight = Color(0x22FFFFFF),
            orbCoreInner = Color(0xFFA5F3FC),
            orbCoreMid = Color(0xFF0891B2),
            orbCoreOuter = Color(0xFF1E40AF),
            voiceBackdrop = Color(0xFF03101A),
            isDark = isDark
        )
        else -> AioVisualTokens(
            backdropTop = if (isDark) Color(0xFF111827) else Color(0xFFF1F5F9),
            backdropBottom = if (isDark) Color(0xFF030712) else Color(0xFFE2E8F0),
            ambientOrbPrimary = Color(0xFF3B82F6),
            ambientOrbSecondary = Color(0xFF6366F1),
            glowPrimary = Color(0xFF60A5FA),
            glowSecondary = Color(0xFF818CF8),
            highlightRim = Color(0xFF3B82F6),
            glassSurface = if (isDark) Color(0xCC1E222B) else Color(0xEEFFFFFF),
            glassSurfaceElevated = if (isDark) Color(0xEE2A2F3D) else Color(0xFFFFFFFF),
            glassBorderTop = Color(0x663B82F6),
            glassBorderBottom = Color(0x22FFFFFF),
            neuShadowDark = Color(0x66000000),
            neuHighlightLight = Color(0x22FFFFFF),
            orbCoreInner = Color(0xFF93C5FD),
            orbCoreMid = Color(0xFF2563EB),
            orbCoreOuter = Color(0xFF1E3A8A),
            voiceBackdrop = Color(0xFF0B0F19),
            isDark = isDark
        )
    }
}
