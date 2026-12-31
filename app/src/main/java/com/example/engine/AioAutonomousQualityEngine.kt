package com.example.engine

data class QualityGateReport(
    val passesAllGates: Boolean,
    val structuralScore: Float, // 0.0 to 5.0
    val visualScore: Float,
    val issuesFound: List<String>,
    val recommendedFixPrompt: String?,
    val uiEmojiHits: List<String> = emptyList(),
    val inlineSvgIconCount: Int = 0,
    val brokenHandlerCount: Int = 0
)

/**
 * Autonomous quality gate engine enforcing crafted HTML5 UI standards,
 * inline vector SVG iconography (zero emoji-as-UI icons), mobile viewport resilience,
 * and zero broken DOM handlers before artifact finalization.
 */
object AioAutonomousQualityEngine {

    private val UI_CONTAINER_REGEX = Regex(
        """<(?:button|a|nav|header|h[1-4]|label|span|div|li|th|td|p)\b[^>]*>(.*?)</(?:button|a|nav|header|h[1-4]|label|span|div|li|th|td|p)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val TAG_STRIP_REGEX = Regex("""<[^>]+>""")
    private val SCRIPT_STYLE_REGEX = Regex(
        """<script[\s\S]*?</script>|<style[\s\S]*?</style>|<!--[\s\S]*?-->""",
        RegexOption.IGNORE_CASE
    )
    private val SVG_BLOCK_REGEX = Regex("""<svg\b[\s\S]*?</svg>""", RegexOption.IGNORE_CASE)
    private val HTML_EMOJI_ENTITY_REGEX = Regex("""&#(?:x1f[0-9a-f]{3}|12[789]\d{3}|97\d{2}|98\d{2}|99\d{2});""", RegexOption.IGNORE_CASE)
    private val INLINE_HANDLER_REGEX = Regex("""\bon(?:click|change|input|submit|pointerdown|touchstart)\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val EXEMPT_NOTATION_CODEPOINTS = setOf(
        0x2605, 0x2606, // ★ ☆
        0x2660, 0x2661, 0x2662, 0x2663, 0x2664, 0x2665, 0x2666, 0x2667, // ♠ ♡ ♢ ♣ ♤ ♥ ♦ ♧
        0x2669, 0x266A, 0x266B, 0x266C, 0x266D, 0x266E, 0x266F, // ♩ ♪ ♫ ♬ ♭ ♮ ♯
        0x2610, 0x2611, 0x2612, // ☐ ☑ ☒
        0x2680, 0x2681, 0x2682, 0x2683, 0x2684, 0x2685, // ⚀..⚅
        0x2713, 0x2714, 0x2715, 0x2716, 0x2717, 0x2718, // ✓ ✔ ✕ ✖ ✗ ✘
        0x2726, 0x2727, 0x2736 // ✦ ✧ ✶
    )

    /** Detects Unicode emoji glyphs rendered in interactive controls, HUD labels, or visible copy. */
    fun detectUiEmojis(htmlContent: String): List<String> {
        val visibleHtml = htmlContent
            .replace(SCRIPT_STYLE_REGEX, " ")
            .replace(SVG_BLOCK_REGEX, " ")
        val found = LinkedHashSet<String>()

        // Check numeric HTML emoji entities
        HTML_EMOJI_ENTITY_REGEX.findAll(visibleHtml).forEach { m ->
            found.add(m.value)
        }

        // Scan visible UI text and button labels for real Unicode emoji codepoints
        val visibleText = visibleHtml.replace(TAG_STRIP_REGEX, " ")
        var idx = 0
        while (idx < visibleText.length) {
            val cp = Character.codePointAt(visibleText, idx)
            val charCount = Character.charCount(cp)
            if (isUiEmojiCodePoint(cp)) {
                found.add(String(Character.toChars(cp)))
                if (found.size >= 12) break
            }
            idx += charCount
        }
        return found.toList()
    }

    private fun isUiEmojiCodePoint(cp: Int): Boolean {
        if (cp in EXEMPT_NOTATION_CODEPOINTS) return false
        if (cp in 0x2654..0x265F) return false // Chess pieces ♔..♟
        return cp in 0x1F300..0x1FAFF || // Misc Symbols & Pictographs, Emoticons, Transport, Extended Pictographs
            cp in 0x1F1E6..0x1F1FF ||    // Regional flags
            cp in 0x2600..0x26FF ||      // Misc symbols (sun, umbrella, gear/warning/heart etc.)
            cp in 0x2702..0x27B0 ||      // Dingbats (sparkles/stars/check emoji glyphs)
            cp == 0x23F0 || cp == 0x23F1 || cp == 0x23F3 || cp == 0x231A || cp == 0x231B // Watch/timer emojis
    }

    /** Counts inline SVG icons embedded inside visible UI markup. */
    fun countInlineSvgIcons(htmlContent: String): Int {
        val visibleHtml = htmlContent.replace(SCRIPT_STYLE_REGEX, " ")
        return Regex("""<svg\b""", RegexOption.IGNORE_CASE).findAll(visibleHtml).count()
    }

    /** Detects dead inline DOM handlers such as empty calls or `void(0)`. */
    fun detectBrokenHandlers(htmlContent: String): List<String> {
        val broken = mutableListOf<String>()
        INLINE_HANDLER_REGEX.findAll(htmlContent).forEach { m ->
            val expr = m.groupValues[1].trim()
            if (expr.isBlank() || expr.equals("void(0)", true) || expr.equals("javascript:void(0)", true)) {
                broken += "Empty/dead inline event handler: $expr"
            }
        }
        return broken
    }

    private val PLACEHOLDER_COPY_REGEX = Regex(
        """\b(?:lorem ipsum|coming soon|your text here|placeholder text|not implemented yet)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SCRIPT_CONTENT_REGEX = Regex(
        """<script\b[^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )

    fun auditArtifact(htmlContent: String, category: String): QualityGateReport {
        val issues = mutableListOf<String>()
        var structural = 5.0f
        var visual = 5.0f
        val cat = category.lowercase()

        // --- Structural gates ---
        if (!htmlContent.contains("<!DOCTYPE html>", true) && !htmlContent.contains("<html", true)) {
            issues += "Missing standard HTML5 root structure."
            structural -= 1.2f
        }
        if (htmlContent.contains("alert(") || htmlContent.contains("confirm(") || htmlContent.contains("prompt(")) {
            issues += "Contains blocking alert/confirm/prompt modals instead of in-app UI sheets."
            structural -= 0.6f
        }
        if (!htmlContent.contains("viewport", true)) {
            issues += "Missing mobile viewport meta tag."
            structural -= 0.9f
        }
        if (PLACEHOLDER_COPY_REGEX.containsMatchIn(htmlContent)) {
            issues += "Contains placeholder/stub copy (Lorem Ipsum or 'Coming soon')."
            structural -= 1.0f
            visual -= 0.8f
        }
        val uiEmojis = detectUiEmojis(htmlContent)
        if (uiEmojis.isNotEmpty()) {
            issues += "Uses emojis as UI icons (${uiEmojis.take(4).joinToString(" ")}) instead of crisp inline <svg> vector icons."
            visual -= 1.1f
            structural -= 0.4f
        }
        val hasButtons = UI_CONTAINER_REGEX.containsMatchIn(htmlContent) &&
            Regex("""<button\b|role=["']button""", RegexOption.IGNORE_CASE).containsMatchIn(htmlContent)
        val svgIcons = countInlineSvgIcons(htmlContent)
        val editorialPage = cat in listOf("website", "story", "document", "presentation")
        // Quiet editorial/bio pages may use text-only controls; games/apps still need SVG icons
        if (hasButtons && svgIcons == 0 && !editorialPage) {
            issues += "Interactive controls lack crafted inline <svg> vector iconography."
            visual -= 0.7f
        } else if (hasButtons && svgIcons < 2 && !editorialPage && cat !in listOf("document", "story")) {
            visual -= 0.25f
        }
        val brokenHandlers = detectBrokenHandlers(htmlContent)
        if (brokenHandlers.isNotEmpty()) {
            issues += brokenHandlers.first()
            structural -= 0.8f
        }
        val totalScriptChars = SCRIPT_CONTENT_REGEX.findAll(htmlContent)
            .sumOf { it.groupValues[1].trim().length }
        val minScript = when {
            cat in listOf("game", "open_world", "motion", "music") -> 180
            cat in listOf("app", "ai", "geometry", "data_visual") -> 120
            editorialPage -> 40
            else -> 60
        }
        if (hasButtons && totalScriptChars < minScript && cat != "document") {
            issues += "Interactive UI lacks sufficient JavaScript state and event logic (need richer behaviour, not stubs)."
            structural -= 0.9f
        }
        val isMotionCategory = cat in listOf("motion", "animation_motion")
        val hasMotionRuntime = htmlContent.contains("requestAnimationFrame", true) ||
            htmlContent.contains("setAnimationLoop", true) ||
            htmlContent.contains("window.Muse", true) ||
            htmlContent.contains("Muse.", false) ||
            htmlContent.contains("muse-motion", true) ||
            htmlContent.contains("@keyframes", true) ||
            htmlContent.contains(".animate(", true) ||
            htmlContent.contains("<animate", true)

        // Game / animation loop & input heuristics (usability of the playable artifact)
        if (cat in listOf("game", "open_world", "motion", "animation_motion", "simulation")) {
            val hasRaf = if (isMotionCategory) {
                hasMotionRuntime
            } else {
                htmlContent.contains("requestAnimationFrame", true) ||
                    htmlContent.contains("setAnimationLoop", true)
            }
            val hasTouchOrPointer = Regex(
                """\b(?:touchstart|touchmove|pointerdown|pointermove|mousedown|keydown|addEventListener\s*\(\s*['"](?:touch|pointer|key))""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(htmlContent)
            if (!hasRaf) {
                issues += "Missing animation/game loop (requestAnimationFrame, Muse Motion, or CSS/WAAPI keyframes) — scene will feel static."
                structural -= 0.85f
                visual -= 0.4f
            }
            if (!hasTouchOrPointer && !isMotionCategory) {
                issues += "Missing mobile touch/pointer input handlers — unplayable on phone."
                structural -= 0.7f
            }
        }
        val htmlAudit = CodeSyntaxAuditor.auditHtmlGame(htmlContent)
        htmlAudit.issues.filter { it.severity == AuditSeverity.ERROR }.forEach { err ->
            issues += err.message
            structural -= 1.2f
        }
        if (!htmlContent.contains("var(--aio-vh", true) && !htmlContent.contains("100vh", true) && !htmlContent.contains("100dvh", true)) {
            issues += "Missing resilient viewport sizing variables (--aio-vh / 100dvh) for Android WebViews."
            structural -= 0.45f
        }

        // --- Visual / design-quality heuristics ---
        val styleBlockLen = Regex("""<style\b[^>]*>([\s\S]*?)</style>""", RegexOption.IGNORE_CASE)
            .findAll(htmlContent).sumOf { it.groupValues[1].length }
        // Editorial pages and canvas/Muse motion pieces can be intentionally lean in CSS
        val minCss = when {
            cat in listOf("document", "story") -> 120
            isMotionCategory -> 120
            cat in listOf("website", "presentation") -> 180
            else -> 280
        }
        if (styleBlockLen < minCss) {
            issues += "CSS is too sparse for a polished visual surface (need intentional layout, type scale, and spacing)."
            visual -= if (cat in listOf("website", "story", "document", "motion", "animation_motion")) 0.35f else 0.7f
        }
        // Discourage pure generic neon dark gradients without editorial restraint
        val neonHits = Regex(
            """(?:#0[0-9a-f]{5}|#1[0-2][0-9a-f]{4}).*(?:#f[0-9a-f]{5}|#e[0-9a-f]{5}|linear-gradient)""",
            RegexOption.IGNORE_CASE
        ).findAll(htmlContent).count()
        if (neonHits >= 3 && !htmlContent.contains("editorial", true) && cat !in listOf("game", "open_world", "motion", "animation_motion")) {
            visual -= 0.35f
        }
        // Prefer presence of at least one distinctive visual element
        val hasCanvasOrSvgOrThree = htmlContent.contains("<canvas", true) ||
            htmlContent.contains("<svg", true) ||
            htmlContent.contains("three", true) ||
            htmlContent.contains("WebGL", true) ||
            (isMotionCategory && hasMotionRuntime)
        if (!hasCanvasOrSvgOrThree && cat in listOf("game", "open_world", "motion", "animation_motion", "geometry", "music")) {
            issues += "Missing primary visual surface (canvas, SVG art, or motion keyframes)."
            visual -= 0.9f
        }
        // Penalize effortless grey-box / default-geometry aesthetic (user bar: no lazy geometry)
        if (cat in listOf("game", "open_world", "motion", "animation_motion") && hasCanvasOrSvgOrThree) {
            val greyBoxSignals = listOf(
                "MeshBasicMaterial", "BoxGeometry", "PlaneGeometry",
                "#808080", "#888888", "#999999", "fill:gray", "fill:grey",
                "background:#333", "background:#222"
            ).count { htmlContent.contains(it, ignoreCase = true) }
            val hasCharacterOrArt = Regex(
                """(?:sprite|texture|drawImage|fillText|arc\(|quadraticCurve|bezier|gradient|noise|particle)""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(htmlContent)
            if (greyBoxSignals >= 2 && !hasCharacterOrArt) {
                issues += "Looks like effortless default geometry (grey boxes/planes) — need distinctive subjects, palette, or crafted art."
                visual -= 0.85f
            }
        }
        // Typography hierarchy signal
        val headingCount = Regex("""<h[1-3]\b""", RegexOption.IGNORE_CASE).findAll(htmlContent).count()
        if (headingCount == 0 && cat !in listOf("music", "motion", "animation_motion")) {
            visual -= 0.3f
        }

        val finalStructural = structural.coerceIn(1.0f, 5.0f)
        val finalVisual = visual.coerceIn(1.0f, 5.0f)
        // Require both dimensions to clear the bar; empty issues list is ideal but not absolute if scores still high
        val passes = finalStructural >= 4.0f && finalVisual >= 3.8f &&
            issues.none { it.contains("placeholder", true) || it.contains("emoji", true) || it.contains("syntax", true) || it.contains("Missing standard") }

        val fixPrompt = if (!passes && issues.isNotEmpty()) {
            "Refactor this ${category.lowercase()} to resolve quality issues: ${issues.joinToString("; ")}. " +
                "Use Three.js only via bundled importmap or local vendor URLs, avoid JS reserved identifiers, " +
                "replace emojis with authored inline <svg> vector icons, wire every button, deliver a distinctive " +
                "editorial or domain-authentic visual language (avoid generic neon-dark gradients), ensure mobile 360px " +
                "and desktop 1120px responsive grids, and keep safe-area HUD padding. Raise visual density and craft."
        } else null

        return QualityGateReport(
            passesAllGates = passes,
            structuralScore = finalStructural,
            visualScore = finalVisual,
            issuesFound = issues,
            recommendedFixPrompt = fixPrompt,
            uiEmojiHits = uiEmojis,
            inlineSvgIconCount = svgIcons,
            brokenHandlerCount = brokenHandlers.size
        )
    }
}
