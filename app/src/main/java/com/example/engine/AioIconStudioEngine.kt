package com.example.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

enum class AioIconShape(val label: String) {
    SQUIRCLE("Squircle"),
    ROUNDED("Rounded"),
    CIRCLE("Circle")
}

enum class AioIconSymbol(val label: String) {
    MONOGRAM("Initials"),
    MUSIC("Music"),
    GAME("Gamepad"),
    GLOBE("Web"),
    SPARK("Spark"),
    DOC("Doc"),
    CODE("Code")
}

data class AioIconPalettePreset(
    val name: String,
    val startArgb: Int,
    val endArgb: Int,
    val accentArgb: Int
)

data class AioIconDesign(
    val label: String,
    val startArgb: Int,
    val endArgb: Int,
    val accentArgb: Int,
    val shape: AioIconShape = AioIconShape.SQUIRCLE,
    val symbol: AioIconSymbol = AioIconSymbol.MONOGRAM,
    val customBitmapPath: String? = null
)

data class AdaptiveIconBitmaps(
    val background: Bitmap,
    val foreground: Bitmap,
    val legacy: Bitmap
) {
    fun toPngBundle(): AdaptiveIconPngBundle = AdaptiveIconPngBundle(
        bgPng = background.toPngBytes(),
        fgPng = foreground.toPngBytes(),
        legacyPng = legacy.toPngBytes()
    )

    fun recycleAll() {
        runCatching { background.recycle() }
        runCatching { foreground.recycle() }
        runCatching { legacy.recycle() }
    }
}

data class AdaptiveIconPngBundle(
    val bgPng: ByteArray,
    val fgPng: ByteArray,
    val legacyPng: ByteArray
)

private fun Bitmap.toPngBytes(): ByteArray {
    val out = ByteArrayOutputStream()
    compress(Bitmap.CompressFormat.PNG, 100, out)
    return out.toByteArray()
}

/**
 * Generates high-craft adaptive launcher icon layers (`108dp` safe-zone compliant) from creation
 * metadata, CSS palette tokens, or a user-picked foreground image.
 */
object AioIconStudioEngine {

    val presets: List<AioIconPalettePreset> = listOf(
        AioIconPalettePreset("Cobalt Electric", 0xFF1E3A8A.toInt(), 0xFF0EA5E9.toInt(), 0xFFBAE6FD.toInt()),
        AioIconPalettePreset("Ember Sound", 0xFFFF5722.toInt(), 0xFFFF8A65.toInt(), 0xFFFFFFFF.toInt()),
        AioIconPalettePreset("Neon Arcade", 0xFF6D28D9.toInt(), 0xFFEC4899.toInt(), 0xFFF9A8D4.toInt()),
        AioIconPalettePreset("Emerald Utility", 0xFF047857.toInt(), 0xFF10B981.toInt(), 0xFFA7F3D0.toInt()),
        AioIconPalettePreset("Obsidian Gold", 0xFF111827.toInt(), 0xFF374151.toInt(), 0xFFFBBF24.toInt()),
        AioIconPalettePreset("Clean Paper", 0xFFF8FAFC.toInt(), 0xFFE2E8F0.toInt(), 0xFFFF5722.toInt())
    )

    fun autoDesignForCreation(
        title: String,
        category: CreationCategory,
        html: String = ""
    ): AioIconDesign {
        val cleanLabel = title.trim().ifBlank { "AIO App" }.take(28)
        val extracted = extractCssHexColors(html)
        val defaultPreset = when (category) {
            CreationCategory.MUSIC_PLAYER -> presets[1]
            CreationCategory.GAME, CreationCategory.OPEN_WORLD, CreationCategory.SIMULATION -> presets[2]
            CreationCategory.WEBSITE, CreationCategory.DATA_VISUAL, CreationCategory.UTILITY_DASHBOARD -> presets[0]
            CreationCategory.DOCUMENT, CreationCategory.PRESENTATION -> presets[5]
            CreationCategory.MINI_APP, CreationCategory.PRODUCTION_APP -> presets[3]
            else -> presets[abs(cleanLabel.hashCode()) % presets.size]
        }

        val startArgb = extracted.getOrNull(0) ?: defaultPreset.startArgb
        val endArgb = extracted.getOrNull(1) ?: defaultPreset.endArgb
        val accentArgb = if (isColorLight(startArgb) && isColorLight(endArgb)) {
            0xFFFF5722.toInt()
        } else {
            0xFFFFFFFF.toInt()
        }

        val symbol = inferSymbolForConcept("$cleanLabel ${html.take(400)}", category)

        return AioIconDesign(
            label = cleanLabel,
            startArgb = startArgb,
            endArgb = endArgb,
            accentArgb = accentArgb,
            shape = AioIconShape.SQUIRCLE,
            symbol = symbol
        )
    }

