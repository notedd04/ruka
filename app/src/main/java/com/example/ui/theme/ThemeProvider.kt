package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.ui.components.LocalExtendedVisuals

/**
 * Canonical color scheme registry for AIO's named theme profiles:
 * - "Terracotta" (default)
 * - "Slate"
 * - "Plum"
 * - "Ochre"
 * - "Sage"
 * - "Graphite"
 */
object AioThemeColorSchemes {
    fun darkSchemeFor(profile: ThemeProfile): ColorScheme = resolveColorScheme(profile, isDark = true)
    fun lightSchemeFor(profile: ThemeProfile): ColorScheme = resolveColorScheme(profile, isDark = false)

    fun byName(name: String): ThemeProfile = when (name.trim().lowercase()) {
        "stone indigo", "stone_indigo", "tactical obsidian", "tactical_obsidian", "terracotta" -> ThemeProfile.STONE_INDIGO
        "cobalt obsidian", "cobalt_obsidian", "cobalt ops", "cobalt_ops", "slate" -> ThemeProfile.COBALT_OBSIDIAN
        "neon cyberpunk", "cyberpunk neon", "cyberpunk_neon", "signal magenta", "signal_magenta", "plum" -> ThemeProfile.CYBERPUNK_NEON
        "sunset luxe", "sunset_luxe", "amber graphite", "amber_graphite", "ochre" -> ThemeProfile.SUNSET_LUXE
        "matrix amber", "matrix_amber", "phosphor carbon", "phosphor_carbon", "sage" -> ThemeProfile.MATRIX_AMBER
        "arctic aurora", "arctic_aurora", "glacier slate", "glacier_slate", "graphite" -> ThemeProfile.ARCTIC_AURORA
        else -> ThemeProfile.STONE_INDIGO
    }
}

@Immutable
data class ThemeProviderController(
    val themeProfile: ThemeProfile = ThemeProfile.STONE_INDIGO,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val iconCostume: IconCostume = IconCostume.NEUMORPHIC_GLASS,
    val moreVisualsEnabled: Boolean = false,
    val isDark: Boolean = true,
    val colorScheme: ColorScheme = resolveColorScheme(ThemeProfile.STONE_INDIGO, isDark = true),
    val visualTokens: AioVisualTokens = resolveAioVisualTokens(ThemeProfile.STONE_INDIGO, isDark = true),
    val availableProfiles: List<ThemeProfile> = ThemeProfile.entries,
    val onSetThemeProfile: (ThemeProfile) -> Unit = {},
    val onSetThemePreference: (ThemePreference) -> Unit = {},
    val onSetMoreVisuals: (Boolean) -> Unit = {},
    val onSetIconCostume: (IconCostume) -> Unit = {}
)

val LocalThemeProvider = compositionLocalOf { ThemeProviderController() }

/**
 * Root Compose ThemeProvider that resolves the Material 3 [ColorScheme] and rich [AioVisualTokens]
 * for "Stone Indigo" (default) plus optional atmosphere profiles, smoothly animates transitions,
 * and exposes [LocalThemeProvider].
 */
