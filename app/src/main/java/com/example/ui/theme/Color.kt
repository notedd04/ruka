package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// =============================================================================
// 0. Canonical Warm Editorial Parchment + Terracotta Tokens (Claude-Inspired Default)
// =============================================================================
val StoneLightCanvas = Color(0xFFFAF9F5)
val StoneLightSurface = Color(0xFFFFFFFF)
val StoneLightSurfaceLow = Color(0xFFF3F1EC)
val StoneLightSurfaceHigh = Color(0xFFEAE7DF)
val StoneLightHairline = Color(0xFFE2DED6)
val StoneLightOutline = Color(0xFFCBC6BA)
val StoneLightInk = Color(0xFF141413)
val StoneLightMuted = Color(0xFF65635B)
val StoneLightAccent = Color(0xFFB85838)
val StoneLightAccentSoft = Color(0xFFF4E9E3)
val StoneLightDanger = Color(0xFFB23F36)
val StoneLightSuccess = Color(0xFF3A7550)
val StoneLightWarning = Color(0xFF9A6B25)

val StoneDarkCanvas = Color(0xFF1A1A18)
val StoneDarkSurface = Color(0xFF242320)
val StoneDarkSurfaceLow = Color(0xFF201F1D)
val StoneDarkSurfaceHigh = Color(0xFF2E2D29)
val StoneDarkHairline = Color(0xFF35332E)
val StoneDarkOutline = Color(0xFF4A4740)
val StoneDarkInk = Color(0xFFF2EFE9)
val StoneDarkMuted = Color(0xFFA09C92)
val StoneDarkAccent = Color(0xFFD97757)
val StoneDarkAccentSoft = Color(0xFF33231C)
val StoneDarkDanger = Color(0xFFCC665C)
val StoneDarkSuccess = Color(0xFF73A580)
val StoneDarkWarning = Color(0xFFCCA055)

val EditorialGreenLight = StoneLightSuccess
val EditorialGreenDark = StoneDarkSuccess
val EditorialAmberLight = StoneLightWarning
val EditorialAmberDark = StoneDarkWarning

// =============================================================================
// Canonical Warm Charcoal / Parchment Surface Tokens (All Theme Profiles)
// =============================================================================
val SlateDarkCanvas = StoneDarkCanvas
val SlateDarkSurface = StoneDarkSurface
val SlateDarkSurfaceLow = StoneDarkSurfaceLow
val SlateDarkSurfaceElevated = StoneDarkSurfaceHigh
val SlateDarkDivider = StoneDarkHairline
val SlateDarkOutline = StoneDarkOutline
val SlateDarkOnSurface = StoneDarkInk
val SlateDarkOnSurfaceVariant = StoneDarkMuted

val SlateLightCanvas = StoneLightCanvas
val SlateLightSurface = StoneLightSurface
val SlateLightSurfaceLow = StoneLightSurfaceLow
val SlateLightSurfaceElevated = StoneLightSurfaceHigh
val SlateLightDivider = StoneLightHairline
val SlateLightOutline = StoneLightOutline
val SlateLightOnSurface = StoneLightInk
val SlateLightOnSurfaceVariant = StoneLightMuted

// =============================================================================
// 1. Cobalt Obsidian — Electric Cobalt over Obsidian Surfaces
// =============================================================================
val CobaltLightBackground = SlateLightCanvas
val CobaltLightSurface = SlateLightSurface
val CobaltLightSurfaceLow = SlateLightSurfaceLow
val CobaltLightSurfaceHigh = SlateLightSurfaceElevated
val CobaltLightOnSurface = SlateLightOnSurface
val CobaltLightOnSurfaceVariant = SlateLightOnSurfaceVariant
val CobaltLightPrimary = Color(0xFF0284C7)
val CobaltLightOnPrimary = Color(0xFFFFFFFF)
val CobaltLightPrimaryContainer = SlateLightSurfaceElevated
val CobaltLightOnPrimaryContainer = SlateLightOnSurface
val CobaltLightSecondary = Color(0xFF334155)
val CobaltLightOnSecondary = Color(0xFFFFFFFF)
val CobaltLightSecondaryContainer = SlateLightSurfaceLow
val CobaltLightOnSecondaryContainer = SlateLightOnSurface
val CobaltLightTertiary = Color(0xFF2563EB)
val CobaltLightTertiaryContainer = SlateLightSurfaceLow
val CobaltLightOnTertiaryContainer = SlateLightOnSurface
val CobaltLightOutline = SlateLightOutline
val CobaltLightOutlineVariant = SlateLightDivider
val CobaltLightError = Color(0xFFDC2626)

val CobaltDarkBackground = SlateDarkCanvas
val CobaltDarkSurface = SlateDarkSurface
val CobaltDarkSurfaceLow = SlateDarkSurfaceLow
val CobaltDarkSurfaceHigh = SlateDarkSurfaceElevated
val CobaltDarkOnSurface = SlateDarkOnSurface
val CobaltDarkOnSurfaceVariant = SlateDarkOnSurfaceVariant
val CobaltDarkPrimary = Color(0xFF38BDF8)
val CobaltDarkOnPrimary = Color(0xFF080A0D)
val CobaltDarkPrimaryContainer = SlateDarkSurfaceElevated
val CobaltDarkOnPrimaryContainer = SlateDarkOnSurface
val CobaltDarkSecondary = Color(0xFFCBD5E1)
val CobaltDarkOnSecondary = SlateDarkCanvas
val CobaltDarkSecondaryContainer = SlateDarkSurfaceElevated
val CobaltDarkOnSecondaryContainer = SlateDarkOnSurface
val CobaltDarkTertiary = Color(0xFF60A5FA)
val CobaltDarkTertiaryContainer = SlateDarkSurfaceElevated
val CobaltDarkOnTertiaryContainer = SlateDarkOnSurface
val CobaltDarkOutline = SlateDarkOutline
val CobaltDarkOutlineVariant = SlateDarkDivider
val CobaltDarkError = Color(0xFFF85149)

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
val ArcticLightPrimary = Color(0xFF0891B2)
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
val ArcticDarkPrimary = Color(0xFF22D3EE)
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
val CodeSurfaceDark = SlateDarkCanvas
val CodeSurfaceLight = SlateDarkSurface

val BrandAccent = CobaltAccentDeep
val BrandAccentSoft = CobaltAccent
val BrandHighlight = CobaltIceHighlight
val BrandInkDark = SlateDarkCanvas
val BrandMatteSlate = SlateDarkSurface