    fun inferSymbolForConcept(
        concept: String,
        category: CreationCategory = CreationCategory.MINI_APP
    ): AioIconSymbol {
        val lower = concept.lowercase()
        return when {
            listOf("music", "audio", "synth", "beat", "piano", "drum", "sound", "song", "radio", "podcast").any { it in lower } -> AioIconSymbol.MUSIC
            listOf("game", "arcade", "rpg", "dungeon", "puzzle", "shooter", "platformer", "chess", "racing", "pixel").any { it in lower } -> AioIconSymbol.GAME
            listOf("web", "site", "browser", "portal", "globe", "news", "blog", "landing", "weather", "map", "radar").any { it in lower } -> AioIconSymbol.GLOBE
            listOf("doc", "note", "notes", "journal", "pdf", "deck", "slide", "writer", "book", "flashcard", "study").any { it in lower } -> AioIconSymbol.DOC
            listOf("code", "terminal", "ide", "compiler", "dev", "git", "regex", "json", "script").any { it in lower } -> AioIconSymbol.CODE
            listOf("ai", "spark", "magic", "shader", "motion", "orbit", "galaxy", "studio", "canvas", "draw").any { it in lower } -> AioIconSymbol.SPARK
            else -> when (category) {
                CreationCategory.MUSIC_PLAYER -> AioIconSymbol.MUSIC
                CreationCategory.GAME, CreationCategory.OPEN_WORLD, CreationCategory.SIMULATION -> AioIconSymbol.GAME
                CreationCategory.WEBSITE -> AioIconSymbol.GLOBE
                CreationCategory.DOCUMENT, CreationCategory.PRESENTATION -> AioIconSymbol.DOC
                CreationCategory.AI_PLAYGROUND, CreationCategory.MOTION_GRAPHIC -> AioIconSymbol.SPARK
                CreationCategory.UTILITY_DASHBOARD, CreationCategory.DATA_VISUAL -> AioIconSymbol.CODE
                else -> AioIconSymbol.MONOGRAM
            }
        }
    }

    fun applyCustomConcept(
        current: AioIconDesign,
        concept: String,
        category: CreationCategory
    ): AioIconDesign {
        val trimmed = concept.trim()
        if (trimmed.isBlank()) return current
        val hash = abs(trimmed.lowercase().hashCode())
        val preset = presets[hash % presets.size]
        val sym = inferSymbolForConcept(trimmed, category)
        return current.copy(
            startArgb = preset.startArgb,
            endArgb = preset.endArgb,
            accentArgb = preset.accentArgb,
            symbol = sym,
            customBitmapPath = null
        )
    }

    fun regenerateDesign(
        current: AioIconDesign,
        category: CreationCategory,
        conceptHint: String = "",
        salt: Int = 1
    ): AioIconDesign {
        val nextPreset = presets[(abs(current.label.hashCode()) + salt) % presets.size]
        val shapes = AioIconShape.entries
        val nextShape = shapes[(current.shape.ordinal + 1) % shapes.size]
        val candidateSymbols = buildList {
            if (conceptHint.isNotBlank()) add(inferSymbolForConcept(conceptHint, category))
            add(inferSymbolForConcept(current.label, category))
            add(AioIconSymbol.SPARK)
            add(AioIconSymbol.MONOGRAM)
            add(AioIconSymbol.CODE)
            add(AioIconSymbol.GLOBE)
            add(AioIconSymbol.MUSIC)
            add(AioIconSymbol.DOC)
            add(AioIconSymbol.GAME)
        }.distinct()
        val nextSym = candidateSymbols[salt % candidateSymbols.size]
        return current.copy(
            startArgb = nextPreset.startArgb,
            endArgb = nextPreset.endArgb,
            accentArgb = nextPreset.accentArgb,
            shape = nextShape,
            symbol = nextSym,
            customBitmapPath = null
        )
    }

