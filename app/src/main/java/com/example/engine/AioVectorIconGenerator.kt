package com.example.engine

import kotlin.math.abs

/**
 * Procedural domain-aware SVG & CSS vector icon generator.
 * Produces crisp, minimal 24x24 geometric vector icons tailored to the prompt/name
 * instead of hardcoded placeholder glyphs.
 */
object AioVectorIconGenerator {

    private data class IconTheme(
        val id: String,
        val keywords: List<String>,
        val startColor: String,
        val endColor: String,
        val paths: String
    )

    private val THEMES = listOf(
        IconTheme(
            id = "solar",
            keywords = listOf("sun", "solar", "star", "helios", "corona", "flare"),
            startColor = "#F59E0B",
            endColor = "#EF4444",
            paths = """
                <circle cx="12" cy="12" r="4.2" fill="#FFFFFF" fill-opacity="0.95" stroke="none" />
                <path d="M12 3.2v2.1M12 18.7v2.1M3.2 12h2.1M18.7 12h2.1M5.8 5.8l1.5 1.5M16.7 16.7l1.5 1.5M18.2 5.8l-1.5 1.5M7.3 16.7l-1.5 1.5" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round" />
            """.trimIndent()
        ),
        IconTheme(
            id = "cosmos",
            keywords = listOf("universe", "cosmos", "planet", "orbit", "galaxy", "nebula", "space", "saturn", "black hole", "astro"),
            startColor = "#3B82F6",
            endColor = "#6366F1",
            paths = """
                <circle cx="12" cy="12" r="4.2" fill="#FFFFFF" fill-opacity="0.92" stroke="none" />
                <ellipse cx="12" cy="12" rx="8.6" ry="3.2" transform="rotate(-24 12 12)" fill="none" stroke="#FFFFFF" stroke-width="1.8" />
                <circle cx="18.2" cy="7.3" r="1.2" fill="#FDE68A" stroke="none" />
            """.trimIndent()
        ),
        IconTheme(
            id = "rocket",
            keywords = listOf("rocket", "launch", "ship", "spacecraft", "thruster", "mission", "deploy", "publish"),
            startColor = "#0EA5E9",
            endColor = "#2563EB",
            paths = """
                <path d="M12 3.5c2.7 2.2 4 5.4 4 9.1L12 16l-4-3.4c0-3.7 1.3-6.9 4-9.1z" fill="#FFFFFF" fill-opacity="0.92" stroke="none" />
                <path d="M8 12.6L5.5 15l2.8.8M16 12.6L18.5 15l-2.8.8M10.4 17.6L12 20.6l1.6-3" fill="none" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
                <circle cx="12" cy="9.5" r="1.2" fill="#2563EB" stroke="none" />
            """.trimIndent()
        ),
        IconTheme(
            id = "music",
            keywords = listOf("music", "audio", "song", "player", "sound", "synth", "daw", "beat", "note", "melody", "wave", "album"),
            startColor = "#EC4899",
            endColor = "#8B5CF6",
            paths = """
                <path d="M9.5 16.5V7.2l8-1.7v9.2" fill="none" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
                <circle cx="7.4" cy="16.8" r="2.2" fill="#FFFFFF" stroke="none" />
                <circle cx="15.4" cy="15" r="2.2" fill="#FFFFFF" stroke="none" />
            """.trimIndent()
        ),
        IconTheme(
            id = "engine",
            keywords = listOf("engine", "gear", "cog", "settings", "editor", "studio", "build", "config", "ecs", "tool", "wrench"),
            startColor = "#475569",
            endColor = "#0F766E",
            paths = """
                <circle cx="12" cy="12" r="3" fill="none" stroke="#FFFFFF" stroke-width="2" />
                <path d="M12 4.5v2M12 17.5v2M4.5 12h2M17.5 12h2M6.7 6.7l1.4 1.4M15.9 15.9l1.4 1.4M17.3 6.7l-1.4 1.4M8.1 15.9l-1.4 1.4" stroke="#FFFFFF" stroke-width="2.1" stroke-linecap="round" />
                <circle cx="12" cy="12" r="5.6" fill="none" stroke="#FFFFFF" stroke-opacity="0.35" stroke-width="1.2" />
            """.trimIndent()
        ),
        IconTheme(
            id = "game",
            keywords = listOf("game", "play", "arcade", "controller", "gamepad", "level", "quest", "rpg", "platformer", "joystick"),
            startColor = "#10B981",
            endColor = "#0284C7",
            paths = """
                <rect x="4" y="7.5" width="16" height="9" rx="4.5" fill="none" stroke="#FFFFFF" stroke-width="1.9" />
                <path d="M8.5 10.2v3.6M6.7 12h3.6" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round" />
                <circle cx="15.2" cy="11.1" r="1" fill="#FFFFFF" stroke="none" />
                <circle cx="17.1" cy="12.9" r="1" fill="#FFFFFF" stroke="none" />
            """.trimIndent()
        ),
        IconTheme(
            id = "shield",
            keywords = listOf("shield", "security", "lock", "safe", "auth", "guard", "privacy", "vault", "protect"),
            startColor = "#0F766E",
            endColor = "#1D4ED8",
            paths = """
                <path d="M12 3.8L18.5 6.4v4.8c0 4-2.7 7.4-6.5 9-3.8-1.6-6.5-5-6.5-9V6.4L12 3.8z" fill="none" stroke="#FFFFFF" stroke-width="1.9" stroke-linejoin="round" />
                <path d="M9.4 12l1.8 1.8 3.6-3.7" fill="none" stroke="#FFFFFF" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" />
            """.trimIndent()
        ),
        IconTheme(
            id = "bolt",
            keywords = listOf("bolt", "flash", "lightning", "power", "energy", "fast", "speed", "boost", "electric", "spark"),
            startColor = "#F59E0B",
            endColor = "#EA580C",
            paths = """
                <path d="M13.2 3.5L6.5 13h5l-0.7 7.5 6.7-9.5h-5l0.7-7.5z" fill="#FFFFFF" fill-opacity="0.95" stroke="none" />
            """.trimIndent()
        ),
        IconTheme(
            id = "code",
            keywords = listOf("code", "terminal", "shell", "dev", "script", "api", "console", "debug", "git", "file"),
            startColor = "#334155",
            endColor = "#4F46E5",
            paths = """
                <path d="M9 8.5L5.5 12 9 15.5M15 8.5L18.5 12 15 15.5M13.2 6.8l-2.4 10.4" fill="none" stroke="#FFFFFF" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" />
            """.trimIndent()
        ),
        IconTheme(
            id = "chart",
            keywords = listOf("chart", "analytics", "graph", "stats", "budget", "finance", "metric", "report", "dashboard"),
            startColor = "#14B8A6",
            endColor = "#2563EB",
            paths = """
                <path d="M5.5 18.5h13" stroke="#FFFFFF" stroke-opacity="0.7" stroke-width="1.6" stroke-linecap="round" />
                <rect x="6.5" y="12.5" width="2.6" height="4.8" rx="0.8" fill="#FFFFFF" stroke="none" />
                <rect x="10.7" y="9" width="2.6" height="8.3" rx="0.8" fill="#FFFFFF" stroke="none" />
                <rect x="14.9" y="6" width="2.6" height="11.3" rx="0.8" fill="#FFFFFF" stroke="none" />
            """.trimIndent()
        ),
        IconTheme(
            id = "clock",
            keywords = listOf("clock", "alarm", "timer", "time", "schedule", "calendar", "reminder", "watch"),
            startColor = "#0284C7",
            endColor = "#4338CA",
            paths = """
                <circle cx="12" cy="12" r="7.2" fill="none" stroke="#FFFFFF" stroke-width="1.9" />
                <path d="M12 7.8v4.5l3 1.8" fill="none" stroke="#FFFFFF" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" />
            """.trimIndent()
        ),
        IconTheme(
            id = "compass",
            keywords = listOf("compass", "map", "navigate", "explore", "atlas", "world", "travel", "radar"),
            startColor = "#059669",
            endColor = "#0E7490",
            paths = """
                <circle cx="12" cy="12" r="7.2" fill="none" stroke="#FFFFFF" stroke-width="1.9" />
                <path d="M14.8 9.2l-1.7 4.2-4.2 1.7 1.7-4.2 4.2-1.7z" fill="#FFFFFF" stroke="none" />
            """.trimIndent()
        ),
        IconTheme(
            id = "heart",
            keywords = listOf("heart", "health", "fitness", "workout", "habit", "care", "pulse", "wellness"),
            startColor = "#F43F5E",
            endColor = "#DB2777",
            paths = """
                <path d="M12 18.8s-6.5-4.1-6.5-8.7a3.6 3.6 0 0 1 6.5-2.1 3.6 3.6 0 0 1 6.5 2.1c0 4.6-6.5 8.7-6.5 8.7z" fill="#FFFFFF" fill-opacity="0.93" stroke="none" />
            """.trimIndent()
        ),
        IconTheme(
            id = "folder",
            keywords = listOf("folder", "archive", "library", "asset", "storage", "box", "pack", "docs"),
            startColor = "#6366F1",
            endColor = "#0EA5E9",
            paths = """
                <path d="M4.5 7.5a1.8 1.8 0 0 1 1.8-1.8h3.7l1.8 1.9h5.9a1.8 1.8 0 0 1 1.8 1.8v7.1a1.8 1.8 0 0 1-1.8 1.8H6.3a1.8 1.8 0 0 1-1.8-1.8V7.5z" fill="none" stroke="#FFFFFF" stroke-width="1.9" stroke-linejoin="round" />
            """.trimIndent()
        )
    )

