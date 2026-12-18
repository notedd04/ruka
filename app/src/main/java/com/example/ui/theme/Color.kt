package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// =============================================================================
// Canonical Calm Editorial Surface Tokens (App-wide)
// Warm Light (#F7F6F2 / #FFFFFF) & Deep Neutral Dark (#111114 / #1A1A1F)
// =============================================================================
val SlateDarkCanvas = Color(0xFF111114)
val SlateDarkSurface = Color(0xFF1A1A1F)
val SlateDarkSurfaceElevated = Color(0xFF222228)
val SlateDarkDivider = Color(0xFF2B2B33)
val SlateDarkOnSurface = Color(0xFFF3F2EE)
val SlateDarkOnSurfaceVariant = Color(0xFFA09E96)

val SlateLightCanvas = Color(0xFFF7F6F2)
val SlateLightSurface = Color(0xFFFFFFFF)
val SlateLightSurfaceLow = Color(0xFFF0EEE8)
val SlateLightSurfaceElevated = Color(0xFFE6E3DC)
val SlateLightDivider = Color(0xFFE6E3DC)
val SlateLightOutline = Color(0xFFD2CEC4)
val SlateLightOnSurface = Color(0xFF1A1917)
val SlateLightOnSurfaceVariant = Color(0xFF5E5C56)

// Code & semantic tokens (non-heavy light code surface + one-meaning status hues)
val EditorialCodeSurfaceLight = Color(0xFFF3F1EB)
val EditorialCodeHeaderLight = Color(0xFFEBE8E0)
val EditorialCodeSurfaceDark = Color(0xFF16161B)
val EditorialCodeHeaderDark = Color(0xFF1F1F26)

val EditorialGreenLight = Color(0xFF2D6A4F)
val EditorialGreenDark = Color(0xFF6BCB9A)
val EditorialAmberLight = Color(0xFF9A5B13)
val EditorialAmberDark = Color(0xFFE5A94C)

// =============================================================================
// 1. Default Editorial Profile (Cobalt Obsidian key) — Warm Terracotta Accent
// =============================================================================
val CobaltLightBackground = SlateLightCanvas
val CobaltLightSurface = SlateLightSurface
val CobaltLightSurfaceLow = SlateLightSurfaceLow
val CobaltLightSurfaceHigh = SlateLightSurfaceElevated
val CobaltLightOnSurface = SlateLightOnSurface
val CobaltLightOnSurfaceVariant = SlateLightOnSurfaceVariant
val CobaltLightPrimary = Color(0xFFB5492B) // WCAG AA (>= 5.0:1 with white text)
val CobaltLightOnPrimary = Color(0xFFFFFFFF)
val CobaltLightPrimaryContainer = Color(0xFFF6E6E0)
val CobaltLightOnPrimaryContainer = Color(0xFF4A190D)
val CobaltLightSecondary = Color(0xFF4A4842)
val CobaltLightOnSecondary = Color(0xFFFFFFFF)
val CobaltLightSecondaryContainer = SlateLightSurfaceLow
val CobaltLightOnSecondaryContainer = SlateLightOnSurface
val CobaltLightTertiary = Color(0xFF8C4A32)
val CobaltLightTertiaryContainer = SlateLightSurfaceLow
val CobaltLightOnTertiaryContainer = SlateLightOnSurface
val CobaltLightOutline = SlateLightOutline
val CobaltLightOutlineVariant = SlateLightDivider
val CobaltLightError = Color(0xFFB9382E)

