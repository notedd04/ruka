package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-fidelity artifact thumbnail and adaptive home-shortcut badge renderer.
 * Renders museum-grade 4:3 covers and crisp 192x192 launcher icons using native Android
 * gradients and category-specific vector-style geometry without external bitmaps.
 */
object AioThumbnailPipeline {

    private data class CoverPalette(
        val bgTop: Int,
        val bgBottom: Int,
        val primary: Int,
        val secondary: Int
    )

    private fun paletteFor(category: String, hash: String): CoverPalette {
        val cat = category.uppercase()
        return when {
            cat.contains("GAME") || cat.contains("WORLD") -> CoverPalette(
                0xFF0A0D1C.toInt(), 0xFF141838.toInt(), 0xFF6366F1.toInt(), 0xFF38BDF8.toInt()
            )
            cat.contains("MUSIC") || cat.contains("AUDIO") -> CoverPalette(
                0xFF120B1C.toInt(), 0xFF1F122E.toInt(), 0xFFEC4899.toInt(), 0xFFA855F7.toInt()
            )
            cat.contains("VIDEO") || cat.contains("ANIMATION") || cat.contains("MOTION") -> CoverPalette(
                0xFF0E1320.toInt(), 0xFF17253B.toInt(), 0xFFF97316.toInt(), 0xFFFB7185.toInt()
            )
            cat.contains("THREE_D") || cat.contains("GEOMETRY") || cat.contains("SIMULATION") -> CoverPalette(
                0xFF07161B.toInt(), 0xFF0C2430.toInt(), 0xFF06B6D4.toInt(), 0xFF22D3EE.toInt()
            )
            cat.contains("WEB") || cat.contains("APP") || cat.contains("DASHBOARD") -> CoverPalette(
                0xFF0A141E.toInt(), 0xFF102032.toInt(), 0xFF3B82F6.toInt(), 0xFF10B981.toInt()
            )
            cat.contains("STORY") || cat.contains("NOVEL") || cat.contains("COMIC") -> CoverPalette(
                0xFF171024.toInt(), 0xFF26173A.toInt(), 0xFFF59E0B.toInt(), 0xFFC084FC.toInt()
            )
            else -> {
                val seed = abs(hash.hashCode()) % 3
                when (seed) {
                    0 -> CoverPalette(0xFF0B1320.toInt(), 0xFF132238.toInt(), 0xFF3B82F6.toInt(), 0xFF38BDF8.toInt())
                    1 -> CoverPalette(0xFF120F24.toInt(), 0xFF1E173B.toInt(), 0xFF8B5CF6.toInt(), 0xFFEC4899.toInt())
                    else -> CoverPalette(0xFF081A18.toInt(), 0xFF0E2B27.toInt(), 0xFF10B981.toInt(), 0xFF22D3EE.toInt())
                }
            }
        }
    }

