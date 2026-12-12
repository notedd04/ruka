package com.example.ui.theme

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Extracts adaptive wallpaper color themes across ALL supported Android versions:
 * - Android 12+ (API 31+): uses Material You `dynamicDarkColorScheme` / `dynamicLightColorScheme`
 *   AND derives matching `AioVisualTokens` (glass, aurora orbs, glow rims) from the dynamic scheme.
 * - Android 8.1–11 (API 27–30): uses zero-permission `WallpaperManager.getWallpaperColors(FLAG_SYSTEM)`
 *   plus live `OnColorsChangedListener` and builds a readable Material 3 tonal `ColorScheme` +
 *   matching `AioVisualTokens`.
 * - Any Android version (including OEM live wallpapers returning null): supports manual seed colors
 *   extracted from a user-picked wallpaper photo (`PickVisualMedia`, zero broad storage permissions).
 */
object WallpaperThemeExtractor {

    @Composable
    fun rememberWallpaperSeeds(context: Context): Pair<Int?, Int?> {
        var seeds by remember { mutableStateOf(readSystemWallpaperSeeds(context)) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            DisposableEffect(context) {
                val wm = runCatching { WallpaperManager.getInstance(context.applicationContext) }.getOrNull()
                val listener = if (wm != null) {
                    WallpaperManager.OnColorsChangedListener { colors, which ->
                        if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {
                            seeds = extractSeeds(colors)
                        }
                    }.also { l ->
                        runCatching { wm.addOnColorsChangedListener(l, Handler(Looper.getMainLooper())) }
                    }
                } else null
                onDispose {
                    if (wm != null && listener != null) {
                        runCatching { wm.removeOnColorsChangedListener(listener) }
                    }
                }
            }
        }
        return seeds
    }

    fun readSystemWallpaperSeeds(context: Context): Pair<Int?, Int?> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null to null
        val wm = runCatching { WallpaperManager.getInstance(context.applicationContext) }.getOrNull()
            ?: return null to null
        val colors = runCatching { wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
            ?: runCatching { wm.getWallpaperColors(WallpaperManager.FLAG_LOCK) }.getOrNull()
            ?: return null to null
        return extractSeeds(colors)
    }

    private fun extractSeeds(colors: WallpaperColors?): Pair<Int?, Int?> {
        if (colors == null) return null to null
        val p = colors.primaryColor.toArgb()
        val s = (colors.secondaryColor ?: colors.tertiaryColor)?.toArgb()
        return p to s
    }

    /**
     * Resolves Clean Obsidian Dark surfaces paired with WCAG-verified accent colors extracted
     * from the user's Google profile avatar.
     */
    fun resolveAvatarObsidianTheme(
        isDark: Boolean,
        fallbackProfile: ThemeProfile,
        avatarPrimaryArgb: Long,
        avatarSecondaryArgb: Long
    ): Pair<ColorScheme, AioVisualTokens> {
        val p = avatarPrimaryArgb.takeIf { it != 0L }?.toInt()
            ?: return resolveColorScheme(fallbackProfile, isDark) to resolveAioVisualTokens(fallbackProfile, isDark)
        val s = avatarSecondaryArgb.takeIf { it != 0L }?.toInt()
        val scheme = buildObsidianAvatarColorScheme(p, s, isDark)
        val tokens = deriveVisualTokensForScheme(scheme, fallbackProfile, isDark)
        return scheme to tokens
    }