val CobaltDarkBackground = SlateDarkCanvas
val CobaltDarkSurface = SlateDarkSurface
val CobaltDarkSurfaceLow = SlateDarkSurface
val CobaltDarkSurfaceHigh = SlateDarkSurfaceElevated
val CobaltDarkOnSurface = SlateDarkOnSurface
val CobaltDarkOnSurfaceVariant = SlateDarkOnSurfaceVariant
val CobaltDarkPrimary = Color(0xFFE57A5A) // WCAG AA (>= 6.3:1 on #111114)
val CobaltDarkOnPrimary = Color(0xFF111114)
val CobaltDarkPrimaryContainer = Color(0xFF31221F)
val CobaltDarkOnPrimaryContainer = Color(0xFFF8DDD4)
val CobaltDarkSecondary = Color(0xFFC8C5BC)
val CobaltDarkOnSecondary = SlateDarkCanvas
val CobaltDarkSecondaryContainer = SlateDarkSurfaceElevated
val CobaltDarkOnSecondaryContainer = SlateDarkOnSurface
val CobaltDarkTertiary = Color(0xFFEE9B80)
val CobaltDarkTertiaryContainer = SlateDarkSurfaceElevated
val CobaltDarkOnTertiaryContainer = SlateDarkOnSurface
val CobaltDarkOutline = SlateDarkDivider
val CobaltDarkOutlineVariant = SlateDarkDivider
val CobaltDarkError = Color(0xFFE06C65)

// =============================================================================
// 2. Neon Cyberpunk — Synth Magenta & Mint Accents over Flat Slate/Charcoal
// =============================================================================
val CyberLightBackground = SlateLightCanvas
val CyberLightSurface = SlateLightSurface
val CyberLightSurfaceLow = SlateLightSurfaceLow
val CyberLightSurfaceHigh = SlateLightSurfaceElevated
val CyberLightOnSurface = SlateLightOnSurface
val CyberLightOnSurfaceVariant = SlateLightOnSurfaceVariant
val CyberLightPrimary = Color(0xFFDB2777)
val CyberLightOnPrimary = Color(0xFFFFFFFF)
val CyberLightPrimaryContainer = SlateLightSurfaceElevated
val CyberLightOnPrimaryContainer = SlateLightOnSurface
val CyberLightSecondary = Color(0xFF0D9488)
val CyberLightOnSecondary = Color(0xFFFFFFFF)
val CyberLightSecondaryContainer = SlateLightSurfaceLow
val CyberLightOnSecondaryContainer = SlateLightOnSurface
val CyberLightTertiary = Color(0xFF7C3AED)
val CyberLightTertiaryContainer = SlateLightSurfaceLow
val CyberLightOnTertiaryContainer = SlateLightOnSurface
val CyberLightOutline = SlateLightOutline
val CyberLightOutlineVariant = SlateLightDivider
val CyberLightError = Color(0xFFE11D48)

val CyberDarkBackground = SlateDarkCanvas
val CyberDarkSurface = SlateDarkSurface
val CyberDarkSurfaceLow = SlateDarkSurface
val CyberDarkSurfaceHigh = SlateDarkSurfaceElevated
val CyberDarkOnSurface = SlateDarkOnSurface
val CyberDarkOnSurfaceVariant = SlateDarkOnSurfaceVariant
val CyberDarkPrimary = Color(0xFFF43F9E)
val CyberDarkOnPrimary = Color(0xFF0D1117)
val CyberDarkPrimaryContainer = SlateDarkSurfaceElevated
val CyberDarkOnPrimaryContainer = SlateDarkOnSurface
val CyberDarkSecondary = Color(0xFF10F5B5)
val CyberDarkOnSecondary = SlateDarkCanvas
val CyberDarkSecondaryContainer = SlateDarkSurfaceElevated
val CyberDarkOnSecondaryContainer = SlateDarkOnSurface
val CyberDarkTertiary = Color(0xFF38BDF8)
val CyberDarkTertiaryContainer = SlateDarkSurfaceElevated
val CyberDarkOnTertiaryContainer = SlateDarkOnSurface
val CyberDarkOutline = SlateDarkDivider
val CyberDarkOutlineVariant = SlateDarkDivider
val CyberDarkError = Color(0xFFF85149)

