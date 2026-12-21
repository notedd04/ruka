package com.example.engine

enum class StudioTier(val label: String) {
    PROTOTYPE("Prototype"), WORKING("Working"), POLISHED("Polished"), STUDIO("Studio")
}

enum class GapSeverity { MUST, SHOULD, NICE }

data class StudioGap(
    val domain: String,
    val severity: GapSeverity,
    val title: String,
    val why: String,
    val fix: String
)

/** Dimensional 1.0–5.0 quality scorecard mapped to Universal Artifact Quality Standard §2. */
data class QualityRubricScore(
    val functionalCompleteness: Float,
    val visualCraft: Float,
    val interactiveResponsiveness: Float,
    val structuralCoherence: Float
) {
    val averageScore: Float
        get() = (functionalCompleteness + visualCraft + interactiveResponsiveness + structuralCoherence) / 4f

    val minDimension: Float
        get() = minOf(functionalCompleteness, visualCraft, interactiveResponsiveness, structuralCoherence)

    val meetsReleaseGate: Boolean
        get() = averageScore >= 4.2f && minDimension >= 3.5f
}

data class StudioBarReport(
    val profile: String,
    val score: Int,
    val tier: StudioTier,
    val domains: Map<String, Int?>,
    val gaps: List<StudioGap>,
    val skipped: List<String>,
    val rubric: QualityRubricScore = QualityRubricScore(4.2f, 4.2f, 4.2f, 4.2f)
) {
    /** One short line for the creation card: what is missing, most important first. */
    fun headline(): String {
        val top = gaps.filter { it.severity != GapSeverity.NICE }.take(2).map { it.title }
        return if (top.isEmpty()) "Nothing important missing." else "Missing: " + top.joinToString(", ") + "."
    }
}

/**
 * The Studio Bar: grades a creation against what a shipped product of its kind has, and says
 * what is missing. It adapts to the kind (a calculator is not asked for a title screen, a game
 * is) and only judges what applies. Rules and thresholds were tuned on fixtures in
 * docs/aio_studio_bar (a deliberately bad game scores Prototype 11; the shipped templates and
 * examples score Polished or Studio).
 */
object AioStudioBar {
    private val GAME_CATEGORIES = setOf(CreationCategory.GAME, CreationCategory.OPEN_WORLD)

    fun profileOf(category: CreationCategory): String = when {
        category in GAME_CATEGORIES -> "game"
        category == CreationCategory.VISUAL_NOVEL -> "story"
        category == CreationCategory.MUSIC_PLAYER -> "music"
        category in setOf(CreationCategory.DOCUMENT, CreationCategory.PRESENTATION, CreationCategory.WEBSITE) -> "content"
        category in setOf(CreationCategory.DATA_VISUAL, CreationCategory.DIAGRAM, CreationCategory.UTILITY_DASHBOARD, CreationCategory.GEOMETRY) -> "data"
        category in setOf(CreationCategory.MOTION_GRAPHIC, CreationCategory.AI_PLAYGROUND, CreationCategory.SIMULATION) -> "art"
        else -> "app"
    }

    private val AI_PHRASES = listOf(
        "welcome to", "embark", "journey", "tapestry", "delve", "unleash", "ultimate", "epic ", "in a world", "let's dive",
        "seamless", "elevate", "cutting-edge", "game-changer", "immersive experience", "revolutionary", "next-level",
        "unlock the power", "supercharge", "brave adventurer", "your quest", "click here", "are you ready", "get ready to",
        "prepare to", "feel the", "like never before"
    )
    private val GENERIC_LABELS = listOf(
        "start game", "play game", "press start", "click here", "press any key",
        "loading...", "submit", "score:", "game over!", "you win!", "high score:", "lives:", "shield:"
    )
    private val TITLE_CLICHES = listOf("neon", "cyber", "quantum", "galaxy", "odyssey", "legends", "reborn", "nexus", "hyper", "ultra", "mega", "infinity", "shadow of")

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private fun count(p: String, s: String) = rx(p).findAll(s).count()
    private fun has(p: String, s: String) = rx(p).containsMatchIn(s)

    private class Check(
        val domain: String, val weight: Int, val passed: Boolean, val applicable: Boolean,
        val severity: GapSeverity, val title: String, val why: String, val fix: String
    )