@Composable
fun ThemeProvider(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    themeProfile: ThemeProfile = ThemeProfile.STONE_INDIGO,
    iconCostume: IconCostume = IconCostume.NEUMORPHIC_GLASS,
    moreVisualsEnabled: Boolean = false,
    dynamicColor: Boolean = false,
    useGoogleAvatarAccent: Boolean = false,
    avatarAccentPrimaryArgb: Long = 0L,
    avatarAccentSecondaryArgb: Long = 0L,
    customWallpaperPrimaryArgb: Long = 0L,
    customWallpaperSecondaryArgb: Long = 0L,
    renderAmbientBackdrop: Boolean = false,
    onSetThemeProfile: (ThemeProfile) -> Unit = {},
    onSetThemePreference: (ThemePreference) -> Unit = {},
    onSetMoreVisuals: (Boolean) -> Unit = {},
    onSetIconCostume: (IconCostume) -> Unit = {},
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val wallpaperSeeds = if (dynamicColor && customWallpaperPrimaryArgb == 0L) {
        WallpaperThemeExtractor.rememberWallpaperSeeds(context)
    } else {
        null to null
    }

    val (rawScheme, rawTokens) = when {
        dynamicColor -> {
            WallpaperThemeExtractor.resolveAdaptiveTheme(
                context = context,
                isDark = darkTheme,
                fallbackProfile = themeProfile,
                systemSeeds = wallpaperSeeds,
                customPrimaryArgb = customWallpaperPrimaryArgb,
                customSecondaryArgb = customWallpaperSecondaryArgb
            )
        }
        useGoogleAvatarAccent && avatarAccentPrimaryArgb != 0L -> {
            WallpaperThemeExtractor.resolveAvatarObsidianTheme(
                isDark = darkTheme,
                fallbackProfile = themeProfile,
                avatarPrimaryArgb = avatarAccentPrimaryArgb,
                avatarSecondaryArgb = avatarAccentSecondaryArgb
            )
        }
        else -> {
            resolveColorScheme(themeProfile, darkTheme) to resolveAioVisualTokens(themeProfile, darkTheme)
        }
    }

    val animatedScheme = animateColorSchemeSmoothly(rawScheme)
    val animatedTokens = animateVisualTokensSmoothly(rawTokens)

    val controller = ThemeProviderController(
        themeProfile = themeProfile,
        themePreference = themePreference,
        iconCostume = iconCostume,
        moreVisualsEnabled = moreVisualsEnabled,
        isDark = darkTheme,
        colorScheme = animatedScheme,
        visualTokens = animatedTokens,
        availableProfiles = ThemeProfile.entries,
        onSetThemeProfile = onSetThemeProfile,
        onSetThemePreference = onSetThemePreference,
        onSetMoreVisuals = onSetMoreVisuals,
        onSetIconCostume = onSetIconCostume
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        val lightNavScrim = rawTokens.backdropBottom.copy(alpha = 0.0f).toArgb()
        LaunchedEffect(view, darkTheme) {
            val activity = view.context.findActivity()
            if (activity is ComponentActivity) {
                activity.enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.argb(0x66, 0x00, 0x00, 0x00))
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(lightNavScrim, android.graphics.Color.argb(0x33, 0x00, 0x00, 0x00))
                    }
                )
            }
            activity?.window?.let { win ->
                WindowCompat.setDecorFitsSystemWindows(win, false)
                win.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                @Suppress("DEPRECATION")
                win.clearFlags(
                    android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                        android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
                )
                @Suppress("DEPRECATION")
                win.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                win.navigationBarColor = android.graphics.Color.TRANSPARENT
                val insetsCtrl = WindowCompat.getInsetsController(win, view)
                insetsCtrl.isAppearanceLightStatusBars = !darkTheme
                insetsCtrl.isAppearanceLightNavigationBars = !darkTheme
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    win.isNavigationBarContrastEnforced = false
                    win.isStatusBarContrastEnforced = false
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalThemeProvider provides controller,
        LocalAioVisualTokens provides animatedTokens,
        LocalIconCostume provides iconCostume,
        LocalExtendedVisuals provides moreVisualsEnabled
    ) {
        MaterialTheme(
            colorScheme = animatedScheme,
            typography = Typography,
            shapes = AioSharpShapes
        ) {
            CompositionLocalProvider(
                LocalContentColor provides animatedScheme.onBackground
            ) {
                if (renderAmbientBackdrop) {
                    AioAmbientBackdrop(extendedVisuals = moreVisualsEnabled) {
                        content()
                    }
                } else {
                    content()
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private val AioSharpShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
private fun animateThemeColor(target: Color, label: String): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = label
    )
    return color
}

@Composable
private fun animateColorSchemeSmoothly(target: ColorScheme): ColorScheme {
    return target.copy(
        primary = animateThemeColor(target.primary, "scheme_primary"),
        onPrimary = animateThemeColor(target.onPrimary, "scheme_on_primary"),
        primaryContainer = animateThemeColor(target.primaryContainer, "scheme_primary_container"),
        onPrimaryContainer = animateThemeColor(target.onPrimaryContainer, "scheme_on_primary_container"),
        secondary = animateThemeColor(target.secondary, "scheme_secondary"),
        onSecondary = animateThemeColor(target.onSecondary, "scheme_on_secondary"),
        secondaryContainer = animateThemeColor(target.secondaryContainer, "scheme_secondary_container"),
        onSecondaryContainer = animateThemeColor(target.onSecondaryContainer, "scheme_on_secondary_container"),
        tertiary = animateThemeColor(target.tertiary, "scheme_tertiary"),
        tertiaryContainer = animateThemeColor(target.tertiaryContainer, "scheme_tertiary_container"),
        background = animateThemeColor(target.background, "scheme_background"),
        onBackground = animateThemeColor(target.onBackground, "scheme_on_background"),
        surface = animateThemeColor(target.surface, "scheme_surface"),
        onSurface = animateThemeColor(target.onSurface, "scheme_on_surface"),
        surfaceVariant = animateThemeColor(target.surfaceVariant, "scheme_surface_variant"),
        onSurfaceVariant = animateThemeColor(target.onSurfaceVariant, "scheme_on_surface_variant"),
        surfaceContainerLowest = animateThemeColor(target.surfaceContainerLowest, "scheme_container_lowest"),
        surfaceContainerLow = animateThemeColor(target.surfaceContainerLow, "scheme_container_low"),
        surfaceContainer = animateThemeColor(target.surfaceContainer, "scheme_container"),
        surfaceContainerHigh = animateThemeColor(target.surfaceContainerHigh, "scheme_container_high"),
        outline = animateThemeColor(target.outline, "scheme_outline"),
        outlineVariant = animateThemeColor(target.outlineVariant, "scheme_outline_variant")
    )
}

@Composable
private fun animateVisualTokensSmoothly(target: AioVisualTokens): AioVisualTokens {
    return target.copy(
        backdropTop = animateThemeColor(target.backdropTop, "tok_bg_top"),
        backdropBottom = animateThemeColor(target.backdropBottom, "tok_bg_bot"),
        ambientOrbPrimary = animateThemeColor(target.ambientOrbPrimary, "tok_orb_1"),
        ambientOrbSecondary = animateThemeColor(target.ambientOrbSecondary, "tok_orb_2"),
        glowPrimary = animateThemeColor(target.glowPrimary, "tok_glow_1"),
        glowSecondary = animateThemeColor(target.glowSecondary, "tok_glow_2"),
        highlightRim = animateThemeColor(target.highlightRim, "tok_rim"),
        glassSurface = animateThemeColor(target.glassSurface, "tok_glass"),
        glassSurfaceElevated = animateThemeColor(target.glassSurfaceElevated, "tok_glass_elev"),
        glassBorderTop = animateThemeColor(target.glassBorderTop, "tok_border_top"),
        glassBorderBottom = animateThemeColor(target.glassBorderBottom, "tok_border_bot"),
        neuShadowDark = animateThemeColor(target.neuShadowDark, "tok_neu_dark"),
        neuHighlightLight = animateThemeColor(target.neuHighlightLight, "tok_neu_light"),
        orbCoreInner = animateThemeColor(target.orbCoreInner, "tok_core_in"),
        orbCoreMid = animateThemeColor(target.orbCoreMid, "tok_core_mid"),
        orbCoreOuter = animateThemeColor(target.orbCoreOuter, "tok_core_out"),
        voiceBackdrop = animateThemeColor(target.voiceBackdrop, "tok_voice_bg")
    )
}