    fun generateVectorIconSvg(design: AioIconDesign, size: Int = 108): String {
        val startHex = String.format("#%06X", 0xFFFFFF and design.startArgb)
        val endHex = String.format("#%06X", 0xFFFFFF and design.endArgb)
        val accentHex = String.format("#%06X", 0xFFFFFF and design.accentArgb)
        val c = size / 2f
        val rx = when (design.shape) {
            AioIconShape.CIRCLE -> (size * 0.46f).toInt()
            AioIconShape.ROUNDED -> (size * 0.18f).toInt()
            AioIconShape.SQUIRCLE -> (size * 0.25f).toInt()
        }
        val glyph = when (design.symbol) {
            AioIconSymbol.MUSIC -> """<circle cx="${c - 8}" cy="${c + 8}" r="6" fill="$accentHex"/><circle cx="${c + 9}" cy="${c + 5}" r="6" fill="$accentHex"/><path d="M${c - 3} ${c + 8} V${c - 12} L${c + 14} ${c - 15} V${c + 5}" fill="none" stroke="$accentHex" stroke-width="4.5" stroke-linecap="round" stroke-linejoin="round"/>"""
            AioIconSymbol.GAME -> """<rect x="${c - 18}" y="${c - 11}" width="36" height="22" rx="9" fill="none" stroke="$accentHex" stroke-width="4.5"/><path d="M${c - 11} $c H${c - 4} M${c - 7.5f} ${c - 3.5f} V${c + 3.5f}" stroke="$accentHex" stroke-width="4" stroke-linecap="round"/><circle cx="${c + 9}" cy="${c - 3}" r="2.6" fill="$accentHex"/><circle cx="${c + 5}" cy="${c + 3}" r="2.6" fill="$accentHex"/>"""
            AioIconSymbol.GLOBE -> """<circle cx="$c" cy="$c" r="17" fill="none" stroke="$accentHex" stroke-width="4.2"/><ellipse cx="$c" cy="$c" rx="8" ry="17" fill="none" stroke="$accentHex" stroke-width="3.6"/><line x1="${c - 17}" y1="$c" x2="${c + 17}" y2="$c" stroke="$accentHex" stroke-width="3.6"/>"""
            AioIconSymbol.SPARK -> """<path d="M$c ${c - 18} Q$c $c ${c + 18} $c Q$c $c $c ${c + 18} Q$c $c ${c - 18} $c Q$c $c $c ${c - 18} Z" fill="$accentHex"/>"""
            AioIconSymbol.DOC -> """<rect x="${c - 13}" y="${c - 17}" width="26" height="34" rx="4" fill="none" stroke="$accentHex" stroke-width="4.2"/><line x1="${c - 6}" y1="${c - 5}" x2="${c + 6}" y2="${c - 5}" stroke="$accentHex" stroke-width="4" stroke-linecap="round"/><line x1="${c - 6}" y1="${c + 4}" x2="${c + 4}" y2="${c + 4}" stroke="$accentHex" stroke-width="4" stroke-linecap="round"/>"""
            AioIconSymbol.CODE -> """<path d="M${c - 5} ${c - 9} L${c - 14} $c L${c - 5} ${c + 9} M${c + 5} ${c - 9} L${c + 14} $c L${c + 5} ${c + 9}" fill="none" stroke="$accentHex" stroke-width="4.5" stroke-linecap="round" stroke-linejoin="round"/>"""
            AioIconSymbol.MONOGRAM -> {
                val words = design.label.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                val initials = when {
                    words.size >= 2 -> "${words[0].first().uppercaseChar()}${words[1].first().uppercaseChar()}"
                    words.size == 1 -> words[0].take(2).uppercase()
                    else -> "AI"
                }
                """<text x="$c" y="${c + 8}" text-anchor="middle" font-family="sans-serif" font-weight="700" font-size="24" fill="$accentHex">$initials</text>"""
            }
        }
        return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $size $size"><defs><linearGradient id="bg" x1="0%" y1="0%" x2="100%" y2="100%"><stop offset="0%" stop-color="$startHex"/><stop offset="100%" stop-color="$endHex"/></linearGradient></defs><rect x="4" y="4" width="${size - 8}" height="${size - 8}" rx="$rx" fill="url(#bg)"/>$glyph</svg>"""
    }

    fun renderAdaptiveLayers(
        design: AioIconDesign,
        size: Int = 512
    ): AdaptiveIconBitmaps {
        val customBmp = design.customBitmapPath?.let { path ->
            runCatching {
                val f = File(path)
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
            }.getOrNull()
        }

        val bg = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        run {
            val c = Canvas(bg)
            val s = size.toFloat()
            val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, s, s, design.startArgb, design.endArgb, Shader.TileMode.CLAMP)
            }
            c.drawRect(0f, 0f, s, s, grad)
            // Soft ambient top-left glow
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    s * 0.25f,
                    s * 0.22f,
                    s * 0.68f,
                    Color.argb(72, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            c.drawRect(0f, 0f, s, s, glow)
        }

        val fg = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        run {
            val c = Canvas(fg)
            val s = size.toFloat()
            // Keep foreground safely inside 66% adaptive safe zone (padding ~18% on each edge)
            val pad = s * 0.19f
            val safeRect = RectF(pad, pad, s - pad, s - pad)

            if (customBmp != null && !customBmp.isRecycled) {
                val inner = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val ic = Canvas(inner)
                val clipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val maskPath = Path().apply {
                    when (design.shape) {
                        AioIconShape.CIRCLE -> addOval(safeRect, Path.Direction.CW)
                        AioIconShape.ROUNDED -> addRoundRect(safeRect, s * 0.14f, s * 0.14f, Path.Direction.CW)
                        AioIconShape.SQUIRCLE -> addRoundRect(safeRect, s * 0.20f, s * 0.20f, Path.Direction.CW)
                    }
                }
                ic.drawPath(maskPath, clipPaint)
                clipPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                val cropSide = minOf(customBmp.width, customBmp.height)
                val cx = (customBmp.width - cropSide) / 2
                val cy = (customBmp.height - cropSide) / 2
                ic.drawBitmap(customBmp, Rect(cx, cy, cx + cropSide, cy + cropSide), safeRect, clipPaint)
                c.drawBitmap(inner, 0f, 0f, null)
                inner.recycle()
                customBmp.recycle()
            } else {
                drawVectorSymbol(c, design, s)
            }
        }

        val legacy = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        run {
            val c = Canvas(legacy)
            val s = size.toFloat()
            val inset = s * 0.04f
            val bounds = RectF(inset, inset, s - inset, s - inset)
            val mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val mc = Canvas(mask)
            val mPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
            when (design.shape) {
                AioIconShape.CIRCLE -> mc.drawOval(bounds, mPaint)
                AioIconShape.ROUNDED -> mc.drawRoundRect(bounds, s * 0.18f, s * 0.18f, mPaint)
                AioIconShape.SQUIRCLE -> mc.drawRoundRect(bounds, s * 0.25f, s * 0.25f, mPaint)
            }
            val comp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val cc = Canvas(comp)
            cc.drawBitmap(bg, 0f, 0f, null)
            cc.drawBitmap(fg, 0f, 0f, null)

            val outPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawBitmap(mask, 0f, 0f, outPaint)
            outPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            c.drawBitmap(comp, 0f, 0f, outPaint)
            mask.recycle()
            comp.recycle()
        }

        return AdaptiveIconBitmaps(background = bg, foreground = fg, legacy = legacy)
    }