    fun evaluate(html: String, category: CreationCategory): StudioBarReport {
        val prof = profileOf(category)
        val css = rx("""<style[^>]*>([\s\S]*?)</style>""").findAll(html).joinToString("") { it.groupValues[1] }
        val js = rx("""<script(?![^>]*\bsrc\b)[^>]*>([\s\S]*?)</script>""").findAll(html).joinToString("") { it.groupValues[1] }
        val body = html.replace(rx("""<script[\s\S]*?</script>|<style[\s\S]*?</style>|<!--[\s\S]*?-->"""), "")
        val low = html.lowercase(); val lowJs = js.lowercase(); val lowCss = css.lowercase()
        val literals = Regex("'([^'\\\\\\n]{3,140})'|\"([^\"\\\\\\n]{3,140})\"").findAll(js)
            .map { if (it.groupValues[1].isNotEmpty()) it.groupValues[1] else it.groupValues[2] }
            .filter { l -> l.contains(' ') && !rx("""[{};=<>]|\.\w+\(|^[#.\[]|px|rgba?\(|https?:""").containsMatchIn(l) && l.count { it.isLetter() }.toDouble() / l.length > 0.7 }
            .joinToString(" ")
        val text = (body.replace(rx("<[^>]+>"), " ").replace(rx("""\s+"""), " ") + " " + literals).lowercase()

        val hasButtons = count("""<button\b|role=["']button|onclick""", html) > 0
        val hasCanvas = low.contains("<canvas")
        val isGame = prof == "game"
        val checks = ArrayList<Check>()
        fun chk(d: String, w: Int, ok: Boolean, app: Boolean, sev: GapSeverity, t: String, why: String, fix: String) {
            checks += Check(d, w, ok, app, sev, t, why, fix)
        }
        val M = GapSeverity.MUST; val S = GapSeverity.SHOULD; val N = GapSeverity.NICE

        // STRUCTURE
        val noAlert = low.replace(rx("""alert\s*\([^)]*\)"""), "")
        chk("structure", 3, has("""(id|class)\s*=\s*["'][^"']*(title|menu|splash|main-menu|start-screen)|new game|press start|tap to start|\bcontinue\b""", low), isGame, M,
            "No title or main menu", "The game drops the player straight into play. Shipped games open on a title screen with a logo treatment, a short menu and atmosphere.",
            "Add a title screen: a distinctive logo treatment, a vertical menu (Continue / New Game / Settings), an animated atmospheric background and a one-line tagline in the world's voice.")
        chk("structure", 3, has("pause", low), isGame, M, "No pause", "There is no way to stop the game or leave it.",
            "Add a pause overlay (resume, restart, settings, quit to title) reachable from a button and the back gesture.")
        chk("structure", 3, has("""game\s*-?over|gameover|you (died|lost|win|won)|mission (complete|failed)|results|victory|defeat|wasted|busted|run (over|ended)""", noAlert), isGame, M,
            "No end state", "Nothing happens when the run ends except a browser pop-up or silence.",
            "Add an end screen with the outcome, stats, best result and Retry / Menu, with an entrance animation.")
        chk("structure", 2, has("""settings|options|volume|sensitivity|mute|difficulty""", low), isGame, S, "No settings",
            "Players cannot change sound, controls or difficulty.", "Add a settings sheet: sound and haptics toggles, control sensitivity or difficulty, reset progress.")
        chk("structure", 2, has("""(state|scene|screen|phase|mode)\s*=\s*['"]\w+['"]|enum|switch\s*\(\s*(state|scene|screen|phase)""", lowJs), isGame, S, "No clear game states",
            "Flow is not modelled as states (menu, playing, paused, ended), which is why screens are missing.", "Model a small state machine and drive every screen from it.")
        chk("structure", 3, has("""\bempty\b|no \w+ (yet|found)|nothing (here|to show)|get started|add your first""", low), prof == "app" && category != CreationCategory.QUIZ_FORM, S,
            "No empty or first-run state", "A new user sees a blank page or a broken-looking list.", "Design the empty state: a short human line, one clear action, and a sample.")
        chk("structure", 2, has("""error|failed|try again|couldn.t|something went""", low), prof == "app" && hasButtons, S, "No error or feedback states",
            "Failures and confirmations are not communicated.", "Add confirmation toasts and clear error states with a recovery action.")
        chk("structure", 2, has("""<h2|<section""", low), prof == "content", S, "Flat structure", "Content is not broken into sections.", "Break it into clear sections with a hierarchy of headings.")
        chk("structure", 2, has("""save|load|backlog|chapter|ending""", low), prof == "story", S, "Missing story systems",
            "A story needs chapters, save/load and a backlog.", "Add chapter flow, save/load, a text backlog and an ending gallery.")

        // INTERACTION
        chk("interaction", 3, has("""(^|[\s,}])(button|\.btn|\.button|\.cta|\.menu-item|input)[\w.:#\s>-]*\{""", lowCss), hasButtons, M, "Controls look like browser defaults",
            "Buttons have no styling, so the product reads as a prototype.", "Design the control set: shapes, type, colour and a pressed state that match the art direction.")
        chk("interaction", 2, has(""":hover|:active""", lowCss), hasButtons, S, "Controls have no hover or pressed states", "Nothing responds when touched or hovered.",
            "Add :hover and :active (and :focus-visible) states with a short transition for every control.")
        chk("interaction", 1, has(""":focus-visible|:focus""", lowCss), hasButtons, N, "No focus styles", "Keyboard users cannot see where they are.", "Add a clear :focus-visible ring.")
        chk("interaction", 2, has("""min-(height|width)\s*:\s*(4[4-9]|[5-9]\d|\d{3})px|padding\s*:\s*(1[2-9]|[2-9]\d)px""", lowCss), hasButtons, S, "Touch targets may be too small",
            "Controls under 44px are hard to hit on a phone.", "Give every control at least a 44px hit area.")

        // MOTION
        val motion = count("""transition\s*:|transition-""", lowCss) + count("""@keyframes""", lowCss) + count("""aio\.(tween|reveal|countup|squish)|\.animate\(|gsap|requestanimationframe""", lowJs)
        val motionApplies = prof != "data" || hasButtons
        chk("motion", 3, motion >= 1, motionApplies, M, "Nothing animates", "State changes snap instantly, which feels cheap.",
            "Animate every state change: screens enter and exit, buttons respond, numbers count, lists stagger in.")
        chk("motion", 2, motion >= 4, motionApplies, S, "Very little motion", "Only one or two things move.",
            "Aim for a consistent motion language: one easing curve, one duration scale, entrance and exit for every screen.")
        chk("motion", 1, has("prefers-reduced-motion", low), motion >= 1, N, "Ignores reduced-motion preference", "Some players need less motion.", "Respect prefers-reduced-motion.")

        // FEEL
        val feelBlob = lowJs + lowCss
        val feel = linkedMapOf(
            "shake" to has("shake", feelBlob), "particles" to has("""particle|spark|debris|explod|confetti""", feelBlob),
            "flash" to has("""flash|hit-?stop|vignette|damage""", feelBlob), "ease" to has("""ease|lerp|spring|tween|smooth""", feelBlob),
            "haptic" to has("""vibrate|haptic""", feelBlob), "trail" to has("""trail|skid|wake""", feelBlob)
        )
        val nFeel = feel.values.count { it }
        chk("feel", 3, nFeel >= 1, isGame, M, "Actions have no feedback", "Hits, pickups and crashes happen silently with no screen reaction.",
            "Add game feel: screen shake on impact, particles on events, a hit flash, easing on the camera and UI.")
        chk("feel", 2, nFeel >= 3, isGame, S, "Thin game feel", "Only some events get feedback (have: " + (feel.filter { it.value }.keys.joinToString(", ").ifEmpty { "none" }) + ").",
            "Cover the full set: shake, particles, flash, easing, trails and haptics.")
        chk("feel", 1, feel.getValue("haptic"), isGame || hasButtons, N, "No haptics", "Touch actions have no physical feedback.", "Use aio.haptic on taps, hits and success.")

        // AUDIO
        val audio = has("""audiocontext|aio\.sfx|<audio|new audio|webkitaudiocontext""", low)
        chk("audio", 3, audio, isGame || prof == "music" || prof == "story", M, "Completely silent", "There is no audio at all.",
            "Add synthesised sound (aio.sfx) for UI taps, key events and success/failure, with a mute toggle in settings.")
        chk("audio", 1, audio, prof == "app" && hasButtons, N, "No sound feedback", "Interactions are silent.", "Add subtle sound feedback for key actions, mutable in settings.")

        // DEPTH
        val grads = count("""(linear|radial|conic)-gradient|creat(e)?(Linear|Radial)Gradient""", html)
        val shadows = count("""box-shadow|text-shadow|drop-shadow|shadowblur|filter\s*:\s*blur|backdrop-filter""", lowCss + lowJs)
        val layers = count("""mix-blend-mode|globalcompositeoperation|globalalpha|::before|::after|pseudo|fefilter|feturbulence|noise|grain|pattern""", lowCss + lowJs)
        val props = count("""--[\w-]+\s*:""", css)
        val sizes = rx("""font-size\s*:\s*([^;}]+)""").findAll(lowCss).map { it.groupValues[1] }.toSet().size
        val flat = hasCanvas && count("""fillrect|\.arc\(""", lowJs) >= 3 &&
            count("""creat(e)?(linear|radial)gradient|shadowblur|globalalpha|drawimage|createpattern|globalcompositeoperation""", lowJs) == 0
        val emptyNeonVoid = hasCanvas &&
            has("""#000|#050|#060|#020|black""", lowJs + lowCss) &&
            count("""\.arc\(|strokestyle""", lowJs) >= 2 &&
            count("""creat(e)?(linear|radial)gradient|drawimage|createpattern|filltext""", lowJs) == 0
        val atmosphereSev = if (prof in setOf("game", "art", "story", "music")) S else N
        chk("depth", 3, !flat && !emptyNeonVoid, hasCanvas && isGame, M, "Flat placeholder art",
            if (emptyNeonVoid) {
                "The canvas renders bare outlines on an empty black void with no atmospheric backdrop, terrain, or shaded silhouettes."
            } else {
                "The world is drawn with plain filled shapes: no gradients, shadows, lighting or layering, so it reads as a debug view."
            },
            "Give the world depth: lit surfaces with gradients, cast shadows, a vignette, atmospheric layers, ground detail, and consistent outlines or shading across every object.")
        chk("depth", 2, grads + shadows >= 3, prof != "data", S, "Surfaces are flat", "Little use of gradient, shadow or blur, so nothing feels like it has material.", "Use gradients, soft shadows and layering to give surfaces and cards material.")
        chk("depth", 2, layers >= 1, prof != "data", atmosphereSev, "No texture or atmosphere", "No grain, patterns, blend modes or overlays.", "Add subtle grain, vignette or pattern overlays that suit the art direction.")
        chk("depth", 2, props >= 6, true, S, "No design system", "Colours are hard-coded rather than defined as a coherent palette.", "Define the palette and type scale as CSS variables and use them everywhere.")
        chk("depth", 2, sizes >= 4, prof != "art" && prof != "data", S, "Flat typography", "Fewer than four type sizes, so there is no hierarchy.", "Build a type scale: a display size, a headline, body, caption, with weight contrast.")
        val hasRangeInputs = has("""type\s*=\s*["']range["']""", low)
        val styledSliders = has("""slider-thumb|range-thumb|accent-color""", lowCss)
        chk("depth", 2, !hasRangeInputs || styledSliders, hasRangeInputs && prof in setOf("art", "music", "game"), S,
            "Range sliders use browser defaults",
            "Parameter sliders still look like plain browser bars without themed accent tracks and glow thumbs.",
            "Style `input[type=\"range\"]` with custom tracks, `accent-color` / active fill gradients, and glowing thumbs using `var(--accent)` + `var(--ice)`.")
        chk("depth", 2, has("""font-family\s*:""", lowCss) && !has("""font-family\s*:\s*(sans-serif|serif|arial|helvetica)\s*[;}]""", lowCss), true, S, "Default typography", "Only the default font is used.", "Choose a deliberate font stack with real character for this idea.")

        // VOICE
        val debug = rx("""\bfps\b|debug|\bx:\s*\d|\by:\s*\d|console\.|lorem|\btodo\b""").findAll(text).map { it.value }.toSet()
        val hits = AI_PHRASES.filter { text.contains(it) }
        val generic = GENERIC_LABELS.filter { text.contains(it) }
        val exclamations = text.count { it == '!' }
        val excl = exclamations.toDouble() / maxOf(1, text.split(" ").size) * 100
        val cliche = TITLE_CLICHES.filter { has("<title>[^<]*\\b" + it, low) }
        chk("voice", 3, debug.isEmpty(), true, M, "Developer text is visible", "Debug readouts or placeholder text are shown to the player (" + debug.take(4).joinToString(", ") + ").",
            "Remove dev readouts or hide them behind a debug toggle; replace placeholders with real content.")
        chk("voice", 2, hits.isEmpty(), true, S, "Copy sounds written by an AI", "Phrases like \"" + (hits.firstOrNull() ?: "") + "\" are what every AI-written product says.",
            "Rewrite in the world's own voice: short, concrete, specific. Say what only this product would say.")
        chk("voice", 2, generic.isEmpty(), true, S, "Generic labels", "Labels like \"" + (generic.firstOrNull() ?: "") + "\" are the default every prototype uses.",
            "Replace with in-world wording (\"Wake up\" instead of \"Start Game\", a named stat instead of \"Score:\").")
        chk("voice", 1, excl < 2.5 || exclamations < 3, true, N, "Too many exclamation marks", "Constant excitement reads as machine-made.", "Let the design carry the energy; use plain, confident statements.")
        chk("voice", 1, cliche.isEmpty(), true, N, "Cliché title", "The name leans on a stock word.", "Name it after something specific from its own world.")

        // ICONOGRAPHY + VISUAL CRAFT (never use emojis in UI buttons/HUDs; craft real inline <svg> icons)
        val uiEmojis = AioAutonomousQualityEngine.detectUiEmojis(body)
        val svgIconCount = AioAutonomousQualityEngine.countInlineSvgIcons(body)
        val brokenHandlers = AioAutonomousQualityEngine.detectBrokenHandlers(html)
        chk("interaction", 3, uiEmojis.isEmpty(), true, M,
            "Emojis used as UI icons",
            "Controls, buttons, or HUD readouts render emojis (${uiEmojis.take(4).joinToString(" ")}) instead of crafted vector iconography.",
            "Replace every emoji in buttons, tabs, badges, and HUD labels with crisp inline <svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.8\"> icons.")
        chk("depth", 2, svgIconCount >= 1 || hasCanvas, hasButtons, S,
            "Controls lack vector SVG icons",
            "Interactive controls rely solely on plain text labels without custom SVG icons.",
            "Author crisp inline <svg> vector icons inside primary buttons, pause/menu toggles, sound toggles, and navigation items.")

        // PERSISTENCE + CRAFT
        chk("persistence", 2, has("""localstorage|aio\.store|indexeddb""", low), isGame || prof in setOf("app", "story", "music"), S, "Nothing is saved",
            "Progress, settings or data vanish when the app closes.", "Persist progress, best score, settings and user data with aio.store.")
        chk("craft", 2, has("""safe-area-inset|viewport-fit=cover""", low), true, S, "Ignores safe areas", "Content can be hidden under the notch or system bars.", "Use viewport-fit=cover and env(safe-area-inset-*) padding.")
        chk("craft", 2, !has("""(?<![\w.])(alert|confirm|prompt)\s*\(""", lowJs) && brokenHandlers.isEmpty(), true, M,
            "Uses browser pop-ups or dead handlers", "alert/confirm/prompt or void inline handlers break immersion and responsiveness.", "Use aio.dialog / aio.toast or in-world UI sheets with wired listeners.")
        chk("craft", 2, count("""aria-|role=|alt=""", html) >= 1 || prof == "art", hasButtons, S, "No accessibility labelling", "Controls and images have no accessible names.", "Add aria-labels, roles and alt text.")

        val weights: Map<String, Int> = when (prof) {
            "game" -> mapOf("structure" to 22, "interaction" to 10, "motion" to 12, "feel" to 16, "audio" to 8, "depth" to 18, "voice" to 8, "persistence" to 3, "craft" to 3)
            "content" -> mapOf("structure" to 14, "interaction" to 8, "motion" to 10, "feel" to 0, "audio" to 0, "depth" to 30, "voice" to 24, "persistence" to 0, "craft" to 14)
            "data" -> mapOf("structure" to 8, "interaction" to 14, "motion" to 10, "feel" to 0, "audio" to 0, "depth" to 30, "voice" to 10, "persistence" to 0, "craft" to 28)
            "story" -> mapOf("structure" to 18, "interaction" to 8, "motion" to 12, "feel" to 4, "audio" to 12, "depth" to 18, "voice" to 22, "persistence" to 6, "craft" to 0)
            "music" -> mapOf("structure" to 6, "interaction" to 14, "motion" to 12, "feel" to 8, "audio" to 24, "depth" to 22, "voice" to 4, "persistence" to 6, "craft" to 4)
            "art" -> mapOf("structure" to 0, "interaction" to 8, "motion" to 24, "feel" to 10, "audio" to 6, "depth" to 40, "voice" to 6, "persistence" to 0, "craft" to 6)
            else -> mapOf("structure" to 14, "interaction" to 18, "motion" to 12, "feel" to 0, "audio" to 2, "depth" to 20, "voice" to 10, "persistence" to 10, "craft" to 14)
        }
        val domains = LinkedHashMap<String, Int?>()
        weights.keys.forEach { d ->
            val mine = checks.filter { it.domain == d && it.applicable }
            val total = mine.sumOf { it.weight }
            domains[d] = if (total == 0) null else Math.round(100.0 * mine.filter { it.passed }.sumOf { it.weight } / total).toInt()
        }
        val gaps = checks.filter { it.applicable && !it.passed }
            .map { StudioGap(it.domain, it.severity, it.title, it.why, it.fix) }
            .sortedWith(compareBy<StudioGap> { it.severity.ordinal }.thenByDescending { weights[it.domain] ?: 0 })
        val skipped = checks.filter { !it.applicable }.map { it.title }.distinct()
        val num = weights.entries.sumOf { (d, w) -> (domains[d] ?: 0) * w }
        val den = weights.entries.filter { domains[it.key] != null }.sumOf { it.value }
        val score = if (den == 0) 100 else Math.round(num.toDouble() / den).toInt()
        val must = gaps.count { it.severity == GapSeverity.MUST }
        val tier = when {
            score >= 90 && must == 0 && gaps.none { it.severity == GapSeverity.SHOULD } -> StudioTier.STUDIO
            score >= 65 && must == 0 -> StudioTier.POLISHED
            score >= 40 && must <= 1 -> StudioTier.WORKING
            else -> StudioTier.PROTOTYPE
        }
        val rubric = computeRubric(domains, must)
        return StudioBarReport(prof, score, tier, domains, gaps, skipped, rubric)
    }

