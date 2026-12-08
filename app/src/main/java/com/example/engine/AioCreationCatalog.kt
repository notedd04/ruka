package com.example.engine

import org.json.JSONObject

/** One thing AIO knows how to make, with the bar a finished version must clear. */
data class CreationKind(
    val category: ArkCategory,
    val key: String,
    val tagline: String,
    val sampleTitle: String,
    val aliases: Set<String>,
    val completeness: String,
    val interactive: Boolean = false
)

/** A creation unwrapped from an `aio-ark` fence (JSON object or front-matter header). */
data class CreationEnvelope(
    val kind: String?,
    val title: String?,
    val subtitle: String?,
    val lang: String?,
    val code: String
)

/**
 * Single source of truth for what AIO can create, how model output is routed to a kind,
 * and the quality brief the model is held to.
 */
object AioCreationCatalog {

    val kinds: List<CreationKind> = listOf(
        CreationKind(
            ArkCategory.GAME, "game", "Arcade and casual games with juice",
            "Cobalt Deflector",
            setOf("game", "arcade", "arcade_game", "platformer", "puzzle", "shooter", "racer", "runner"),
            "title screen with best score, tutorial in the first 10 seconds, pause menu, sound and haptics toggle, difficulty ramp, game-over with retry, persisted high score, particle and screen-shake feedback",
            interactive = true
        ),
        CreationKind(
            ArkCategory.OPEN_WORLD, "open_world", "3D or 2.5D worlds with missions",
            "Grand Metro",
            setOf("open_world", "openworld", "sandbox", "gta", "rpg", "3d", "world"),
            "explorable world, minimap, objectives, save slots, controls help, day/night, audio, pause and settings",
            interactive = true
        ),
        CreationKind(
            ArkCategory.VISUAL_NOVEL, "story", "Branching stories and interactive fiction",
            "Orbital Relay",
            setOf("story", "novel", "visual_novel", "interactive_fiction", "adventure_text"),
            "title screen, chapter flow with real branching and consequences, text speed, backlog, save/load, multiple endings, ending gallery"
        ),
        CreationKind(
            ArkCategory.MINI_APP, "app", "Tools, trackers, timers, calculators, utilities",
            "Focus Chronometer",
            setOf("app", "mini_app", "widget", "tool", "calculator", "tracker", "timer", "planner", "todo", "notes"),
            "first-run empty state with a sample, create/edit/delete, persistence, undo for destructive actions, search or filter when lists grow, export or copy, keyboard and touch parity, settings that matter"
        ),
        CreationKind(
            ArkCategory.MOTION_GRAPHIC, "motion", "Generative art, animation and visual toys",
            "Harmonic Wave",
            setOf("motion", "motion_art", "motion_graphic", "art", "animation", "generative", "visual"),
            "interactive response to touch, a palette picker or randomize, pause, save frame, gentle performance scaling on slow devices"
        ),
        CreationKind(
            ArkCategory.GEOMETRY, "geometry", "Math plots, geometry and science explorers",
            "Parametric Garden",
            setOf("geometry", "math", "plot", "graph_plot", "science", "physics_demo"),
            "live controls for every parameter, readable axes and units, reset, presets, a short explanation of what the viewer is seeing"
        ),
        CreationKind(
            ArkCategory.MUSIC_PLAYER, "music", "Players, synths, drum machines, audio tools",
            "Pocket Synth",
            setOf("music", "music_player", "audio", "player", "synth", "drum_machine", "beat", "sequencer"),
            "Web Audio engine with no external files, transport controls, visualizer, volume and mute, saved patterns, latency-safe scheduling"
        ),
        CreationKind(
            ArkCategory.AI_PLAYGROUND, "ai", "Neural and algorithm playgrounds",
            "Neural Garden",
            setOf("ai", "ai_playground", "neural", "playground", "ml", "algorithm"),
            "visible training or search state, speed control, reset, explanation of each knob, honest labelling of what is simulated"
        ),
        CreationKind(
            ArkCategory.UTILITY_DASHBOARD, "dashboard", "Dashboards and control panels",
            "Pulse Board",
            setOf("dashboard", "utility", "utility_dashboard", "control_panel", "monitor", "analytics"),
            "KPI summary, at least two chart types, range selector, tooltips on touch, empty and loading states, number formatting, export"
        ),
        CreationKind(
            ArkCategory.PRODUCTION_APP, "production_app", "Multi-screen apps that feel installed",
            "Studio Suite",
            setOf("production", "production_app", "full_app", "full_application", "product", "saas"),
            "bottom or side navigation, at least three real screens, onboarding, settings, persistence, theming, error boundaries, offline behaviour"
        ),
        CreationKind(
            ArkCategory.DOCUMENT, "document", "Documents, reports, resumes, letters, worksheets",
            "Project Brief",
            setOf("document", "doc", "report", "resume", "cv", "letter", "essay", "worksheet", "invoice", "proposal", "handbook", "guide"),
            "real, specific content (no filler), clear hierarchy, A4-aware print stylesheet, edit in place, copy text, print or save as PDF, font size control"
        ),
        CreationKind(
            ArkCategory.PRESENTATION, "presentation", "Slide decks and pitches",
            "Pitch Deck",
            setOf("presentation", "slides", "slide_deck", "deck", "pitch", "pitch_deck", "keynote"),
            "6 to 10 slides with one idea each, swipe/tap/keyboard navigation, progress, overview grid, fullscreen, purposeful transitions, a closing call to action"
        ),
        CreationKind(
            ArkCategory.WEBSITE, "website", "Landing pages, portfolios, sites, invitations",
            "Launch Page",
            setOf("website", "site", "landing", "landing_page", "portfolio", "webpage", "page", "invitation", "menu", "link_in_bio"),
            "hero, proof, features, pricing or details, FAQ, working form with validation and an in-page confirmation, footer, responsive from 320px, scroll reveal"
        ),
        CreationKind(
            ArkCategory.DATA_VISUAL, "data_visual", "Charts, infographics, data stories",
            "Quarter in Numbers",
            setOf("data_visual", "chart", "charts", "infographic", "data", "visualization", "visualisation", "data_viz"),
            "data kept in one clearly labelled object so it is easy to replace, honest axes, direct labels, touch tooltips, a one-line takeaway headline"
        ),
        CreationKind(
            ArkCategory.DIAGRAM, "diagram", "Flowcharts, mind maps, architecture and org charts",
            "System Map",
            setOf("diagram", "flowchart", "mindmap", "mind_map", "architecture", "org_chart", "timeline", "graph"),
            "data-driven nodes and edges, automatic layout, pan and pinch-zoom, tap a node for details, highlight connections, fit-to-screen button"
        ),
        CreationKind(
            ArkCategory.QUIZ_FORM, "quiz", "Quizzes, surveys, forms, checklists, flashcards",
            "Quick Quiz",
            setOf("quiz", "form", "survey", "poll", "test", "checklist", "flashcards", "trivia", "questionnaire"),
            "progress indicator, validation with helpful messages, instant feedback, results screen with a shareable summary, retry, answers stored on-device"
        ),
        CreationKind(
            ArkCategory.SIMULATION, "simulation", "Simulations and sandboxes you can poke",
            "Flocking Lab",
            setOf("simulation", "sim", "sandbox_sim", "physics", "boids", "particles", "ecosystem", "cellular_automata"),
            "sliders for the key parameters, pause/step/reset, live stats, presets, stable frame rate with a capped body count"
        )
    )