// =============================================================================
// 3. Sunset Luxe — Amber & Coral Accents over Flat Slate/Charcoal
// =============================================================================
val SunsetLightBackground = SlateLightCanvas
val SunsetLightSurface = SlateLightSurface
val SunsetLightSurfaceLow = SlateLightSurfaceLow
val SunsetLightSurfaceHigh = SlateLightSurfaceElevated
val SunsetLightOnSurface = SlateLightOnSurface
val SunsetLightOnSurfaceVariant = SlateLightOnSurfaceVariant
val SunsetLightPrimary = Color(0xFFD97706)
val SunsetLightOnPrimary = Color(0xFFFFFFFF)
val SunsetLightPrimaryContainer = SlateLightSurfaceElevated
val SunsetLightOnPrimaryContainer = SlateLightOnSurface
val SunsetLightSecondary = Color(0xFFE11D48)
val SunsetLightOnSecondary = Color(0xFFFFFFFF)
val SunsetLightSecondaryContainer = SlateLightSurfaceLow
val SunsetLightOnSecondaryContainer = SlateLightOnSurface
val SunsetLightTertiary = Color(0xFFEA580C)
val SunsetLightTertiaryContainer = SlateLightSurfaceLow
val SunsetLightOnTertiaryContainer = SlateLightOnSurface
val SunsetLightOutline = SlateLightOutline
val SunsetLightOutlineVariant = SlateLightDivider
val SunsetLightError = Color(0xFFDC2626)

val SunsetDarkBackground = SlateDarkCanvas
val SunsetDarkSurface = SlateDarkSurface
val SunsetDarkSurfaceLow = SlateDarkSurface
val SunsetDarkSurfaceHigh = SlateDarkSurfaceElevated
val SunsetDarkOnSurface = SlateDarkOnSurface
val SunsetDarkOnSurfaceVariant = SlateDarkOnSurfaceVariant
val SunsetDarkPrimary = Color(0xFFF59E0B)
val SunsetDarkOnPrimary = Color(0xFF0D1117)
val SunsetDarkPrimaryContainer = SlateDarkSurfaceElevated
val SunsetDarkOnPrimaryContainer = SlateDarkOnSurface
val SunsetDarkSecondary = Color(0xFFFB7185)
val SunsetDarkOnSecondary = SlateDarkCanvas
val SunsetDarkSecondaryContainer = SlateDarkSurfaceElevated
val SunsetDarkOnSecondaryContainer = SlateDarkOnSurface
val SunsetDarkTertiary = Color(0xFFFBBF24)
val SunsetDarkTertiaryContainer = SlateDarkSurfaceElevated
val SunsetDarkOnTertiaryContainer = SlateDarkOnSurface
val SunsetDarkOutline = SlateDarkDivider
val SunsetDarkOutlineVariant = SlateDarkDivider
val SunsetDarkError = Color(0xFFF85149)

// =============================================================================
// 4. Matrix Amber — Phosphor Gold & Emerald Accents over Flat Slate/Charcoal
// =============================================================================
val MatrixLightBackground = SlateLightCanvas
val MatrixLightSurface = SlateLightSurface
val MatrixLightSurfaceLow = SlateLightSurfaceLow
val MatrixLightSurfaceHigh = SlateLightSurfaceElevated
val MatrixLightOnSurface = SlateLightOnSurface
val MatrixLightOnSurfaceVariant = SlateLightOnSurfaceVariant
val MatrixLightPrimary = Color(0xFFB45309)
val MatrixLightOnPrimary = Color(0xFFFFFFFF)
val MatrixLightPrimaryContainer = SlateLightSurfaceElevated
val MatrixLightOnPrimaryContainer = SlateLightOnSurface
val MatrixLightSecondary = Color(0xFF059669)
val MatrixLightOnSecondary = Color(0xFFFFFFFF)
val MatrixLightSecondaryContainer = SlateLightSurfaceLow
val MatrixLightOnSecondaryContainer = SlateLightOnSurface
val MatrixLightTertiary = Color(0xFF65A30D)
val MatrixLightTertiaryContainer = SlateLightSurfaceLow
val MatrixLightOnTertiaryContainer = SlateLightOnSurface
val MatrixLightOutline = SlateLightOutline
val MatrixLightOutlineVariant = SlateLightDivider
val MatrixLightError = Color(0xFFDC2626)