    private fun computeRubric(domains: Map<String, Int?>, mustCount: Int): QualityRubricScore {
        fun pctToFive(vararg keys: String): Float {
            val vals = keys.mapNotNull { domains[it] }
            val avgPct = if (vals.isEmpty()) 85.0 else vals.average()
            val raw = (1.0 + (avgPct / 100.0) * 4.0).toFloat()
            return raw.coerceIn(1.0f, 5.0f)
        }
        val funcPenalty = (mustCount * 0.35f).coerceAtMost(1.2f)
        val func = (pctToFive("structure", "persistence") - funcPenalty).coerceIn(1.0f, 5.0f)
        val visual = pctToFive("depth", "voice")
        val interact = pctToFive("interaction", "motion", "feel", "audio")
        val struct = (pctToFive("structure", "craft") - (mustCount * 0.25f)).coerceIn(1.0f, 5.0f)
        return QualityRubricScore(
            functionalCompleteness = func,
            visualCraft = visual,
            interactiveResponsiveness = interact,
            structuralCoherence = struct
        )
    }

    private val FOCUS_GROUPS = listOf(
        "COMPLETE IT" to setOf("structure", "interaction", "craft", "persistence"),
        "MAKE IT FEEL EXPENSIVE" to setOf("motion", "feel", "audio"),
        "GIVE IT AN IDENTITY" to setOf("depth"),
        "MAKE IT SOUND HUMAN" to setOf("voice")
    )

