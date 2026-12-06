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
    COBALT_OBSIDIAN(
        label = "Cobalt Obsidian",
        tagline = "Electric Sapphire",
        description = "Obsidian glass slabs bathed in electric cobalt and frosted ice speculars.",
        previewPrimary = Color(0xFF5B9BFF),
        previewSecondary = Color(0xFF9EC5FF),
        previewBackdrop = Color(0xFF080B12)
    ),
    CYBERPUNK_NEON(
        label = "Neon Cyberpunk",
        tagline = "Synth Magenta",
        description = "Deep ultraviolet night illuminated by hot neon magenta and cyber mint.",
        previewPrimary = Color(0xFFF43F9E),
        previewSecondary = Color(0xFF10F5B5),
        previewBackdrop = Color(0xFF07050D)
    ),
    SUNSET_LUXE(
        label = "Sunset Luxe",
        tagline = "Molten Velvet",
        description = "Warm velvet plum paired with molten amber gold and coral glass glow.",
        previewPrimary = Color(0xFFF59E0B),
        previewSecondary = Color(0xFFFB7185),
        previewBackdrop = Color(0xFF120810)
    ),
    MATRIX_AMBER(
        label = "Matrix Amber",
        tagline = "Phosphor Core",
        description = "Carbon-black terminal optics with glowing phosphor amber and emerald telemetry.",
        previewPrimary = Color(0xFFFBBF24),
        previewSecondary = Color(0xFF34D399),
        previewBackdrop = Color(0xFF060806)
    ),
    ARCTIC_AURORA(
        label = "Arctic Aurora",
        tagline = "Glacier Prism",
        description = "Polar abyss glasswork with crisp glacier cyan and drifting aurora mint.",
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
        label = "Neumorphic Glass",
        subtitle = "Soft 3D raised lens, specular rim & depth shadow"
    ),
    GLOWING_PRISM(
        label = "Glowing Prism",
        subtitle = "Radiant neon bloom halo with faceted sheen"
    ),
    LIQUID_CHROME(
        label = "Liquid Chrome",
        subtitle = "Brushed metallic bevels & crisp mirror highlight"
    ),
    STEALTH_MATTE(
        label = "Stealth Matte",
        subtitle = "Sculpted dark slate pillow with subtle inner edge"
    )
}