    private fun drawVectorSymbol(c: Canvas, design: AioIconDesign, s: Float) {
        val cx = s * 0.5f
        val cy = s * 0.5f
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = design.accentArgb
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = design.accentArgb
            style = Paint.Style.STROKE
            strokeWidth = s * 0.052f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        // Subtle frosted medallion behind glyph for polish
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isColorLight(design.accentArgb)) Color.argb(38, 255, 255, 255) else Color.argb(26, 0, 0, 0)
        }
        c.drawCircle(cx, cy, s * 0.26f, badgePaint)

        when (design.symbol) {
            AioIconSymbol.MUSIC -> {
                // Crisp eighth-note double stem matching clean Music Studio icons
                c.drawCircle(cx - s * 0.08f, cy + s * 0.09f, s * 0.068f, ink)
                c.drawCircle(cx + s * 0.10f, cy + s * 0.06f, s * 0.068f, ink)
                c.drawLine(cx - s * 0.025f, cy + s * 0.09f, cx - s * 0.025f, cy - s * 0.12f, stroke)
                c.drawLine(cx + s * 0.155f, cy + s * 0.06f, cx + s * 0.155f, cy - s * 0.15f, stroke)
                c.drawLine(cx - s * 0.025f, cy - s * 0.12f, cx + s * 0.155f, cy - s * 0.15f, stroke)
            }
            AioIconSymbol.GAME -> {
                val pad = RectF(cx - s * 0.18f, cy - s * 0.11f, cx + s * 0.18f, cy + s * 0.11f)
                c.drawRoundRect(pad, s * 0.09f, s * 0.09f, stroke)
                c.drawLine(cx - s * 0.10f, cy, cx - s * 0.04f, cy, stroke)
                c.drawLine(cx - s * 0.07f, cy - s * 0.03f, cx - s * 0.07f, cy + s * 0.03f, stroke)
                c.drawCircle(cx + s * 0.09f, cy - s * 0.025f, s * 0.026f, ink)
                c.drawCircle(cx + s * 0.05f, cy + s * 0.025f, s * 0.026f, ink)
            }
            AioIconSymbol.GLOBE -> {
                c.drawCircle(cx, cy, s * 0.17f, stroke)
                c.drawOval(RectF(cx - s * 0.08f, cy - s * 0.17f, cx + s * 0.08f, cy + s * 0.17f), stroke)
                c.drawLine(cx - s * 0.17f, cy, cx + s * 0.17f, cy, stroke)
            }
            AioIconSymbol.SPARK -> {
                val r = s * 0.18f
                val path = Path().apply {
                    moveTo(cx, cy - r)
                    quadTo(cx, cy, cx + r, cy)
                    quadTo(cx, cy, cx, cy + r)
                    quadTo(cx, cy, cx - r, cy)
                    quadTo(cx, cy, cx, cy - r)
                    close()
                }
                c.drawPath(path, ink)
            }
            AioIconSymbol.DOC -> {
                val r = RectF(cx - s * 0.13f, cy - s * 0.17f, cx + s * 0.13f, cy + s * 0.17f)
                c.drawRoundRect(r, s * 0.04f, s * 0.04f, stroke)
                c.drawLine(cx - s * 0.06f, cy - s * 0.05f, cx + s * 0.06f, cy - s * 0.05f, stroke)
                c.drawLine(cx - s * 0.06f, cy + s * 0.04f, cx + s * 0.04f, cy + s * 0.04f, stroke)
            }
            AioIconSymbol.CODE -> {
                val chevron = Path().apply {
                    moveTo(cx - s * 0.05f, cy - s * 0.09f)
                    lineTo(cx - s * 0.14f, cy)
                    lineTo(cx - s * 0.05f, cy + s * 0.09f)
                    moveTo(cx + s * 0.05f, cy - s * 0.09f)
                    lineTo(cx + s * 0.14f, cy)
                    lineTo(cx + s * 0.05f, cy + s * 0.09f)
                }
                c.drawPath(chevron, stroke)
            }
            AioIconSymbol.MONOGRAM -> {
                val words = design.label.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                val initials = when {
                    words.size >= 2 -> "${words[0].first().uppercaseChar()}${words[1].first().uppercaseChar()}"
                    words.size == 1 -> words[0].take(2).uppercase()
                    else -> "AI"
                }
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = design.accentArgb
                    textAlign = Paint.Align.CENTER
                    textSize = s * 0.23f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                c.drawText(initials, cx, baseline, textPaint)
            }
        }
    }

    private fun extractCssHexColors(html: String): List<Int> {
        if (html.isBlank()) return emptyList()
        val head = html.take(4000)
        return Regex("#([0-9a-fA-F]{6})\\b").findAll(head)
            .mapNotNull { m ->
                runCatching { Color.parseColor("#${m.groupValues[1]}") }.getOrNull()
            }
            .filter { c ->
                val lum = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0
                lum in 0.12..0.88
            }
            .distinct()
            .take(2)
            .toList()
    }

    private fun isColorLight(argb: Int): Boolean {
        val lum = (0.299 * Color.red(argb) + 0.587 * Color.green(argb) + 0.114 * Color.blue(argb)) / 255.0
        return lum > 0.62
    }
}