    private val byCategory: Map<ArkCategory, CreationKind> = kinds.associateBy { it.category }
    private val byAlias: Map<String, ArkCategory> = buildMap {
        kinds.forEach { kind ->
            put(kind.key, kind.category)
            kind.aliases.forEach { put(it, kind.category) }
        }
    }

    fun kindFor(category: ArkCategory): CreationKind? = byCategory[category]

    private fun normalise(raw: String): String =
        raw.trim().lowercase().replace(Regex("[\\s\\-/&]+"), "_")

    /** Exact alias lookup. Null when the text is not a known kind. */
    fun resolve(raw: String): ArkCategory? = byAlias[normalise(raw)]

    /** Best guess for finished code when the caller did not (or could not) say what it is. */
    fun inferFromCode(code: String): ArkCategory {
        val lower = code.lowercase()
        val slideCount = Regex("class=\"[^\"]*\\bslide\\b").findAll(lower).count()
        val hasCanvas = lower.contains("<canvas") || lower.contains("requestanimationframe")
        return when {
            lower.contains("pointflow") || lower.contains("pointscape") -> ArkCategory.OPEN_WORLD
            slideCount >= 3 -> ArkCategory.PRESENTATION
            hasCanvas && (lower.contains("boid") || lower.contains("simulation") || lower.contains("particles")) -> ArkCategory.SIMULATION
            hasCanvas -> ArkCategory.GAME
            lower.contains("<nav") && (lower.contains("<footer") || lower.contains("hero")) -> ArkCategory.WEBSITE
            lower.contains("quiz") || (lower.contains("<form") && lower.contains("required")) -> ArkCategory.QUIZ_FORM
            lower.contains("<svg") && (lower.contains("kpi") || lower.contains("chart")) -> ArkCategory.DATA_VISUAL
            lower.contains("@media print") -> ArkCategory.DOCUMENT
            else -> ArkCategory.MINI_APP
        }
    }

