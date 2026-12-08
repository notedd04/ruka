package com.example.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Turns one or two accent colours into a complete, accessible token set, so every creation can
 * have its own look without the author doing colour maths.
 *
 *     @palette #FF5A36 #FFC857 dark warm
 *
 * Guarantees (checked over thousands of random accents in docs/aio_kit/palette_check.py):
 * body text >= 12:1 on the background, muted text >= 4.6:1, accents >= 3.2:1, and the colour used
 * on top of an accent chosen for best contrast.
 */
object AioPalette {
    private class Hsl(val h: Double, val s: Double, val l: Double)

    private val HEX = Regex("#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{3})\\b")
    private const val NEAR_BLACK = "#050508"

    /** CSS custom-property declarations for [spec], or null when it has no hex colour. */
    fun fromSpec(spec: String): String? {
        val hexes = HEX.findAll(spec).map { it.value }.toList()
        if (hexes.isEmpty()) return null
        val words = spec.lowercase().split(Regex("[\\s,]+"))
        val dark = !words.contains("light")
        val temp = listOf("warm", "cool", "neutral").firstOrNull { it in words } ?: "tint"
        val p = derive(hexes[0], hexes.getOrNull(1), dark, temp)
        return "color-scheme:" + (if (dark) "dark" else "light") +
            ";--bg:" + p.getValue("bg") + ";--surface:" + p.getValue("surface") + ";--surface2:" + p.getValue("surface2") +
            ";--line:" + p.getValue("line") + ";--text:" + p.getValue("text") + ";--muted:" + p.getValue("muted") +
            ";--cobalt:" + p.getValue("accent") + ";--ice:" + p.getValue("accent2") +
            ";--accent:" + p.getValue("accent") + ";--accent2:" + p.getValue("accent2") + ";--on-accent:" + p.getValue("on")
    }

    fun derive(accent: String, accent2: String?, dark: Boolean, temp: String): Map<String, String> {
        val a = toHsl(accent)
        val s = a.s.coerceIn(0.35, 0.95)
        val nh = when (temp) { "warm" -> 28.0; "cool" -> 220.0; else -> a.h }
        val ns = if (temp == "neutral") 0.03 else if (dark) 0.22 else 0.30
        val bg: String; val surface: String; val surface2: String; val line: String
        val text: String; val muted: String; val dir: Double; val accentL: Double
        if (dark) {
            bg = fromHsl(nh, ns * 0.9, 0.07); surface = fromHsl(nh, ns, 0.105); surface2 = fromHsl(nh, ns, 0.15); line = fromHsl(nh, ns, 0.24)
            text = fit(nh, min(ns, 0.25), 0.93, bg, 12.0, 1.0); muted = fit(nh, min(ns, 0.2), 0.64, bg, 4.6, 1.0)
            dir = 1.0; accentL = a.l.coerceIn(0.5, 0.72)
        } else {
            bg = fromHsl(nh, ns * 0.6, 0.975); surface = fromHsl(nh, ns * 0.3, 0.995); surface2 = fromHsl(nh, ns * 0.8, 0.94); line = fromHsl(nh, ns * 0.8, 0.85)
            text = fit(nh, ns, 0.12, bg, 12.0, -1.0); muted = fit(nh, min(ns, 0.2), 0.40, bg, 4.6, -1.0)
            dir = -1.0; accentL = a.l.coerceIn(0.32, 0.55)
        }
        val acc = fit(a.h, s, accentL, bg, 3.2, dir)
        val acc2 = if (accent2 != null) {
            val b = toHsl(accent2)
            fit(b.h, b.s.coerceIn(0.3, 0.95), b.l.coerceIn(0.3, 0.78), bg, 3.2, dir)
        } else {
            fit(a.h + 35.0, s, (toHsl(acc).l + (if (dark) 0.08 else -0.06)).coerceIn(0.3, 0.8), bg, 3.2, dir)
        }
        val on = if (contrast("#FFFFFF", acc) >= contrast(NEAR_BLACK, acc)) "#FFFFFF" else NEAR_BLACK
        return mapOf(
            "bg" to bg, "surface" to surface, "surface2" to surface2, "line" to line,
            "text" to text, "muted" to muted, "accent" to acc, "accent2" to acc2, "on" to on
        )
    }

    private fun fit(h: Double, s: Double, l0: Double, bg: String, need: Double, dir: Double): String {
        var l = l0
        repeat(60) {
            val hex = fromHsl(h, s, l)
            if (contrast(hex, bg) >= need) return hex
            l += dir * 0.015
            if (l <= 0.0 || l >= 1.0) return fromHsl(h, s, l.coerceIn(0.0, 1.0))
        }
        return fromHsl(h, s, l.coerceIn(0.0, 1.0))
    }

    private fun rgb(hex: String): DoubleArray {
        var h = hex.removePrefix("#")
        if (h.length == 3) h = h.map { "$it$it" }.joinToString("")
        return doubleArrayOf(
            h.substring(0, 2).toInt(16) / 255.0,
            h.substring(2, 4).toInt(16) / 255.0,
            h.substring(4, 6).toInt(16) / 255.0
        )
    }

    private fun toHsl(hex: String): Hsl {
        val (r, g, b) = rgb(hex).let { Triple(it[0], it[1], it[2]) }
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        val l = (mx + mn) / 2.0
        if (mx == mn) return Hsl(0.0, 0.0, l)
        val d = mx - mn
        val s = if (l <= 0.5) d / (mx + mn) else d / (2.0 - mx - mn)
        val rc = (mx - r) / d; val gc = (mx - g) / d; val bc = (mx - b) / d
        var h = when (mx) { r -> bc - gc; g -> 2.0 + rc - bc; else -> 4.0 + gc - rc }
        h = (h / 6.0) % 1.0
        if (h < 0) h += 1.0
        return Hsl(h * 360.0, s, l)
    }

    private fun fromHsl(h: Double, s: Double, l: Double): String {
        val hh = (((h % 360.0) + 360.0) % 360.0) / 360.0
        val ll = l.coerceIn(0.0, 1.0); val ss = s.coerceIn(0.0, 1.0)
        if (ss == 0.0) return hex(ll, ll, ll)
        val m2 = if (ll <= 0.5) ll * (1.0 + ss) else ll + ss - ll * ss
        val m1 = 2.0 * ll - m2
        fun v(hue: Double): Double {
            var x = hue % 1.0
            if (x < 0) x += 1.0
            return when {
                x < 1.0 / 6.0 -> m1 + (m2 - m1) * x * 6.0
                x < 0.5 -> m2
                x < 2.0 / 3.0 -> m1 + (m2 - m1) * (2.0 / 3.0 - x) * 6.0
                else -> m1
            }
        }
        return hex(v(hh + 1.0 / 3.0), v(hh), v(hh - 1.0 / 3.0))
    }

    private fun hex(r: Double, g: Double, b: Double): String {
        fun c(v: Double) = (v.coerceIn(0.0, 1.0) * 255.0).roundToInt().toString(16).padStart(2, '0').uppercase()
        return "#" + c(r) + c(g) + c(b)
    }

    private fun luminance(hex: String): Double {
        fun f(c: Double) = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        val c = rgb(hex)
        return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2])
    }

    fun contrast(a: String, b: String): Double {
        val x = luminance(a); val y = luminance(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

}