    private val FALLBACK_THEME = IconTheme(
        id = "spark",
        keywords = emptyList(),
        startColor = "#3B82F6",
        endColor = "#8B5CF6",
        paths = """
            <path d="M12 4l1.9 5.4L19.3 11l-5.4 1.9L12 18.3l-1.9-5.4L4.7 11l5.4-1.6L12 4z" fill="#FFFFFF" fill-opacity="0.95" stroke="none" />
            <circle cx="17.8" cy="6.2" r="1.1" fill="#FDE68A" stroke="none" />
        """.trimIndent()
    )

    private val PALETTE_OVERRIDES = mapOf(
        "red" to ("#EF4444" to "#991B1B"),
        "crimson" to ("#E11D48" to "#881337"),
        "orange" to ("#F97316" to "#C2410C"),
        "amber" to ("#F59E0B" to "#B45309"),
        "gold" to ("#FACC15" to "#B45309"),
        "green" to ("#10B981" to "#047857"),
        "emerald" to ("#10B981" to "#065F46"),
        "teal" to ("#14B8A6" to "#0F766E"),
        "cyan" to ("#06B6D4" to "#0369A1"),
        "blue" to ("#3B82F6" to "#1D4ED8"),
        "indigo" to ("#6366F1" to "#3730A3"),
        "violet" to ("#8B5CF6" to "#5B21B6"),
        "purple" to ("#A855F7" to "#6B21A8"),
        "pink" to ("#EC4899" to "#BE185D"),
        "dark" to ("#334155" to "#0F172A"),
        "slate" to ("#475569" to "#1E293B")
    )