val MatrixDarkBackground = SlateDarkCanvas
val MatrixDarkSurface = SlateDarkSurface
val MatrixDarkSurfaceLow = SlateDarkSurface
val MatrixDarkSurfaceHigh = SlateDarkSurfaceElevated
val MatrixDarkOnSurface = SlateDarkOnSurface
val MatrixDarkOnSurfaceVariant = SlateDarkOnSurfaceVariant
val MatrixDarkPrimary = Color(0xFFFBBF24)
val MatrixDarkOnPrimary = Color(0xFF0D1117)
val MatrixDarkPrimaryContainer = SlateDarkSurfaceElevated
val MatrixDarkOnPrimaryContainer = SlateDarkOnSurface
val MatrixDarkSecondary = Color(0xFF34D399)
val MatrixDarkOnSecondary = SlateDarkCanvas
val MatrixDarkSecondaryContainer = SlateDarkSurfaceElevated
val MatrixDarkOnSecondaryContainer = SlateDarkOnSurface
val MatrixDarkTertiary = Color(0xFFA3E635)
val MatrixDarkTertiaryContainer = SlateDarkSurfaceElevated
val MatrixDarkOnTertiaryContainer = SlateDarkOnSurface
val MatrixDarkOutline = SlateDarkDivider
val MatrixDarkOutlineVariant = SlateDarkDivider
val MatrixDarkError = Color(0xFFF85149)

// =============================================================================
// 5. Arctic Aurora — Glacier Cyan & Mint Accents over Flat Slate/Charcoal
// =============================================================================
val ArcticLightBackground = SlateLightCanvas
val ArcticLightSurface = SlateLightSurface
val ArcticLightSurfaceLow = SlateLightSurfaceLow
val ArcticLightSurfaceHigh = SlateLightSurfaceElevated
val ArcticLightOnSurface = SlateLightOnSurface
val ArcticLightOnSurfaceVariant = SlateLightOnSurfaceVariant
val ArcticLightPrimary = Color(0xFF0284C7)
val ArcticLightOnPrimary = Color(0xFFFFFFFF)
val ArcticLightPrimaryContainer = SlateLightSurfaceElevated
val ArcticLightOnPrimaryContainer = SlateLightOnSurface
val ArcticLightSecondary = Color(0xFF0D9488)
val ArcticLightOnSecondary = Color(0xFFFFFFFF)
val ArcticLightSecondaryContainer = SlateLightSurfaceLow
val ArcticLightOnSecondaryContainer = SlateLightOnSurface
val ArcticLightTertiary = Color(0xFF06B6D4)
val ArcticLightTertiaryContainer = SlateLightSurfaceLow
val ArcticLightOnTertiaryContainer = SlateLightOnSurface
val ArcticLightOutline = SlateLightOutline
val ArcticLightOutlineVariant = SlateLightDivider
val ArcticLightError = Color(0xFFDC2626)

val ArcticDarkBackground = SlateDarkCanvas
val ArcticDarkSurface = SlateDarkSurface
val ArcticDarkSurfaceLow = SlateDarkSurface
val ArcticDarkSurfaceHigh = SlateDarkSurfaceElevated
val ArcticDarkOnSurface = SlateDarkOnSurface
val ArcticDarkOnSurfaceVariant = SlateDarkOnSurfaceVariant
val ArcticDarkPrimary = Color(0xFF38BDF8)
val ArcticDarkOnPrimary = Color(0xFF0D1117)
val ArcticDarkPrimaryContainer = SlateDarkSurfaceElevated
val ArcticDarkOnPrimaryContainer = SlateDarkOnSurface
val ArcticDarkSecondary = Color(0xFF2DD4BF)
val ArcticDarkOnSecondary = SlateDarkCanvas
val ArcticDarkSecondaryContainer = SlateDarkSurfaceElevated
val ArcticDarkOnSecondaryContainer = SlateDarkOnSurface
val ArcticDarkTertiary = Color(0xFF67E8F9)
val ArcticDarkTertiaryContainer = SlateDarkSurfaceElevated
val ArcticDarkOnTertiaryContainer = SlateDarkOnSurface
val ArcticDarkOutline = SlateDarkDivider
val ArcticDarkOutlineVariant = SlateDarkDivider
val ArcticDarkError = Color(0xFFF85149)

