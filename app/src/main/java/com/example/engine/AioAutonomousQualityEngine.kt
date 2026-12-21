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
    private val HTML_EMOJI_ENTITY_REGEX = Regex("""&#(?:x1f[0-9a-f]{3}|12[789]\d{3}|97\d{2}|98\d{2}|99\d{2});""", RegexOption.IGNORE_CASE)
    private val INLINE_HANDLER_REGEX = Regex("""\bon(?:click|change|input|submit|pointerdown|touchstart)\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)

    /** Detects Unicode emoji glyphs rendered in interactive controls, HUD labels, or visible copy. */
    fun detectUiEmojis(htmlContent: String): List<String> {
        val visibleHtml = htmlContent.replace(SCRIPT_STYLE_REGEX, " ")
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
        var score = 5.0f

        if (!htmlContent.contains("<!DOCTYPE html>", true) && !htmlContent.contains("<html", true)) {
            issues += "Missing standard HTML5 root structure."
            score -= 1.0f
        }
        if (htmlContent.contains("alert(") || htmlContent.contains("confirm(") || htmlContent.contains("prompt(")) {
            issues += "Contains blocking alert/confirm/prompt modals instead of in-app UI sheets."
            score -= 0.5f
        }
        if (!htmlContent.contains("viewport", true)) {
            issues += "Missing mobile viewport meta tag."
            score -= 0.8f
        }
        if (PLACEHOLDER_COPY_REGEX.containsMatchIn(htmlContent)) {
            issues += "Contains placeholder/stub copy (Lorem Ipsum or 'Coming soon')."
            score -= 0.7f
        }
        val uiEmojis = detectUiEmojis(htmlContent)
        if (uiEmojis.isNotEmpty()) {
            issues += "Uses emojis as UI icons (${uiEmojis.take(4).joinToString(" ")}) instead of crisp inline <svg> vector icons."
            score -= 0.9f
        }
        val hasButtons = UI_CONTAINER_REGEX.containsMatchIn(htmlContent) &&
            Regex("""<button\b|role=["']button""", RegexOption.IGNORE_CASE).containsMatchIn(htmlContent)
        val svgIcons = countInlineSvgIcons(htmlContent)
        if (hasButtons && svgIcons == 0) {
            issues += "Interactive controls lack crafted inline <svg> vector iconography."
            score -= 0.45f
        }
        val brokenHandlers = detectBrokenHandlers(htmlContent)
        if (brokenHandlers.isNotEmpty()) {
            issues += brokenHandlers.first()
            score -= 0.7f
        }
        val totalScriptChars = SCRIPT_CONTENT_REGEX.findAll(htmlContent)
            .sumOf { it.groupValues[1].trim().length }
        if (hasButtons && totalScriptChars < 60 && !category.equals("document", true)) {
            issues += "Interactive UI controls lack wired JavaScript state and event logic."
            score -= 0.8f
        }
        val htmlAudit = CodeSyntaxAuditor.auditHtmlGame(htmlContent)
        htmlAudit.issues.filter { it.severity == AuditSeverity.ERROR }.forEach { err ->
            issues += err.message
            score -= 1.1f
        }
        if (!htmlContent.contains("var(--aio-vh", true) && !htmlContent.contains("100vh", true) && !htmlContent.contains("100dvh", true)) {
            issues += "Missing resilient viewport sizing variables (--aio-vh / 100dvh) for Android WebViews."
            score -= 0.4f
        }

        val finalScore = score.coerceIn(1.0f, 5.0f)
        val passes = finalScore >= 4.0f && issues.isEmpty()

        val fixPrompt = if (!passes && issues.isNotEmpty()) {
            "Refactor this ${category.lowercase()} to resolve quality issues: ${issues.joinToString("; ")}. Use Three.js only via bundled importmap or local vendor URLs, avoid JS reserved identifiers, replace emojis with authored inline <svg> vector icons, wire every button and desktop 1120px / mobile 360px responsive grid cleanly, and keep safe-area HUD padding."
        } else null

        return QualityGateReport(
            passesAllGates = passes,
            structuralScore = finalScore,
            visualScore = finalScore,
            issuesFound = issues,
            recommendedFixPrompt = fixPrompt,
            uiEmojiHits = uiEmojis,
            inlineSvgIconCount = svgIcons,
            brokenHandlerCount = brokenHandlers.size
        )
    }
}