    /**
     * The request that pushes the model to close the gaps. It works in rounds: finish missing
     * systems first, then feel, then identity, then voice, so each pass has one clear job.
     * Items that do not suit this kind of creation are marked ignorable.
     */
    fun pushPrompt(report: StudioBarReport): String {
        val actionable = report.gaps.filter { it.severity != GapSeverity.NICE }.ifEmpty { report.gaps }
        val (round, domains) = FOCUS_GROUPS.firstOrNull { (_, ds) -> actionable.any { it.domain in ds } } ?: FOCUS_GROUPS.last()
        val focus = actionable.filter { it.domain in domains }.take(6)
        val verdict = when (report.tier) {
            StudioTier.PROTOTYPE -> "a prototype, not a product"
            StudioTier.WORKING -> "functional but unfinished"
            StudioTier.POLISHED -> "close; only the finishing layer is missing"
            StudioTier.STUDIO -> "at studio level; refine only what is listed"
        }
        return buildString {
            append("STUDIO BAR REVIEW. Your creation grades ").append(report.tier.label.uppercase()).append(" (").append(report.score).append("/100): ").append(verdict).append(". ")
            append("A real studio would not ship it like this. This pass: ").append(round).append(".\n\n")
            append("Fix these, in order:\n")
            focus.forEachIndexed { i, g ->
                append(i + 1).append(". ").append(g.title).append(". ").append(g.why).append(" Do this: ").append(g.fix).append('\n')
            }
            val rest = actionable.size - focus.size
            if (rest > 0) append("(").append(rest).append(" more items will be reviewed in the next pass.)\n")
            append("\nStudy how shipped titles do it: a title screen with a real logo treatment and atmosphere over an animated live world; one HUD language with a shared frame, accent glow rims, type and spacing; ")
            append("every state change animated; gameplay buttons hidden behind start/pause modals; compact translucent control sheets that leave >=56% of the canvas visible; sound and haptics on every action; copy written in the world's own voice with no filler and no tutorial-speak; ")
            append("no developer readouts. If an item does not suit this kind of creation, skip it and say why in one line.\n\n")
            append("Keep every feature and the established art direction. Do not shorten or simplify. Do not stop at the minimum: make it look like a team of ten shipped it. ")
            append("Return ONLY the COMPLETE updated file inside a single ```aio fence with zero commentary inside the fence.")
        }
    }