// =============================================================================
// Backwards-Compatible Legacy Aliases
// =============================================================================
val StudioLightBackground = CobaltLightBackground
val StudioLightSurface = CobaltLightSurface
val StudioLightSurfaceLow = CobaltLightSurfaceLow
val StudioLightSurfaceHigh = CobaltLightSurfaceHigh
val StudioLightOnSurface = CobaltLightOnSurface
val StudioLightOnSurfaceVariant = CobaltLightOnSurfaceVariant
val StudioLightPrimary = CobaltLightPrimary
val StudioLightOnPrimary = CobaltLightOnPrimary
val StudioLightPrimaryContainer = CobaltLightPrimaryContainer
val StudioLightOnPrimaryContainer = CobaltLightOnPrimaryContainer
val StudioLightSecondary = CobaltLightSecondary
val StudioLightOnSecondary = CobaltLightOnSecondary
val StudioLightSecondaryContainer = CobaltLightSecondaryContainer
val StudioLightOnSecondaryContainer = CobaltLightOnSecondaryContainer
val StudioLightTertiary = CobaltLightTertiary
val StudioLightTertiaryContainer = CobaltLightTertiaryContainer
val StudioLightOnTertiaryContainer = CobaltLightOnTertiaryContainer
val StudioLightOutline = CobaltLightOutline
val StudioLightOutlineVariant = CobaltLightOutlineVariant
val StudioLightError = CobaltLightError

val StudioDarkBackground = CobaltDarkBackground
val StudioDarkSurface = CobaltDarkSurface
val StudioDarkSurfaceLow = CobaltDarkSurfaceLow
val StudioDarkSurfaceHigh = CobaltDarkSurfaceHigh
val StudioDarkOnSurface = CobaltDarkOnSurface
val StudioDarkOnSurfaceVariant = CobaltDarkOnSurfaceVariant
val StudioDarkPrimary = CobaltDarkPrimary
val StudioDarkOnPrimary = CobaltDarkOnPrimary
val StudioDarkPrimaryContainer = CobaltDarkPrimaryContainer
val StudioDarkOnPrimaryContainer = CobaltDarkOnPrimaryContainer
val StudioDarkSecondary = CobaltDarkSecondary
val StudioDarkOnSecondary = CobaltDarkOnSecondary
val StudioDarkSecondaryContainer = CobaltDarkSecondaryContainer
val StudioDarkOnSecondaryContainer = CobaltDarkOnSecondaryContainer
val StudioDarkTertiary = CobaltDarkTertiary
val StudioDarkTertiaryContainer = CobaltDarkTertiaryContainer
val StudioDarkOnTertiaryContainer = CobaltDarkOnTertiaryContainer
val StudioDarkOutline = CobaltDarkOutline
val StudioDarkOutlineVariant = CobaltDarkOutlineVariant
val StudioDarkError = CobaltDarkError

val CobaltAccent = Color(0xFF58A6FF)
val CobaltAccentDeep = Color(0xFF2563EB)
val CobaltIceHighlight = Color(0xFF79C0FF)
val CobaltGlassTint = SlateDarkSurface
val ObsidianVoid = SlateDarkCanvas

val FreeBadgeColor = Color(0xFF2563EB)
val FreeBadgeDarkColor = Color(0xFF58A6FF)
val PaidGuardColor = Color(0xFF8B949E)
val CodeSurfaceDark = EditorialCodeSurfaceDark
val CodeSurfaceLight = EditorialCodeSurfaceLight

val BrandAccent = CobaltLightPrimary
val BrandAccentSoft = CobaltDarkPrimary
val BrandHighlight = CobaltDarkPrimary
val BrandInkDark = SlateDarkCanvas
val BrandMatteSlate = SlateDarkSurface