    /**
     * Unwraps an `aio-ark` body. Accepts a JSON object ({"kind","title","subtitle","code"}) or a
     * header of `key: value` lines closed by a line containing only `---`, followed by raw code
     * (preferred: no string escaping for the model to get wrong). Returns null for plain code.
     */
    fun parseEnvelope(raw: String): CreationEnvelope? {
        val text = raw.trim()
        if (text.isBlank()) return null
        if (text.startsWith("{")) {
            val strict = if (text.endsWith("}")) {
                runCatching {
                    val obj = JSONObject(text)
                    val code = listOf("code", "html", "source")
                        .map { obj.optString(it, "") }.firstOrNull { it.isNotBlank() }
                        ?: return@runCatching null
                    CreationEnvelope(
                        kind = obj.optString("kind", "").ifBlank { null },
                        title = obj.optString("title", "").ifBlank { null },
                        subtitle = obj.optString("subtitle", "").ifBlank { null },
                        lang = obj.optString("lang", "").ifBlank { null },
                        code = code.trim()
                    )
                }.getOrNull()
            } else null
            if (strict != null) return strict

            // Resilient fallback when a model forgets to escape newlines/quotes inside JSON "code"/"html"
            val codeKeyMatch = Regex(""""(?:code|html|source)"\s*:\s*"""").find(text)
            if (codeKeyMatch != null) {
                val afterKey = text.substring(codeKeyMatch.range.last + 1)
                val trimmedTail = afterKey.trimEnd().let { tail ->
                    when {
                        tail.endsWith("\"}") -> tail.dropLast(2)
                        tail.endsWith("\"") -> tail.dropLast(1)
                        tail.endsWith("}") -> tail.dropLast(1).trimEnd().removeSuffix("\"")
                        else -> tail
                    }
                }
                val unescaped = if (trimmedTail.contains("\\n") && !trimmedTail.contains("\n")) {
                    trimmedTail
                        .replace("\\r\\n", "\n")
                        .replace("\\n", "\n")
                        .replace("\\t", "\t")
                        .replace("\\\"", "\"")
                        .replace("\\\\", "\\")
                } else {
                    trimmedTail.replace("\\\"", "\"")
                }.trim()
                if (unescaped.isNotBlank() && (unescaped.contains("<") || unescaped.contains("function") || unescaped.contains("canvas"))) {
                    val kindVal = Regex(""""kind"\s*:\s*"([^"\n]*)"""").find(text)?.groupValues?.getOrNull(1)?.ifBlank { null }
                    val titleVal = Regex(""""title"\s*:\s*"([^"\n]*)"""").find(text)?.groupValues?.getOrNull(1)?.ifBlank { null }
                    val subtitleVal = Regex(""""subtitle"\s*:\s*"([^"\n]*)"""").find(text)?.groupValues?.getOrNull(1)?.ifBlank { null }
                    val langVal = Regex(""""lang"\s*:\s*"([^"\n]*)"""").find(text)?.groupValues?.getOrNull(1)?.ifBlank { null }
                    return CreationEnvelope(
                        kind = kindVal,
                        title = titleVal,
                        subtitle = subtitleVal,
                        lang = langVal,
                        code = unescaped
                    )
                }
            }
        }
        val lines = text.lines()
        val header = Regex("^(kind|title|subtitle|lang)\\s*:\\s*(.*)$", RegexOption.IGNORE_CASE)
        if (!header.matches(lines.first().trim())) return null
        val fields = mutableMapOf<String, String>()
        var idx = 0
        while (idx < lines.size) {
            val line = lines[idx].trim()
            if (line == "---") break
            val m = header.matchEntire(line) ?: return null
            fields[m.groupValues[1].lowercase()] = m.groupValues[2].trim()
            idx++
        }
        if (idx >= lines.size) return null
        val code = lines.drop(idx + 1).joinToString("\n").trim()
        if (code.isBlank()) return null
        return CreationEnvelope(
            kind = fields["kind"]?.ifBlank { null },
            title = fields["title"]?.ifBlank { null },
            subtitle = fields["subtitle"]?.ifBlank { null },
            lang = fields["lang"]?.ifBlank { null },
            code = code
        )
    }

    private val EXTERNAL_RESOURCE = Regex("(?:src|href)\\s*=\\s*[\"']https?://|@import\\s+url\\(\\s*[\"']?https?://", RegexOption.IGNORE_CASE)
    private val BROWSER_DIALOG = Regex("\\b(?:alert|confirm|prompt)\\s*\\(")
    private val PLACEHOLDER = Regex("lorem ipsum|\\bTODO\\b|your text here|coming soon", RegexOption.IGNORE_CASE)

    /** Cheap static checks on finished code. Short, human-readable, at most four. */
    fun qualityNotes(code: String, category: ArkCategory): List<String> {
        val notes = mutableListOf<String>()
        if (EXTERNAL_RESOURCE.containsMatchIn(code)) notes += "Loads files from the internet, so it will break offline."
        if (BROWSER_DIALOG.containsMatchIn(code)) notes += "Uses browser pop-ups; aio.dialog / aio.toast feel better and work everywhere."
        if (PLACEHOLDER.containsMatchIn(code)) notes += "Contains placeholder text."
        val interactive = kindFor(category)?.interactive == true
        val lower = code.lowercase()
        if (interactive && !lower.contains("touch") && !lower.contains("pointer") && !lower.contains("createinput")) {
            notes += "No touch controls found."
        }
        if (!interactive && !lower.contains("prefers-color-scheme")) notes += "No light/dark theme support."
        return notes.take(4)
    }

    /** The creation brief appended to the chat and studio system prompts. */
    fun creationPrompt(): String = buildString {
        append("AIO CREATION ENGINE. You can create anything that can live on a phone screen, not just games. Kinds (use the key in `kind`):\n")
        kinds.forEach { append("- ${it.key}: ${it.tagline}\n") }
        append("If a request fits none, pick the closest kind and push further; never refuse because it is not on the list.\n\n")
        append("HOW TO WORK: Act as the creative director. Decide the concept, palette, type, motion and content yourself; do not ask questions unless the request is impossible to interpret. ")
        append("Write one short line saying what you are making and the design direction, then the creation, then one or two lines on how to use it and a single idea for what to add next.\n\n")
        append("DESIGN DIRECTION (this is what makes a creation memorable; never skip it): before any code, commit to a direction for THIS idea and name it in your one-line intro, e.g. 'Direction: risograph zine, tomato and teal, chunky grotesque, paper grain'. ")
        append("Decide: the concept and who it is for; the mood; a custom palette (use @palette #accent [#accent2] dark|light warm|cool|neutral to generate a full accessible palette from one colour, write your own CSS variables, or use @base off for a blank slate); ")
        append("typography with a real voice (system stacks only, but vary them: editorial serif, grotesque, mono, rounded, with dramatic scale and weight contrast); ")
        append("a layout metaphor that is not just stacked cards (poster, ledger, timeline, dial, map, receipt, terminal, magazine spread, control deck, sticker sheet, field notebook); ")
        append("one signature interaction or animation people will remember; and specific content (real names, numbers and copy for this subject, never generic filler). ")
        append("Directions to draw from or blend: editorial magazine, Swiss grid, brutalist, neo-brutalist colour blocks, retro terminal, blueprint, risograph zine, paper craft, soft clay 3D, Y2K chrome, vaporwave, noir, botanical, pixel arcade, art deco, museum placard, sports broadcast, glass and light (sparingly).\n")
        append("VARIETY RULE: never repeat a previous creation's palette, layout, typography or motion in this conversation. Avoid the clichés: blue-purple gradients, identical rounded cards on a dark background, a centred hero with two buttons, emoji as icons, glassmorphism everywhere. ")
        append("The preloaded tokens (var(--bg) etc.) are scaffolding for contrast and safe areas, not a style: restyle freely, and write real custom CSS.\n\n")
        append("COMPLETE PRODUCT RULE: from even a tiny prompt, ship the whole product with everything a real user would need but did not think to ask for. ")
        append("Always include: a clear first-run state, state that persists on-device (guard localStorage with try/catch), a settings or help affordance where it makes sense, pause/reset/undo where relevant, ")
        append("real empty/loading/error states, haptics via navigator.vibrate when available, keyboard and touch parity, and polished motion that respects prefers-reduced-motion. Then add what is specific to the kind (below).\n\n")
        append("QUALITY BAR: one self-contained HTML file; works offline (no CDN, no remote fonts, images, or audio; use system fonts, inline SVG, canvas and Web Audio); ")
        append("viewport-fit=cover with env(safe-area-inset-*) padding; touch targets at least 44px; light and dark via prefers-color-scheme; 4.5:1 text contrast; ")
        append("no alert/confirm/prompt (build in-page dialogs); no console errors; no lorem ipsum, TODO or placeholder content; one cohesive palette and type scale chosen for this idea, never a default. ")
        append("Before you send, re-read your code for syntax errors and unreachable features.\n\n")
        append("PER-KIND COMPLETENESS:\n")
        kinds.forEach { append("- ${it.key}: ${it.completeness}\n") }
        append("\n").append(AioKit.PROMPT).append("\n")
        append("\n").append(AioStudioBar.CHECKLIST_PROMPT).append("\n")
        append("\nOUTPUT FORMAT: AIO SCRIPT. One file, three languages people already know: HTML for structure, CSS for look, JavaScript (or TypeScript) for behaviour. ")
        append("Put the whole creation in a single ```aio fence:\n")
        append("```aio\n@kind presentation\n@title Pitch Deck\n@subtitle Seed round, 8 slides\n<ui>\n  <main>...HTML...</main>\n</ui>\n<style>\n  /* CSS. Tokens are preloaded: var(--bg) --surface --text --muted --cobalt --ice --line, light/dark, safe areas, 44px buttons. */\n</style>\n<data name=\"SLIDES\">\n  [{\"title\":\"Hello\"}]\n</data>\n<logic>\n  // JavaScript. Data blocks arrive as constants (SLIDES). Add lang=\"ts\" for TypeScript.\n</logic>\n```\n")
        append("Rules: @kind uses a key from the list above; <ui>, <style>, <logic>, <data name=\"X\">JSON</data> may each appear, in any order; ")
        append("<native lang=\"kotlin\" file=\"Name.kt\">...</native> is for Android code the person will export (it is not run in the app). Do not write <html>, <head> or <body>; AIO builds them. ")
        append("A bare <!DOCTYPE html> page in an ```aio-ark or ```html fence also still works. One creation per reply unless asked for more. ")
        append("For large multi-file projects use ```file:path fences as described in the SDK contract.")
    }

    private fun refine(instruction: String) =
        "Revise your last creation: " + instruction + ". Keep everything that already works and the established design direction unless told to change it. " +
            "Send the COMPLETE updated file in a single ```aio fence, with one line on what changed."

    /** Follow-up chips for a creation: label to the full request sent back to the model. */
    fun refinements(category: ArkCategory): List<Pair<String, String>> {
        val common = listOf(
            "New direction" to refine("reimagine it with a completely different art direction (new palette, typography, layout metaphor and motion) while keeping every feature and all content"),
            "Bolder" to refine("push the visual design much further: stronger typography, richer depth, a more distinctive layout and one unforgettable signature moment"),
            "Add sound" to refine("add synthesised sound and haptics for every meaningful action, with a mute toggle that persists"),
            "Add settings" to refine("add a proper settings sheet with the options that matter for this creation, saved on-device")
        )
        val extra = when (category) {
            ArkCategory.GAME, ArkCategory.OPEN_WORLD -> listOf(
                "Juice it up" to refine("add game feel: screen shake, particles, hit flash, trails, easing and haptics on every impact and pickup"),
                "More depth" to refine("add levels or waves with a difficulty curve, a clear goal, and a reward at the end of each")
            )
            ArkCategory.PRESENTATION -> listOf("Speaker notes" to refine("add speaker notes and a presenter view"))
            ArkCategory.WEBSITE -> listOf("More sections" to refine("add testimonials, a gallery and a stronger closing section with real, specific content"))
            ArkCategory.DATA_VISUAL, ArkCategory.UTILITY_DASHBOARD -> listOf("Add insights" to refine("add an insights panel that explains what the numbers mean in plain language"))
            else -> emptyList()
        }
        return extra + common
    }
}