    fun renderAdaptiveCoverBitmap(
        artifactTitle: String,
        category: String,
        contentHash: String,
        width: Int = 640,
        height: Int = 480
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = width.toFloat()
        val h = height.toFloat()
        val pal = paletteFor(category, contentHash)

        // Deep layered background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w, h, pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Ambient radial spotlights
        val glowPrimary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.72f, h * 0.30f, w * 0.55f,
                withAlpha(pal.primary, 98), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(w * 0.72f, h * 0.30f, w * 0.55f, glowPrimary)

        val glowSecondary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.24f, h * 0.72f, w * 0.45f,
                withAlpha(pal.secondary, 72), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(w * 0.24f, h * 0.72f, w * 0.45f, glowSecondary)

        // Subtle architectural grid lines (low opacity, professional drafting feel)
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(Color.WHITE, 14)
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        val step = w / 12f
        var x = step
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += step
        }
        var y = step
        while (y < h) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += step
        }

        // Fine noise dots for paper/film texture (sparse, deterministic from hash)
        val noisePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(Color.WHITE, 22)
            style = Paint.Style.FILL
        }
        val seed = abs(contentHash.hashCode())
        for (i in 0 until 48) {
            val nx = ((seed * (i + 3) * 1103515245 + 12345) ushr 16) % w.toInt()
            val ny = ((seed * (i + 7) * 1664525 + 1013904223) ushr 16) % h.toInt()
            canvas.drawCircle(nx.toFloat(), ny.toFloat(), 1.1f, noisePaint)
        }

        drawCategoryArtworkMotif(canvas, w, h, category, pal)

        // Soft secondary halo ring for depth
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(pal.secondary, 55)
            style = Paint.Style.STROKE
            strokeWidth = (minOf(w, h) * 0.008f).coerceAtLeast(1.5f)
        }
        canvas.drawCircle(w * 0.52f, h * 0.42f, minOf(w, h) * 0.32f, ringPaint)

        // Bottom vignette for legible label typography
        val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, h * 0.48f, 0f, h, Color.TRANSPARENT, withAlpha(0xFF04060D.toInt(), 230), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, h * 0.48f, w, h, scrim)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (w * 0.054f).coerceIn(20f, 36f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setShadowLayer(4f, 0f, 2f, withAlpha(Color.BLACK, 160))
        }
        val cleanTitle = artifactTitle.trim().ifBlank { "AIO Creation" }.take(28)
        canvas.drawText(cleanTitle, w * 0.055f, h * 0.84f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(Color.WHITE, 185)
            textSize = (w * 0.027f).coerceIn(12f, 18f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val cleanCategory = category.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
        canvas.drawText(cleanCategory, w * 0.055f, h * 0.91f, subPaint)

        // Tiny AIO mark
        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(pal.primary, 200)
            textSize = (w * 0.022f).coerceIn(10f, 14f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("AIO", w * 0.94f, h * 0.91f, markPaint)
        return bitmap
    }

    fun renderSquareBadgeBitmap(
        artifactTitle: String,
        category: String,
        contentHash: String,
        size: Int = 192
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val s = size.toFloat()
        val pal = paletteFor(category, contentHash)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, s, s, pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, s, s, bg)

        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                s * 0.35f, s * 0.32f, s * 0.65f,
                withAlpha(pal.primary, 150), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(s * 0.35f, s * 0.32f, s * 0.65f, halo)

        drawCategoryArtworkMotif(canvas, s, s, category, pal)

        val initials = artifactTitle.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "A" }

        val badgeScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(0xFF050814.toInt(), 155)
            style = Paint.Style.FILL
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(pal.secondary, 210)
            style = Paint.Style.STROKE
            strokeWidth = s * 0.025f
        }
        canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.28f, badgeScrim)
        canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.28f, ringPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (initials.length == 1) s * 0.28f else s * 0.22f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val baseline = s * 0.5f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initials, s * 0.5f, baseline, textPaint)
        return out
    }

    private fun drawCategoryArtworkMotif(
        canvas: Canvas,
        w: Float,
        h: Float,
        category: String,
        pal: CoverPalette
    ) {
        val cat = category.uppercase()
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(pal.secondary, 210)
            style = Paint.Style.STROKE
            strokeWidth = (minOf(w, h) * 0.011f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fillAccent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(pal.primary, 145)
            style = Paint.Style.FILL
        }
        val softFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(pal.secondary, 90)
            style = Paint.Style.FILL
        }

        val cx = w * 0.52f
        val cy = h * 0.42f
        val radius = minOf(w, h) * 0.23f

        when {
            cat.contains("MUSIC") || cat.contains("AUDIO") -> {
                // Equalizer bars + subtle waveform arc
                val barCount = 13
                val barW = (w * 0.52f) / (barCount * 1.75f)
                val startX = w * 0.24f
                for (i in 0 until barCount) {
                    val amp = (0.22f + 0.68f * abs(sin((i + 1) * 0.68f + 0.4f))) * radius * 1.55f
                    val bx = startX + i * barW * 1.75f
                    val paint = if (i % 2 == 0) fillAccent else Paint(fillAccent).apply {
                        color = withAlpha(pal.secondary, 175)
                    }
                    canvas.drawRoundRect(
                        bx, cy - amp / 2f, bx + barW, cy + amp / 2f,
                        barW / 2f, barW / 2f, paint
                    )
                }
                // Soft arc behind bars
                canvas.drawArc(
                    cx - radius * 1.35f, cy - radius * 0.9f,
                    cx + radius * 1.35f, cy + radius * 0.9f,
                    200f, 140f, false, stroke
                )
            }
            cat.contains("GAME") || cat.contains("WORLD") || cat.contains("OPEN") -> {
                // Orbit rings + starship chevron
                canvas.drawCircle(cx, cy, radius * 1.22f, stroke)
                canvas.drawCircle(cx, cy, radius * 0.78f, Paint(stroke).apply {
                    color = withAlpha(pal.primary, 120)
                    strokeWidth = stroke.strokeWidth * 0.7f
                })
                val ship = Path().apply {
                    moveTo(cx, cy - radius * 0.92f)
                    lineTo(cx + radius * 0.68f, cy + radius * 0.58f)
                    lineTo(cx, cy + radius * 0.18f)
                    lineTo(cx - radius * 0.68f, cy + radius * 0.58f)
                    close()
                }
                canvas.drawPath(ship, fillAccent)
                canvas.drawPath(ship, stroke)
                // Tiny thruster dots
                canvas.drawCircle(cx - radius * 0.28f, cy + radius * 0.42f, radius * 0.06f, softFill)
                canvas.drawCircle(cx + radius * 0.28f, cy + radius * 0.42f, radius * 0.06f, softFill)
            }
            cat.contains("THREE_D") || cat.contains("GEOMETRY") || cat.contains("SIMULATION") || cat.contains("DATA") -> {
                // Isometric hex + internal spokes
                val poly = Path()
                for (i in 0 until 6) {
                    val angle = Math.toRadians((i * 60 - 90).toDouble())
                    val px = cx + (radius * cos(angle)).toFloat()
                    val py = cy + (radius * sin(angle)).toFloat()
                    if (i == 0) poly.moveTo(px, py) else poly.lineTo(px, py)
                }
                poly.close()
                canvas.drawPath(poly, softFill)
                canvas.drawPath(poly, stroke)
                for (i in 0 until 3) {
                    val angle = Math.toRadians((i * 120 - 30).toDouble())
                    canvas.drawLine(
                        cx, cy,
                        cx + (radius * cos(angle)).toFloat(),
                        cy + (radius * sin(angle)).toFloat(),
                        stroke
                    )
                }
            }
            cat.contains("VIDEO") || cat.contains("ANIMATION") || cat.contains("MOTION") -> {
                // Film-strip frame + play triangle
                val frame = Path().apply {
                    addRoundRect(
                        cx - radius * 1.1f, cy - radius * 0.75f,
                        cx + radius * 1.1f, cy + radius * 0.75f,
                        radius * 0.12f, radius * 0.12f, Path.Direction.CW
                    )
                }
                canvas.drawPath(frame, softFill)
                canvas.drawPath(frame, stroke)
                // Play triangle
                val play = Path().apply {
                    moveTo(cx - radius * 0.28f, cy - radius * 0.38f)
                    lineTo(cx + radius * 0.42f, cy)
                    lineTo(cx - radius * 0.28f, cy + radius * 0.38f)
                    close()
                }
                canvas.drawPath(play, fillAccent)
                canvas.drawPath(play, stroke)
            }
            cat.contains("STORY") || cat.contains("NOVEL") || cat.contains("COMIC") || cat.contains("DOCUMENT") -> {
                // Open book / page spread
                val left = Path().apply {
                    moveTo(cx - radius * 0.15f, cy - radius * 0.85f)
                    lineTo(cx - radius * 1.05f, cy - radius * 0.7f)
                    lineTo(cx - radius * 1.05f, cy + radius * 0.85f)
                    lineTo(cx - radius * 0.15f, cy + radius * 0.7f)
                    close()
                }
                val right = Path().apply {
                    moveTo(cx + radius * 0.15f, cy - radius * 0.85f)
                    lineTo(cx + radius * 1.05f, cy - radius * 0.7f)
                    lineTo(cx + radius * 1.05f, cy + radius * 0.85f)
                    lineTo(cx + radius * 0.15f, cy + radius * 0.7f)
                    close()
                }
                canvas.drawPath(left, softFill)
                canvas.drawPath(right, fillAccent)
                canvas.drawPath(left, stroke)
                canvas.drawPath(right, stroke)
                // Spine
                canvas.drawLine(cx, cy - radius * 0.85f, cx, cy + radius * 0.7f, stroke)
            }
            cat.contains("WEB") || cat.contains("APP") || cat.contains("DASHBOARD") || cat.contains("MINI") -> {
                // Window chrome + content blocks
                val win = Path().apply {
                    addRoundRect(
                        cx - radius * 1.15f, cy - radius * 0.9f,
                        cx + radius * 1.15f, cy + radius * 0.9f,
                        radius * 0.1f, radius * 0.1f, Path.Direction.CW
                    )
                }
                canvas.drawPath(win, softFill)
                canvas.drawPath(win, stroke)
                // Title bar
                canvas.drawRect(
                    cx - radius * 1.15f, cy - radius * 0.9f,
                    cx + radius * 1.15f, cy - radius * 0.55f,
                    fillAccent
                )
                // Content lines
                val linePaint = Paint(stroke).apply { strokeWidth = stroke.strokeWidth * 0.8f }
                for (i in 0 until 3) {
                    val ly = cy - radius * 0.25f + i * radius * 0.32f
                    canvas.drawLine(cx - radius * 0.85f, ly, cx + radius * 0.85f, ly, linePaint)
                }
            }
            else -> {
                // Concentric precision prism + diamond crest
                canvas.drawCircle(cx, cy, radius * 1.12f, stroke)
                canvas.drawCircle(cx, cy, radius * 0.72f, fillAccent)
                val diamond = Path().apply {
                    moveTo(cx, cy - radius * 0.95f)
                    lineTo(cx + radius * 0.95f, cy)
                    lineTo(cx, cy + radius * 0.95f)
                    lineTo(cx - radius * 0.95f, cy)
                    close()
                }
                canvas.drawPath(diamond, stroke)
                // Center accent
                canvas.drawCircle(cx, cy, radius * 0.18f, Paint(fillAccent).apply {
                    color = withAlpha(pal.secondary, 180)
                })
            }
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)

    fun generateThumbnail(context: Context, artifactTitle: String, category: String, contentHash: String): File? {
        return runCatching {
            val dir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val file = File(dir, "thumb_$contentHash.png")
            if (file.exists() && file.length() > 512) return file

            val bitmap = renderAdaptiveCoverBitmap(artifactTitle, category, contentHash, width = 640, height = 480)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 92, out)
            }
            bitmap.recycle()
            file
        }.getOrNull()
    }
}