    fun generate(
        name: String,
        type: String,
        style: String,
        size: String,
        prompt: String
    ): String {
        val safeName = sanitizeId(name.ifBlank { "app_icon" })
        val combined = "${name.lowercase()} ${prompt.lowercase()} ${style.lowercase()}"
        val theme = THEMES.firstOrNull { t -> t.keywords.any { kw -> combined.contains(kw) } }
            ?: run {
                val deterministicIdx = abs(combined.hashCode()) % (THEMES.size + 1)
                if (deterministicIdx == THEMES.size) FALLBACK_THEME else THEMES[deterministicIdx]
            }
        val (startCol, endCol) = PALETTE_OVERRIDES.entries
            .firstOrNull { (k, _) -> Regex("\\b$k\\b").containsMatchIn(combined) }
            ?.value
            ?: (theme.startColor to theme.endColor)

        val normalizedSize = sanitizeSize(size)
        val isMinimal = style.contains("minimal", ignoreCase = true) ||
            style.contains("outline", ignoreCase = true) ||
            style.contains("mono", ignoreCase = true)
        val gradId = "grad_${safeName}_${theme.id}"

        return if (type.equals("css", ignoreCase = true)) {
            val bg = if (isMinimal) "rgba(255,255,255,0.08)" else "linear-gradient(135deg, $startCol, $endCol)"
            val border = if (isMinimal) "1px solid $startCol" else "1px solid rgba(255,255,255,0.22)"
            """
            /* Vector Icon Badge: $safeName (${theme.id}, $style, $normalizedSize) */
            .$safeName {
                width: $normalizedSize;
                height: $normalizedSize;
                display: inline-flex;
                align-items: center;
                justify-content: center;
                background: $bg;
                border: $border;
                border-radius: 26%;
                box-shadow: 0 6px 18px rgba(0,0,0,0.22);
                color: ${if (isMinimal) startCol else "#FFFFFF"};
            }
            """.trimIndent()
        } else {
            val bgRect = if (isMinimal) {
                """<rect x="1" y="1" width="22" height="22" rx="6" fill="none" stroke="url(#$gradId)" stroke-width="1.6" />"""
            } else {
                """<rect width="24" height="24" rx="6" fill="url(#$gradId)" />"""
            }
            val iconMarkup = if (isMinimal) {
                theme.paths.replace("#FFFFFF", startCol)
            } else {
                theme.paths
            }
            """
            <svg xmlns="http://www.w3.org/2000/svg" width="$normalizedSize" height="$normalizedSize" viewBox="0 0 24 24" role="img" aria-label="$safeName" class="aio-vector-icon $safeName" data-motif="${theme.id}">
              <defs>
                <linearGradient id="$gradId" x1="0%" y1="0%" x2="100%" y2="100%">
                  <stop offset="0%" stop-color="$startCol" />
                  <stop offset="100%" stop-color="$endCol" />
                </linearGradient>
              </defs>
              $bgRect
              $iconMarkup
            </svg>
            """.trimIndent()
        }
    }

    private fun sanitizeId(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_-]+"), "_").trim('_').ifBlank { "app_icon" }.take(32)

    private fun sanitizeSize(raw: String): String {
        val clean = raw.trim()
        return if (Regex("""^\d+(?:\.\d+)?(?:px|dp|rem|em|%)?$""").matches(clean)) clean else "48px"
    }
}