enum class LauncherIconCostume(
    val label: String,
    val subtitle: String,
    val aliasClassName: String,
    val bgHex: Long,
    val primaryHex: Long,
    val accentHex: Long
) {
    OBSIDIAN_PRISM(
        label = "Obsidian Orbital",
        subtitle = "Signature Blueprint Ring",
        aliasClassName = "com.example.ObsidianPrismLauncher",
        bgHex = 0xFF070A11,
        primaryHex = 0xFF3B82F6,
        accentHex = 0xFF9EC5FF
    ),
    CYBER_NEON(
        label = "Cyber Orbital",
        subtitle = "Magenta & Mint Pulse",
        aliasClassName = "com.example.CyberNeonLauncher",
        bgHex = 0xFF0B0617,
        primaryHex = 0xFFF43F9E,
        accentHex = 0xFF10F5B5
    ),
    SUNSET_GOLD(
        label = "Sunset Orbital",
        subtitle = "Amber Velvet Luxe",
        aliasClassName = "com.example.SunsetGoldLauncher",
        bgHex = 0xFF160912,
        primaryHex = 0xFFF59E0B,
        accentHex = 0xFFFB7185
    ),
    STEALTH_TITANIUM(
        label = "Stealth Orbital",
        subtitle = "Titanium & Ice Linework",
        aliasClassName = "com.example.StealthTitaniumLauncher",
        bgHex = 0xFF0B0E14,
        primaryHex = 0xFFCBD5E1,
        accentHex = 0xFF38BDF8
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
    resolveAioVisualTokens(ThemeProfile.COBALT_OBSIDIAN, isDark = true)
}

val LocalIconCostume = compositionLocalOf { IconCostume.NEUMORPHIC_GLASS }

fun resolveAioVisualTokens(profile: ThemeProfile, isDark: Boolean): AioVisualTokens = when (profile) {
    ThemeProfile.COBALT_OBSIDIAN -> if (isDark) {
        AioVisualTokens(
            profile = profile,
            isDark = true,
            backdropTop = Color(0xFF020409),
            backdropBottom = Color(0xFF080F22),
            ambientOrbPrimary = Color(0xFF3B82F6),
            ambientOrbSecondary = Color(0xFF4F46E5),
            glowPrimary = Color(0xFF5B9BFF),
            glowSecondary = Color(0xFF38BDF8),
            highlightRim = Color(0xFFB5D4FF),
            glassSurface = Color(0xFF0E1525).copy(alpha = 0.68f),
            glassSurfaceElevated = Color(0xFF162138).copy(alpha = 0.78f),
            glassBorderTop = Color(0xFFB5D4FF).copy(alpha = 0.42f),
            glassBorderBottom = Color(0xFF2B3B59).copy(alpha = 0.48f),
            neuShadowDark = Color(0xFF010206).copy(alpha = 0.86f),
            neuHighlightLight = Color(0xFFCDE2FF).copy(alpha = 0.30f),
            orbCoreInner = Color(0xFFCAE1FF),
            orbCoreMid = Color(0xFF4F8FF7),
            orbCoreOuter = Color(0xFF040710),
            voiceBackdrop = Color(0xFF020308),
            codeSurface = Color(0xFF070B14),
            codeHeaderSurface = Color(0xFF111929),
            codeKeyword = Color(0xFF7CB2FF),
            codeTag = Color(0xFF38BDF8),
            codeComment = Color(0xFF6B7F9E),
            freeBadge = Color(0xFF5B9BFF),
            paidBadge = Color(0xFF94A3B8)
        )
    } else {
        AioVisualTokens(
            profile = profile,
            isDark = false,
            backdropTop = Color(0xFFF3F7FC),
            backdropBottom = Color(0xFFE6EEF9),
            ambientOrbPrimary = Color(0xFF3B82F6),
            ambientOrbSecondary = Color(0xFF0EA5E9),
            glowPrimary = Color(0xFF2563EB),
            glowSecondary = Color(0xFF0EA5E9),
            highlightRim = Color(0xFF60A5FA),
            glassSurface = Color(0xFFFFFFFF).copy(alpha = 0.82f),
            glassSurfaceElevated = Color(0xFFF7FAFF).copy(alpha = 0.92f),
            glassBorderTop = Color(0xFFFFFFFF).copy(alpha = 0.92f),
            glassBorderBottom = Color(0xFFB5C7E3).copy(alpha = 0.65f),
            neuShadowDark = Color(0xFF9DB1CE).copy(alpha = 0.42f),
            neuHighlightLight = Color(0xFFFFFFFF).copy(alpha = 0.95f),
            orbCoreInner = Color(0xFFBAE6FD),
            orbCoreMid = Color(0xFF2563EB),
            orbCoreOuter = Color(0xFF0F172A),
            voiceBackdrop = Color(0xFF070C17),
            codeSurface = Color(0xFF0D131F),
            codeHeaderSurface = Color(0xFF172133),
            codeKeyword = Color(0xFF7CB2FF),
            codeTag = Color(0xFF38BDF8),
            codeComment = Color(0xFF7C8FA9),
            freeBadge = Color(0xFF2563EB),
            paidBadge = Color(0xFF475569)
        )
    }

    ThemeProfile.CYBERPUNK_NEON -> if (isDark) {
        AioVisualTokens(
            profile = profile,
            isDark = true,
            backdropTop = Color(0xFF06040C),
            backdropBottom = Color(0xFF130921),
            ambientOrbPrimary = Color(0xFFF43F9E),
            ambientOrbSecondary = Color(0xFF10F5B5),
            glowPrimary = Color(0xFFF43F9E),
            glowSecondary = Color(0xFF10F5B5),
            highlightRim = Color(0xFF5CFCE0),
            glassSurface = Color(0xFF160F26).copy(alpha = 0.80f),
            glassSurfaceElevated = Color(0xFF211738).copy(alpha = 0.88f),
            glassBorderTop = Color(0xFFF43F9E).copy(alpha = 0.44f),
            glassBorderBottom = Color(0xFF10F5B5).copy(alpha = 0.30f),
            neuShadowDark = Color(0xFF030107).copy(alpha = 0.84f),
            neuHighlightLight = Color(0xFFFFA3D7).copy(alpha = 0.25f),
            orbCoreInner = Color(0xFFA7FDE4),
            orbCoreMid = Color(0xFFF43F9E),
            orbCoreOuter = Color(0xFF0B0514),
            voiceBackdrop = Color(0xFF06040C),
            codeSurface = Color(0xFF0B0715),
            codeHeaderSurface = Color(0xFF19112A),
            codeKeyword = Color(0xFFF472B6),
            codeTag = Color(0xFF10F5B5),
            codeComment = Color(0xFF8C73AE),
            freeBadge = Color(0xFF10F5B5),
            paidBadge = Color(0xFFB39DD0)
        )
    } else {
        AioVisualTokens(
            profile = profile,
            isDark = false,
            backdropTop = Color(0xFFFAF4FB),
            backdropBottom = Color(0xFFF2E6F7),
            ambientOrbPrimary = Color(0xFFDB2777),
            ambientOrbSecondary = Color(0xFF0D9488),
            glowPrimary = Color(0xFFDB2777),
            glowSecondary = Color(0xFF0D9488),
            highlightRim = Color(0xFF14B8A6),
            glassSurface = Color(0xFFFFFFFF).copy(alpha = 0.84f),
            glassSurfaceElevated = Color(0xFFFCF8FE).copy(alpha = 0.92f),
            glassBorderTop = Color(0xFFFFFFFF).copy(alpha = 0.92f),
            glassBorderBottom = Color(0xFFD7B7E4).copy(alpha = 0.65f),
            neuShadowDark = Color(0xFFC3A3D3).copy(alpha = 0.42f),
            neuHighlightLight = Color(0xFFFFFFFF).copy(alpha = 0.95f),
            orbCoreInner = Color(0xFFA7F3D0),
            orbCoreMid = Color(0xFFDB2777),
            orbCoreOuter = Color(0xFF180A26),
            voiceBackdrop = Color(0xFF090513),
            codeSurface = Color(0xFF120C21),
            codeHeaderSurface = Color(0xFF1F1636),
            codeKeyword = Color(0xFFF472B6),
            codeTag = Color(0xFF2DD4BF),
            codeComment = Color(0xFF9D85BA),
            freeBadge = Color(0xFF0D9488),
            paidBadge = Color(0xFF664F77)
        )
    }

    ThemeProfile.SUNSET_LUXE -> if (isDark) {
        AioVisualTokens(
            profile = profile,
            isDark = true,
            backdropTop = Color(0xFF11070F),
            backdropBottom = Color(0xFF210E19),
            ambientOrbPrimary = Color(0xFFF59E0B),
            ambientOrbSecondary = Color(0xFFFB7185),
            glowPrimary = Color(0xFFF59E0B),
            glowSecondary = Color(0xFFFB7185),
            highlightRim = Color(0xFFFCD34D),
            glassSurface = Color(0xFF22111D).copy(alpha = 0.82f),
            glassSurfaceElevated = Color(0xFF2F1828).copy(alpha = 0.88f),
            glassBorderTop = Color(0xFFFBBF24).copy(alpha = 0.40f),
            glassBorderBottom = Color(0xFFFB7185).copy(alpha = 0.28f),
            neuShadowDark = Color(0xFF090307).copy(alpha = 0.84f),
            neuHighlightLight = Color(0xFFFDE68A).copy(alpha = 0.24f),
            orbCoreInner = Color(0xFFFEF08A),
            orbCoreMid = Color(0xFFF97316),
            orbCoreOuter = Color(0xFF170812),
            voiceBackdrop = Color(0xFF10060D),
            codeSurface = Color(0xFF150A13),
            codeHeaderSurface = Color(0xFF261320),
            codeKeyword = Color(0xFFFBBF24),
            codeTag = Color(0xFFFB7185),
            codeComment = Color(0xFFA67C89),
            freeBadge = Color(0xFFF59E0B),
            paidBadge = Color(0xFFCBA6AF)
        )
    } else {
        AioVisualTokens(
            profile = profile,
            isDark = false,
            backdropTop = Color(0xFFFDF6F2),
            backdropBottom = Color(0xFFF8E7DD),
            ambientOrbPrimary = Color(0xFFD97706),
            ambientOrbSecondary = Color(0xFFE11D48),
            glowPrimary = Color(0xFFD97706),
            glowSecondary = Color(0xFFE11D48),
            highlightRim = Color(0xFFF59E0B),
            glassSurface = Color(0xFFFFFFFF).copy(alpha = 0.84f),
            glassSurfaceElevated = Color(0xFFFFFBF8).copy(alpha = 0.92f),
            glassBorderTop = Color(0xFFFFFFFF).copy(alpha = 0.94f),
            glassBorderBottom = Color(0xFFE3C0B3).copy(alpha = 0.65f),
            neuShadowDark = Color(0xFFD1B0A2).copy(alpha = 0.42f),
            neuHighlightLight = Color(0xFFFFFFFF).copy(alpha = 0.95f),
            orbCoreInner = Color(0xFFFDE68A),
            orbCoreMid = Color(0xFFEA580C),
            orbCoreOuter = Color(0xFF280D18),
            voiceBackdrop = Color(0xFF140810),
            codeSurface = Color(0xFF1B0E17),
            codeHeaderSurface = Color(0xFF2B1724),
            codeKeyword = Color(0xFFFBBF24),
            codeTag = Color(0xFFFB7185),
            codeComment = Color(0xFFB58C97),
            freeBadge = Color(0xFFD97706),
            paidBadge = Color(0xFF735356)
        )
    }

    ThemeProfile.MATRIX_AMBER -> if (isDark) {
        AioVisualTokens(
            profile = profile,
            isDark = true,
            backdropTop = Color(0xFF050705),
            backdropBottom = Color(0xFF0C140C),
            ambientOrbPrimary = Color(0xFFFBBF24),
            ambientOrbSecondary = Color(0xFF34D399),
            glowPrimary = Color(0xFFFBBF24),
            glowSecondary = Color(0xFF34D399),
            highlightRim = Color(0xFFFDE68A),
            glassSurface = Color(0xFF101810).copy(alpha = 0.82f),
            glassSurfaceElevated = Color(0xFF172217).copy(alpha = 0.90f),
            glassBorderTop = Color(0xFFFBBF24).copy(alpha = 0.38f),
            glassBorderBottom = Color(0xFF34D399).copy(alpha = 0.28f),
            neuShadowDark = Color(0xFF020402).copy(alpha = 0.85f),
            neuHighlightLight = Color(0xFFFEF08A).copy(alpha = 0.22f),
            orbCoreInner = Color(0xFFFEF08A),
            orbCoreMid = Color(0xFFD97706),
            orbCoreOuter = Color(0xFF060B06),
            voiceBackdrop = Color(0xFF050805),
            codeSurface = Color(0xFF080D08),
            codeHeaderSurface = Color(0xFF121C12),
            codeKeyword = Color(0xFFFBBF24),
            codeTag = Color(0xFF34D399),
            codeComment = Color(0xFF6B8567),
            freeBadge = Color(0xFF34D399),
            paidBadge = Color(0xFF9DB097)
        )
    } else {
        AioVisualTokens(
            profile = profile,
            isDark = false,
            backdropTop = Color(0xFFF6F8F3),
            backdropBottom = Color(0xFFE9EFE3),
            ambientOrbPrimary = Color(0xFFB45309),
            ambientOrbSecondary = Color(0xFF059669),
            glowPrimary = Color(0xFFB45309),
            glowSecondary = Color(0xFF059669),
            highlightRim = Color(0xFFD97706),
            glassSurface = Color(0xFFFFFFFF).copy(alpha = 0.84f),
            glassSurfaceElevated = Color(0xFFFBFCF8).copy(alpha = 0.92f),
            glassBorderTop = Color(0xFFFFFFFF).copy(alpha = 0.94f),
            glassBorderBottom = Color(0xFFC2CEB9).copy(alpha = 0.65f),
            neuShadowDark = Color(0xFFAEBC9F).copy(alpha = 0.42f),
            neuHighlightLight = Color(0xFFFFFFFF).copy(alpha = 0.95f),
            orbCoreInner = Color(0xFFFEF08A),
            orbCoreMid = Color(0xFFB45309),
            orbCoreOuter = Color(0xFF0B140B),
            voiceBackdrop = Color(0xFF070C07),
            codeSurface = Color(0xFF0D140D),
            codeHeaderSurface = Color(0xFF172317),
            codeKeyword = Color(0xFFFBBF24),
            codeTag = Color(0xFF34D399),
            codeComment = Color(0xFF7D9779),
            freeBadge = Color(0xFF059669),
            paidBadge = Color(0xFF515E4B)
        )
    }

    ThemeProfile.ARCTIC_AURORA -> if (isDark) {
        AioVisualTokens(
            profile = profile,
            isDark = true,
            backdropTop = Color(0xFF050E15),
            backdropBottom = Color(0xFF0B1C28),
            ambientOrbPrimary = Color(0xFF38BDF8),
            ambientOrbSecondary = Color(0xFF2DD4BF),
            glowPrimary = Color(0xFF38BDF8),
            glowSecondary = Color(0xFF2DD4BF),
            highlightRim = Color(0xFF99F6E4),
            glassSurface = Color(0xFF0E202C).copy(alpha = 0.80f),
            glassSurfaceElevated = Color(0xFF152C3D).copy(alpha = 0.88f),
            glassBorderTop = Color(0xFF67E8F9).copy(alpha = 0.38f),
            glassBorderBottom = Color(0xFF2DD4BF).copy(alpha = 0.28f),
            neuShadowDark = Color(0xFF02070B).copy(alpha = 0.84f),
            neuHighlightLight = Color(0xFFCFFAFE).copy(alpha = 0.24f),
            orbCoreInner = Color(0xFFCFFAFE),
            orbCoreMid = Color(0xFF0EA5E9),
            orbCoreOuter = Color(0xFF040E15),
            voiceBackdrop = Color(0xFF050E15),
            codeSurface = Color(0xFF07131B),
            codeHeaderSurface = Color(0xFF112432),
            codeKeyword = Color(0xFF38BDF8),
            codeTag = Color(0xFF2DD4BF),
            codeComment = Color(0xFF6891A6),
            freeBadge = Color(0xFF2DD4BF),
            paidBadge = Color(0xFF8CB4C8)
        )
    } else {
        AioVisualTokens(
            profile = profile,
            isDark = false,
            backdropTop = Color(0xFFF0F8FC),
            backdropBottom = Color(0xFFE0F0F8),
            ambientOrbPrimary = Color(0xFF0284C7),
            ambientOrbSecondary = Color(0xFF0D9488),
            glowPrimary = Color(0xFF0284C7),
            glowSecondary = Color(0xFF0D9488),
            highlightRim = Color(0xFF38BDF8),
            glassSurface = Color(0xFFFFFFFF).copy(alpha = 0.84f),
            glassSurfaceElevated = Color(0xFFF6FBFE).copy(alpha = 0.92f),
            glassBorderTop = Color(0xFFFFFFFF).copy(alpha = 0.94f),
            glassBorderBottom = Color(0xFFB3D3E4).copy(alpha = 0.65f),
            neuShadowDark = Color(0xFF9BBCCF).copy(alpha = 0.40f),
            neuHighlightLight = Color(0xFFFFFFFF).copy(alpha = 0.95f),
            orbCoreInner = Color(0xFFCFFAFE),
            orbCoreMid = Color(0xFF0284C7),
            orbCoreOuter = Color(0xFF071A26),
            voiceBackdrop = Color(0xFF061119),
            codeSurface = Color(0xFF0A1721),
            codeHeaderSurface = Color(0xFF142938),
            codeKeyword = Color(0xFF38BDF8),
            codeTag = Color(0xFF2DD4BF),
            codeComment = Color(0xFF7CA0B3),
            freeBadge = Color(0xFF0D9488),
            paidBadge = Color(0xFF476475)
        )
    }
}

fun resolveColorScheme(profile: ThemeProfile, isDark: Boolean): ColorScheme = when (profile) {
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
    themeProfile: ThemeProfile = ThemeProfile.COBALT_OBSIDIAN,
    iconCostume: IconCostume = IconCostume.NEUMORPHIC_GLASS,
    moreVisualsEnabled: Boolean = true,
    dynamicColor: Boolean = false,
    renderAmbientBackdrop: Boolean = false,
    content: @Composable () -> Unit
) {
    ThemeProvider(
        themePreference = themePreference,
        themeProfile = themeProfile,
        iconCostume = iconCostume,
        moreVisualsEnabled = moreVisualsEnabled,
        dynamicColor = dynamicColor,
        renderAmbientBackdrop = renderAmbientBackdrop,
        content = content
    )
}