    /** The compact list the creation prompt shows the model up front, so first drafts already clear the bar. */
    val CHECKLIST_PROMPT: String =
        "STUDIO BAR (the engine grades every creation against what a shipped product of its kind has, and pushes you to fix gaps; clear it on the first draft): " +
        "games always need a distinct translucent title screen over an animated live canvas (never a bare static modal over a black void), pause overlay, real end screen, settings, state machine, impact feedback (shake, particles, flash, easing), synthesised audio (aio.sfx), saved progress, and an authored layered world (gradients, shadow, vignette, texture). " +
        "VISUAL & LAYOUT POLISH: never bury canvases behind oversized opaque bottom sheets (cap drawers <=44vh, use frosted glass + collapsible handle); style active tabs, sliders, and sheet rims with luminous var(--accent)/var(--ice) highlights (never flat white default pills); hide floating gameplay buttons while overlays/modals are visible so controls never overlap. " +
        "CRITICAL ICON & COPY RULE: NEVER use Unicode emojis in buttons, HUD bars, headers, tabs, or game pieces — always author crisp inline <svg viewBox='0 0 24 24'> vector icons. " +
        "Every interactive control needs styled states (:hover/:active/:focus-visible), `white-space: nowrap`, and >=44px targets, fluid motion transitions, custom typography stack + CSS color tokens, safe-area padding, and zero browser pop-ups or runtime errors. " +
        "Copy must sound distinctly human and in-world: forbid 'Welcome to', 'Embark', 'journey', 'ultimate', 'Press Start', 'Start Game', 'Score:', 'ARCADE v2.4' cliché defaults, dev readouts (FPS/coordinates), and generic panels. " +
        "Skip anything that genuinely does not suit the creation type (e.g. a calculator needs no title screen)."
}