    private fun buildObsidianAvatarColorScheme(
        primarySeedArgb: Int,
        secondarySeedArgb: Int?,
        isDark: Boolean
    ): ColorScheme {
        val tonal = buildTonalColorScheme(primarySeedArgb, secondarySeedArgb, isDark)
        val baseHsl = argbToHsl(primarySeedArgb)
        val hue = baseHsl[0]
        if (!isDark) {
            // Crisp neutral porcelain/alabaster surfaces paired with subtle slate-neutral containers (never pink wash)
            val neutralTint = hslColor(hue, 0.14f, 0.92f)
            val neutralSecondaryTint = hslColor(hue, 0.10f, 0.94f)
            return tonal.copy(
                background = Color(0xFFF8FAFC),
                onBackground = Color(0xFF0F172A),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF0F172A),
                surfaceVariant = Color(0xFFF1F5F9),
                onSurfaceVariant = Color(0xFF475569),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF1F5F9),
                surfaceContainer = Color(0xFFE2E8F0),
                surfaceContainerHigh = Color(0xFFD8E0EC),
                surfaceContainerHighest = Color(0xFFCBD5E1),
                primaryContainer = neutralTint,
                onPrimaryContainer = ensureWcagForeground(neutralTint, 4.5f),
                secondaryContainer = neutralSecondaryTint,
                onSecondaryContainer = ensureWcagForeground(neutralSecondaryTint, 4.5f),
                outline = Color(0xFFCBD5E1),
                outlineVariant = Color(0xFFE2E8F0)
            )
        }
        // Enforce Clean Obsidian Dark base canvases (#05070D / #0A0E17) with subtle avatar tint
        val obsidianBg = Color(0xFF05070D)
        val obsidianSurface = Color(0xFF0A0E17)
        val obsidianLow = hslColor(hue, 0.14f, 0.095f)
        val obsidianMid = hslColor(hue, 0.16f, 0.125f)
        val obsidianHigh = hslColor(hue, 0.18f, 0.165f)
        return tonal.copy(
            background = obsidianBg,
            onBackground = Color(0xFFF3F6FC),
            surface = obsidianSurface,
            onSurface = Color(0xFFF3F6FC),
            surfaceVariant = obsidianLow,
            onSurfaceVariant = Color(0xFF9AA8C4),
            surfaceContainerLowest = obsidianBg,
            surfaceContainerLow = obsidianLow,
            surfaceContainer = obsidianMid,
            surfaceContainerHigh = obsidianHigh,
            outline = hslColor(hue, 0.22f, 0.28f),
            outlineVariant = hslColor(hue, 0.18f, 0.18f)
        )
    }

    /**
     * Resolves both M3 [ColorScheme] and [AioVisualTokens] when Adaptive Wallpaper Colors is enabled.
     * Falls back cleanly to [fallbackProfile] if neither system colors nor a picked photo exist.
     */
    fun resolveAdaptiveTheme(
        context: Context,
        isDark: Boolean,
        fallbackProfile: ThemeProfile,
        systemSeeds: Pair<Int?, Int?>,
        customPrimaryArgb: Long,
        customSecondaryArgb: Long
    ): Pair<ColorScheme, AioVisualTokens> {
        val customP = customPrimaryArgb.takeIf { it != 0L }?.toInt()
        val customS = customSecondaryArgb.takeIf { it != 0L }?.toInt()

        // Explicit custom photo colors always apply cleanly on all API levels
        if (customP != null) {
            val scheme = buildTonalColorScheme(customP, customS, isDark)
            val tokens = deriveVisualTokensForScheme(scheme, fallbackProfile, isDark)
            return scheme to tokens
        }

        // Native Material You on Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val scheme = runCatching {
                if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }.getOrNull()
            if (scheme != null) {
                val tokens = deriveVisualTokensForScheme(scheme, fallbackProfile, isDark)
                return scheme to tokens
            }
        }

        // Zero-permission Android 8.1–11 WallpaperManager.getWallpaperColors
        val sysP = systemSeeds.first
        if (sysP != null) {
            val scheme = buildTonalColorScheme(sysP, systemSeeds.second, isDark)
            val tokens = deriveVisualTokensForScheme(scheme, fallbackProfile, isDark)
            return scheme to tokens
        }

        return resolveColorScheme(fallbackProfile, isDark) to resolveAioVisualTokens(fallbackProfile, isDark)
    }

    /** Quantized colorful-cluster extractor from a downsampled user wallpaper bitmap (zero storage perm). */
    fun extractSeedColorsFromBitmap(bitmap: Bitmap): Pair<Long, Long> {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 24).coerceAtLeast(1)

        data class Bucket(var weight: Float = 0f, var rSum: Float = 0f, var gSum: Float = 0f, var bSum: Float = 0f)
        val buckets = mutableMapOf<Int, Bucket>()

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                val a = (px ushr 24) and 0xFF
                if (a >= 128) {
                    val r = ((px ushr 16) and 0xFF) / 255f
                    val g = ((px ushr 8) and 0xFF) / 255f
                    val b = (px and 0xFF) / 255f
                    val hsl = rgbToHsl(r, g, b)
                    val sat = hsl[1]
                    val lum = hsl[2]
                    // Favor saturated, mid-tone accents while still allowing tasteful neutral wallpapers
                    val weight = (0.25f + sat * 2.4f) * (1f - abs(lum - 0.52f) * 0.9f).coerceAtLeast(0.15f)
                    val key = (((px ushr 21) and 0x7) shl 6) or (((px ushr 13) and 0x7) shl 3) or ((px ushr 5) and 0x7)
                    val bk = buckets.getOrPut(key) { Bucket() }
                    bk.weight += weight
                    bk.rSum += r * weight
                    bk.gSum += g * weight
                    bk.bSum += b * weight
                }
                x += stepX
            }
            y += stepY
        }

        val sorted = buckets.values.sortedByDescending { it.weight }.map { b ->
            val r = ((b.rSum / b.weight).coerceIn(0f, 1f) * 255f).toInt()
            val g = ((b.gSum / b.weight).coerceIn(0f, 1f) * 255f).toInt()
            val bCh = ((b.bSum / b.weight).coerceIn(0f, 1f) * 255f).toInt()
            Color(red = r, green = g, blue = bCh).toArgb()
        }

        val primary = sorted.firstOrNull() ?: 0xFF3B82F6.toInt()
        val primaryColor = Color(primary)
        val secondary = sorted.firstOrNull { candidate ->
            val c = Color(candidate)
            abs(c.red - primaryColor.red) + abs(c.green - primaryColor.green) + abs(c.blue - primaryColor.blue) > 0.38f
        } ?: shiftHueArgb(primary, 42f)

        return (primary.toLong() and 0xFFFFFFFFL) to (secondary.toLong() and 0xFFFFFFFFL)
    }

    private fun wcagLuminance(c: Color): Float {
        fun ch(v: Float): Float =
            if (v <= 0.03928f) v / 12.92f else Math.pow(((v + 0.055) / 1.055), 2.4).toFloat()
        return 0.2126f * ch(c.red) + 0.7152f * ch(c.green) + 0.0722f * ch(c.blue)
    }

    internal fun wcagContrastRatio(a: Color, b: Color): Float {
        val l1 = wcagLuminance(a)
        val l2 = wcagLuminance(b)
        return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
    }

    private fun ensureWcagForeground(background: Color, minRatio: Float): Color {
        val darkInk = Color(0xFF060A14)
        val lightInk = Color(0xFFF8FAFC)
        val darkRatio = wcagContrastRatio(darkInk, background)
        val lightRatio = wcagContrastRatio(lightInk, background)
        val preferred = if (darkRatio >= lightRatio) darkInk else lightInk
        if (maxOf(darkRatio, lightRatio) >= minRatio) return preferred
        return if (wcagLuminance(background) > 0.35f) Color.Black else Color.White
    }

    /** Pure-Kotlin Material 3 tonal palette generator with enforced WCAG contrast. */
    fun buildTonalColorScheme(
        primarySeedArgb: Int,
        secondarySeedArgb: Int?,
        isDark: Boolean
    ): ColorScheme {
        val baseHsl = argbToHsl(primarySeedArgb)
        val hue = baseHsl[0]
        val sat = baseHsl[1].coerceIn(0.28f, 0.88f)
        val secHue = secondarySeedArgb?.let { argbToHsl(it)[0] } ?: ((hue + 36f) % 360f)
        val secSat = secondarySeedArgb?.let { argbToHsl(it)[1].coerceIn(0.24f, 0.80f) } ?: (sat * 0.85f).coerceIn(0.22f, 0.78f)
        val terHue = (hue + 96f) % 360f

        return if (isDark) {
            val primary = hslColor(hue, sat, 0.74f)
            val onPrimary = ensureWcagForeground(primary, 4.5f)
            val primaryContainer = hslColor(hue, (sat * 0.75f).coerceIn(0.25f, 0.65f), 0.24f)
            val onPrimaryContainer = ensureWcagForeground(primaryContainer, 4.5f)
            val secondary = hslColor(secHue, secSat, 0.72f)
            val onSecondary = ensureWcagForeground(secondary, 4.5f)
            val secondaryContainer = hslColor(secHue, (secSat * 0.65f).coerceIn(0.20f, 0.55f), 0.22f)
            val onSecondaryContainer = ensureWcagForeground(secondaryContainer, 4.5f)
            val tertiary = hslColor(terHue, (secSat * 0.8f).coerceIn(0.28f, 0.78f), 0.74f)
            val onTertiary = ensureWcagForeground(tertiary, 4.5f)
            val tertiaryContainer = hslColor(terHue, 0.45f, 0.23f)
            val onTertiaryContainer = ensureWcagForeground(tertiaryContainer, 4.5f)
            val background = hslColor(hue, (sat * 0.28f).coerceAtMost(0.22f), 0.04f)
            val surface = hslColor(hue, (sat * 0.30f).coerceAtMost(0.24f), 0.065f)
            val onBackground = ensureWcagForeground(background, 7.0f)
            val onSurface = ensureWcagForeground(surface, 7.0f)

            darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = onSecondaryContainer,
                tertiary = tertiary,
                onTertiary = onTertiary,
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = onTertiaryContainer,
                background = background,
                onBackground = onBackground,
                surface = surface,
                onSurface = onSurface,
                surfaceVariant = hslColor(hue, (sat * 0.30f).coerceAtMost(0.24f), 0.14f),
                onSurfaceVariant = Color(0xFFC2CADA),
                surfaceContainerLowest = hslColor(hue, (sat * 0.25f).coerceAtMost(0.18f), 0.035f),
                surfaceContainerLow = hslColor(hue, (sat * 0.28f).coerceAtMost(0.22f), 0.07f),
                surfaceContainer = hslColor(hue, (sat * 0.30f).coerceAtMost(0.24f), 0.10f),
                surfaceContainerHigh = hslColor(hue, (sat * 0.32f).coerceAtMost(0.25f), 0.14f),
                surfaceContainerHighest = hslColor(hue, (sat * 0.34f).coerceAtMost(0.26f), 0.18f),
                outline = hslColor(hue, (sat * 0.35f).coerceAtMost(0.30f), 0.42f),
                outlineVariant = hslColor(hue, (sat * 0.30f).coerceAtMost(0.24f), 0.22f)
            )
        } else {
            val primary = hslColor(hue, sat.coerceAtMost(0.76f), 0.42f)
            val onPrimary = ensureWcagForeground(primary, 4.5f)
            val primaryContainer = hslColor(hue, (sat * 0.45f).coerceIn(0.18f, 0.44f), 0.92f)
            val onPrimaryContainer = ensureWcagForeground(primaryContainer, 4.5f)
            val secondary = hslColor(secHue, secSat.coerceAtMost(0.70f), 0.44f)
            val onSecondary = ensureWcagForeground(secondary, 4.5f)
            val secondaryContainer = hslColor(secHue, (secSat * 0.42f).coerceIn(0.16f, 0.42f), 0.91f)
            val onSecondaryContainer = ensureWcagForeground(secondaryContainer, 4.5f)
            val tertiary = hslColor(terHue, (secSat * 0.65f).coerceIn(0.24f, 0.62f), 0.44f)
            val onTertiary = ensureWcagForeground(tertiary, 4.5f)
            val tertiaryContainer = hslColor(terHue, 0.36f, 0.92f)
            val onTertiaryContainer = ensureWcagForeground(tertiaryContainer, 4.5f)
            val background = hslColor(hue, (sat * 0.05f).coerceAtMost(0.05f), 0.98f)
            val surface = Color(0xFFFFFFFF)
            val onBackground = ensureWcagForeground(background, 7.0f)
            val onSurface = ensureWcagForeground(surface, 7.0f)

            lightColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = onSecondaryContainer,
                tertiary = tertiary,
                onTertiary = onTertiary,
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = onTertiaryContainer,
                background = background,
                onBackground = onBackground,
                surface = surface,
                onSurface = onSurface,
                surfaceVariant = hslColor(hue, (sat * 0.06f).coerceAtMost(0.06f), 0.94f),
                onSurfaceVariant = Color(0xFF475569),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = hslColor(hue, (sat * 0.05f).coerceAtMost(0.05f), 0.96f),
                surfaceContainer = hslColor(hue, (sat * 0.06f).coerceAtMost(0.06f), 0.93f),
                surfaceContainerHigh = hslColor(hue, (sat * 0.07f).coerceAtMost(0.07f), 0.90f),
                surfaceContainerHighest = hslColor(hue, (sat * 0.08f).coerceAtMost(0.08f), 0.87f),
                outline = hslColor(hue, (sat * 0.12f).coerceAtMost(0.12f), 0.72f),
                outlineVariant = hslColor(hue, (sat * 0.08f).coerceAtMost(0.08f), 0.88f)
            )
        }
    }

    /** Derives the full atmospheric [AioVisualTokens] from any [ColorScheme] so glass/glow/orbs match. */
    fun deriveVisualTokensForScheme(
        scheme: ColorScheme,
        baseProfile: ThemeProfile,
        isDark: Boolean
    ): AioVisualTokens {
        val base = resolveAioVisualTokens(baseProfile, isDark)
        val p = scheme.primary
        val s = scheme.secondary
        val t = scheme.tertiary
        return if (isDark) {
            base.copy(
                isDark = true,
                backdropTop = scheme.background,
                backdropBottom = blend(scheme.surfaceContainerLow, p, 0.08f),
                ambientOrbPrimary = p,
                ambientOrbSecondary = if (colorDistance(p, s) > 0.16f) s else t,
                glowPrimary = p,
                glowSecondary = s,
                highlightRim = blend(p, Color.White, 0.45f),
                glassSurface = scheme.surfaceContainerLow.copy(alpha = 0.80f),
                glassSurfaceElevated = scheme.surfaceContainerHigh.copy(alpha = 0.90f),
                glassBorderTop = blend(p, Color.White, 0.35f).copy(alpha = 0.36f),
                glassBorderBottom = scheme.outlineVariant.copy(alpha = 0.48f),
                neuShadowDark = Color(0xFF000000).copy(alpha = 0.86f),
                neuHighlightLight = blend(p, Color.White, 0.58f).copy(alpha = 0.28f),
                orbCoreInner = blend(p, Color.White, 0.65f),
                orbCoreMid = p,
                orbCoreOuter = scheme.background,
                voiceBackdrop = scheme.background,
                freeBadge = p,
                paidBadge = s
            )
        } else {
            base.copy(
                isDark = false,
                backdropTop = blend(Color(0xFFF8FAFC), p, 0.025f),
                backdropBottom = blend(Color(0xFFF1F5F9), s, 0.03f),
                ambientOrbPrimary = p,
                ambientOrbSecondary = if (colorDistance(p, s) > 0.16f) s else t,
                glowPrimary = p,
                glowSecondary = s,
                highlightRim = p,
                glassSurface = Color.White.copy(alpha = 0.88f),
                glassSurfaceElevated = Color(0xFFFFFFFF).copy(alpha = 0.96f),
                glassBorderTop = Color.White.copy(alpha = 0.95f),
                glassBorderBottom = scheme.outlineVariant.copy(alpha = 0.72f),
                neuShadowDark = Color(0xFF94A3B8).copy(alpha = 0.28f),
                neuHighlightLight = Color.White.copy(alpha = 0.96f),
                orbCoreInner = blend(p, Color.White, 0.72f),
                orbCoreMid = p,
                orbCoreOuter = Color(0xFF0F172A),
                freeBadge = p,
                paidBadge = s
            )
        }
    }

    private fun shiftHueArgb(argb: Int, degrees: Float): Int {
        val hsl = argbToHsl(argb)
        return hslColor((hsl[0] + degrees) % 360f, hsl[1].coerceIn(0.25f, 0.85f), hsl[2].coerceIn(0.32f, 0.72f)).toArgb()
    }

    private fun blend(a: Color, b: Color, ratio: Float): Color {
        val r = ratio.coerceIn(0f, 1f)
        return Color(
            red = a.red * (1f - r) + b.red * r,
            green = a.green * (1f - r) + b.green * r,
            blue = a.blue * (1f - r) + b.blue * r,
            alpha = a.alpha * (1f - r) + b.alpha * r
        )
    }

    private fun colorDistance(a: Color, b: Color): Float =
        abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

    private fun argbToHsl(argb: Int): FloatArray {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return rgbToHsl(r, g, b)
    }

    internal fun rgbToHsl(r: Float, g: Float, b: Float): FloatArray {
        val maxVal = max(r, max(g, b))
        val minVal = min(r, min(g, b))
        val d = maxVal - minVal
        val l = (maxVal + minVal) / 2f
        val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f)).coerceAtLeast(0.001f)
        val h = when {
            d == 0f -> 0f
            maxVal == r -> 60f * (((g - b) / d) % 6f)
            maxVal == g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    private fun hslColor(h: Float, s: Float, l: Float): Color {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val lum = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * lum - 1f)) * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = lum - c / 2f
        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f
        )
    }
}
