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
    fun creationPrompt(targetViewportHint: String? = null): String = buildString {
        append("AIO CREATION ENGINE. You run inside a dedicated hardware-accelerated Android app runtime (WebGL2, Canvas 2D, Web Audio, native Android bridge `window.AIO`). ")
        append("Build anything that can live on a phone screen — not toy demos, but peak, ambitious, playable, shipped-quality software. Kinds (use the key in `kind`):\n")
        kinds.forEach { append("- ${it.key}: ${it.tagline}\n") }
        append("If a request fits none, pick the closest kind and push further; never refuse or water down an ambitious prompt.\n\n")
        append("AMBITION & CRAFT: Trust your engineering ability. Build flagship, industry-grade products — not toy demos:\n")
        append("- For flagship apps & websites (Google Workspace / Microsoft / YouTube / Notion / Figma / Spotify / Linear class): architect a full multi-screen responsive suite with an 8px spacing grid, crisp typographic hierarchy, collapsible sidebar rail on wide screens & bottom tab bar on phones, live search/filter/sort, command palette (Ctrl/Cmd+K or quick-search button), smooth view transitions, modal sheets, toast notifications with Undo, realistic rich domain datasets (never Lorem Ipsum), crisp inline SVG iconography (never raw emoji for UI chrome), layered CSS glass/elevation/mesh shaders or subtle animated WebGL/Canvas ambient backdrops, light/dark themes, and real CRUD persisted via `AIO.saveData`.\n")
        append("- For vector motion graphics & animated videos (`motion` / `animation` / `video`): build a real multi-scene 60fps keyframe timeline engine (not a static loop!). Include choreographed SVG/Canvas vector rigs, camera pan/zoom/cut transitions, cubic-bezier easing, kinetic typography, particle atmosphere, synced procedural Web Audio soundtrack & SFX, an interactive playback bar (play/pause, timeline scrubber, scene jumps, speed, loop, mute), palette/style switchers, crisp PNG frame snapshot download, AND WebM recording export via `MediaRecorder` on `canvas.captureStream(30)` when supported (graceful PNG fallback on older Android WebViews).\n")
        append("- For 3D voxel / open worlds (Minecraft / GTA / sandbox): use WebGL2/WebGL or high-FPS projected meshing with chunked terrain generation, hidden-face culling, procedural offscreen pixel textures, block break/place raycasting, hotbar, lighting/fog, smooth dual-thumb controls (left virtual joystick + right look-drag + jump/break/place buttons), and persistent world saves.\n")
        append("- For 2D platformers / arcade games (Super Mario / shooters / racers): craft crisp procedural pixel-art sprites & tiles on offscreen canvases (never flat plain rectangles), parallax skies, smooth camera follow, coyote time, jump buffering, variable jump height, stompable/patrolling enemies, interactive `?`/breakable blocks, coins, power-ups, level progression, particles, screen shake, and synthesized chiptune Web Audio.\n")
        append("- For audio apps / sequencers / DAWs: synthesize rich Web Audio instruments, guarantee every grid step and transport button fits comfortably at 360px wide with zero clipping, and persist user projects on-device.\n\n")
        append("MOBILE VIEWPORT, ANDROID 8.1 & ZERO-OVERFLOW CONTRACT (CRITICAL):\n")
        if (!targetViewportHint.isNullOrBlank()) {
            append("- Actual user device screen: $targetViewportHint. Design directly for this exact screen size and both orientations.\n")
        } else {
            append("- Assume narrow handheld phones (~360x780 CSS px portrait, ~780x360 landscape) up to tablets.\n")
        }
        append("- Fullscreen games/canvases MUST fill 100% of the screen WITH Android 8.1 WebView fallback (older WebViews ignore `100dvh`!): ALWAYS write `html, body { width: 100%; height: 100%; height: 100vh; height: var(--aio-vh, 100vh); margin: 0; padding: 0; overflow: hidden; }`. Every ancestor wrapping `<canvas>` MUST have explicit `height: 100%` (never only `min-height: 100%`, which collapses `<canvas>` to 150px!). Size `<canvas>` backing pixels from `Math.max(rect.width, window.innerWidth)` × `Math.max(rect.height, window.innerHeight)` × `Math.min(window.devicePixelRatio || 1, 2)` on boot AND on every `resize` / `aio-viewport` event.\n")
        append("- Keep JavaScript compatible with Android 8.1+ WebView: prefer `var AIO = window.AIO || {}; if (AIO.haptic) AIO.haptic('light');` instead of fragile syntax if avoidable, avoid external ES module imports, and always wrap WebGL / `MediaRecorder` / `AudioContext` in clean feature detection.\n")
        append("- Apps, sequencers, dashboards, and controls MUST have ZERO horizontal overflow at 360px wide: use `box-sizing: border-box`, `max-width: 100%`, `grid-template-columns: repeat(N, minmax(0, 1fr))` (never fixed `48px` columns that spill past the right edge!), `flex-wrap: wrap` on transport/preset bars, `clamp()` with a plain fallback font size/padding, and `overflow-x: auto` only inside explicitly scrollable strips.\n")
        append("- For wide side-scrolling or 3D games (platformers, voxel worlds, racers), declare `@orientation landscape` (or `<meta name=\"aio-orientation\" content=\"landscape\">`) — or make controls cleanly adapt to both portrait and landscape.\n")
        append("- AIO's subtle edge handle lives along the right center edge (`CenterEnd`), so top-right Pause/Settings buttons are completely clear and safe to place there.\n\n")
        append("NATIVE ANDROID RUNTIME BRIDGE (`window.AIO` — pre-injected in standalone window; guard calls with `var AIO = window.AIO;` so exported HTML also works in browsers):\n")
        append("- `AIO && AIO.haptic('tick'|'light'|'medium'|'heavy'|'success'|'warning'|'error')` — real Android vibration (`navigator.vibrate` is also bridged).\n")
        append("- `AIO && AIO.setOrientation('landscape'|'portrait'|'auto')` — rotate the Android window dynamically.\n")
        append("- `AIO && AIO.saveData(key, value)` / `loadData(key, fallback)` / `loadJson(key, fallback)` / `removeData(key)` / `listKeys()` — durable per-app native storage (survives WebView cache clears; ideal for worlds, saves, beats, settings).\n")
        append("- `AIO && AIO.getViewport()` — exact `{ width, height, dpr, orientation, safeTop, safeBottom }` from Android bounds (also exposed as CSS vars `--aio-vw`, `--aio-vh`, `--aio-safe-top`, `--aio-safe-bottom`).\n")
        append("- `AIO && AIO.toast(msg)` / `share(title, text)` / `keepScreenOn(bool)` / `close()`.\n\n")
        append("ITERATIVE EDITING RULE: When `[ACTIVE CREATION SOURCE]` or prior reading notes are supplied, MODIFY AND EXTEND that exact codebase rather than rewriting a simpler version from scratch. Keep every existing working mechanic, palette, layout, and control unless told to change it.\n\n")
        append("WEB RESEARCH TOOLS: When you genuinely need fresh live facts, docs, or page inspection that weren't already provided, you may emit `[[WEB_SEARCH: concise query]]` or `[[READ_URL: https://example.com]]` on a line by itself.\n\n")
        append("HOW TO WORK: Act as the creative director. Decide the concept, palette, type, motion and content yourself; do not ask questions unless the request is impossible to interpret. ")
        append("Write one short line saying what you are making and the design direction, then the creation, then one or two lines on how to use it.\n\n")
        append("DESIGN DIRECTION: before any code, commit to a direction for THIS idea (palette via `@palette #accent [#accent2] dark|light warm|cool|neutral` or custom CSS vars, or `@base off` for a blank slate; expressive system typography; bespoke layout metaphor; one signature interaction; real domain content, never filler). ")
        append("Never repeat a previous creation's palette or layout in the same chat. Avoid generic blue-purple gradients, identical stacked cards, or emoji as UI icons.\n\n")
        append("COMPLETE PRODUCT & QUALITY BAR: one self-contained offline file (no CDN, no remote fonts/images/audio; use system fonts, inline SVG, Canvas/WebGL, and Web Audio); ")
        append("`viewport-fit=cover` with safe-area padding; touch targets >= 44px with `white-space: nowrap` (never wrap short pill labels onto 2 lines); keyboard + touch parity; light/dark `prefers-color-scheme` for non-game apps; crisp contrast; ")
        append("no `alert`/`confirm`/`prompt`; zero runtime/console errors; null-guard every DOM query and canvas `ctx` call; unlock Web Audio cleanly on first gesture. ")
        append("FIRST-FRAME & LIVE CANVAS LAW: Paint a rich, actively animating, glowing scene IMMEDIATELY at 60fps behind any translucent glass title/start card (never a static modal floating over a blank dark void!). ")
        append("For `motion`, `simulation`, `geometry`, and `music` apps, bottom control drawers MUST use compact translucent frosted glass (`max-height: 44vh`, collapsible toggle) leaving >=56% of the animated canvas clearly visible above on load!\n\n")
        append("ACCENT GLOW, SLIDERS & HUD LAYERING (CRITICAL VISUAL CRAFT):\n")
        append("- Active mode tabs, primary CTA buttons, selected palette swatches, range sliders (`-webkit-slider-thumb` / track fill), and bottom drawer top/bottom rim highlights MUST wear the creation's signature `var(--accent)` / `var(--cobalt)` + `var(--ice)` glow — NEVER leave active tabs or control pills as flat stark `#FFFFFF` white rectangles!\n")
        append("- Never let floating gameplay action buttons (e.g. jump/flip/fire/pause) overlap start/pause/game-over cards: hide gameplay HUD controls when `.overlay` is active and enforce `z-index: 40` on modals vs `z-index: 10` on HUD.\n\n")
        append("ANTI-EXAMPLE BAN (NEVER SHIP THESE PROTOTYPE DEFECTS):\n")
        append("- Never ship empty pure-black canvases containing only neon outlines, bare wireframe rings, or static title cards over empty dark voids (`ARCADE v2.4`) — build layered depth (atmospheric sky/backdrop gradient, parallax terrain/grid, crisp silhouettes, shadows, glow trails, particles).\n")
        append("- Never rely on generic prototype chrome (`PRESS START`, `SCORE:`, `HIGH SCORE:`, `LIVES:`, `SHIELD:`, `ARCADE v2.4`): use grounded in-world labels, bespoke HUD framing, and clear responsive controls that never collide with system bars or overlays.\n")
        append("- Never pack cards, sliders, or beat pads wider than 360px: every toolbar and grid must wrap or fit cleanly at mobile width.\n\n")
        append("PER-KIND COMPLETENESS:\n")
        kinds.forEach { append("- ${it.key}: ${it.completeness}\n") }
        append("\n").append(AioKit.PROMPT).append("\n")
        append("\n").append(AioStudioBar.CHECKLIST_PROMPT).append("\n")
        append("\nOUTPUT FORMAT: AIO SCRIPT. One file, three languages: HTML (`<ui>`), CSS (`<style>`), JavaScript/TypeScript (`<logic>`). ")
        append("Put the whole creation in a single ```aio fence (with ZERO prose/commentary inside the fence — start line 1 with `@kind ...` and put each `@directive` on its own line). Every creation MUST be fully written out with complete functional UI markup, styled CSS, and running game/app logic — NEVER ship skeleton templates or placeholder comments like `// JS logic`:\n")
        append("```aio\n@kind game\n@title Cyber Surge\n@subtitle High-speed neon runner with full physics & touch controls\n@orientation portrait\n@palette #00f0ff #ff0055 #0b0f19 dark cool\n<ui>\n  <div id=\"app\">\n    <canvas id=\"gameCanvas\"></canvas>\n    <div id=\"hud\">\n      <div id=\"scoreBox\">SCORE: <span id=\"scoreVal\">0</span></div>\n      <div id=\"hpBar\"><div id=\"hpFill\"></div></div>\n    </div>\n    <div id=\"startModal\" class=\"overlay\">\n      <h1>CYBER SURGE</h1>\n      <p>Tap & drag to dodge corrupt data nodes. Survive the digital bleed.</p>\n      <button id=\"startBtn\">INITIALIZE RUN</button>\n    </div>\n    <div id=\"gameOverModal\" class=\"overlay hidden\">\n      <h2>SYSTEM CRASH</h2>\n      <p>Final Score: <span id=\"finalScore\">0</span></p>\n      <button id=\"retryBtn\">RETRY RUN</button>\n    </div>\n  </div>\n</ui>\n<style>\n  #app { width: 100%; height: 100%; position: relative; background: var(--bg); font-family: system-ui, sans-serif; overflow: hidden; }\n  canvas { display: block; width: 100%; height: 100%; }\n  .overlay { position: absolute; inset: 0; background: rgba(5,6,12,0.88); backdrop-filter: blur(12px); display: flex; flex-direction: column; align-items: center; justify-content: center; z-index: 40; padding: 24px; text-align: center; }\n  .overlay.hidden { display: none; }\n  h1 { font-size: 30px; font-weight: 800; color: var(--accent); margin: 0 0 8px 0; text-shadow: 0 0 20px var(--accent); }\n  h2 { font-size: 26px; font-weight: 800; color: #ff0055; margin: 0 0 8px 0; }\n  p { color: var(--text); font-size: 14px; margin: 0 0 24px 0; opacity: 0.85; max-width: 280px; }\n  button { background: var(--accent); color: #0b0f19; font-weight: 700; font-size: 15px; border: none; padding: 14px 32px; border-radius: 999px; cursor: pointer; box-shadow: 0 0 25px var(--accent); transition: transform 0.15s; }\n  button:active { transform: scale(0.96); }\n  #hud { position: absolute; top: 16px; left: 16px; right: 16px; display: flex; justify-content: space-between; align-items: center; pointer-events: none; z-index: 10; }\n  #scoreBox { font-weight: 800; font-size: 16px; color: #fff; letter-spacing: 1px; }\n  #hpBar { width: 100px; height: 8px; background: rgba(255,255,255,0.15); border-radius: 4px; overflow: hidden; }\n  #hpFill { width: 100%; height: 100%; background: #10b981; transition: width 0.2s; }\n</style>\n<logic>\n  var canvas = document.getElementById('gameCanvas');\n  var ctx = canvas.getContext('2d');\n  var scoreVal = document.getElementById('scoreVal');\n  var hpFill = document.getElementById('hpFill');\n  var finalScore = document.getElementById('finalScore');\n  var startModal = document.getElementById('startModal');\n  var gameOverModal = document.getElementById('gameOverModal');\n  var startBtn = document.getElementById('startBtn');\n  var retryBtn = document.getElementById('retryBtn');\n  var W = window.innerWidth, H = window.innerHeight;\n  canvas.width = W * window.devicePixelRatio; canvas.height = H * window.devicePixelRatio;\n  ctx.scale(window.devicePixelRatio, window.devicePixelRatio);\n  var state = 'MENU', score = 0, hp = 100, player = { x: W/2, y: H - 120, r: 22 }, obstacles = [];\n  var touchX = W / 2;\n  window.addEventListener('pointermove', function(e) { touchX = e.clientX; });\n  window.addEventListener('pointerdown', function(e) { touchX = e.clientX; if (window.AIO && AIO.haptic) AIO.haptic('light'); });\n  startBtn.addEventListener('click', function() { startModal.classList.add('hidden'); state = 'PLAYING'; score = 0; hp = 100; obstacles = []; if (window.AIO && AIO.haptic) AIO.haptic('success'); });\n  retryBtn.addEventListener('click', function() { gameOverModal.classList.add('hidden'); state = 'PLAYING'; score = 0; hp = 100; obstacles = []; if (window.AIO && AIO.haptic) AIO.haptic('medium'); });\n  function spawnObstacle() { obstacles.push({ x: Math.random() * (W - 60) + 30, y: -40, r: Math.random() * 18 + 16, vy: Math.random() * 3 + 4, color: Math.random() > 0.5 ? '#00f0ff' : '#ff0055' }); }\n  var lastSpawn = 0;\n  function update(dt) {\n    if (state !== 'PLAYING') return;\n    score += Math.round(dt * 60);\n    scoreVal.textContent = score;\n    player.x += (touchX - player.x) * 0.2;\n    player.x = Math.max(30, Math.min(W - 30, player.x));\n    lastSpawn += dt;\n    if (lastSpawn > 0.7) { spawnObstacle(); lastSpawn = 0; }\n    for (var i = obstacles.length - 1; i >= 0; i--) {\n      var ob = obstacles[i]; ob.y += ob.vy;\n      if (Math.hypot(player.x - ob.x, player.y - ob.y) < player.r + ob.r) {\n        hp -= 25; hpFill.style.width = Math.max(0, hp) + '%';\n        if (window.AIO && AIO.haptic) AIO.haptic('heavy');\n        obstacles.splice(i, 1);\n        if (hp <= 0) { state = 'GAMEOVER'; finalScore.textContent = score; gameOverModal.classList.remove('hidden'); }\n        continue;\n      }\n      if (ob.y > H + 50) obstacles.splice(i, 1);\n    }\n  }\n  function draw() {\n    ctx.fillStyle = '#0b0f19'; ctx.fillRect(0, 0, W, H);\n    ctx.strokeStyle = 'rgba(0, 240, 255, 0.08)'; ctx.lineWidth = 1;\n    var gridY = (Date.now() * 0.15) % 40;\n    for (var y = gridY; y < H; y += 40) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(W, y); ctx.stroke(); }\n    for (var i = 0; i < obstacles.length; i++) {\n      var ob = obstacles[i]; ctx.fillStyle = ob.color; ctx.shadowColor = ob.color; ctx.shadowBlur = 15;\n      ctx.beginPath(); ctx.arc(ob.x, ob.y, ob.r, 0, Math.PI * 2); ctx.fill(); ctx.shadowBlur = 0;\n    }\n    ctx.fillStyle = '#00f0ff'; ctx.shadowColor = '#00f0ff'; ctx.shadowBlur = 20;\n    ctx.beginPath(); ctx.arc(player.x, player.y, player.r, 0, Math.PI * 2); ctx.fill(); ctx.shadowBlur = 0;\n  }\n  var lastTime = performance.now();\n  function loop(now) { var dt = (now - lastTime) / 1000; lastTime = now; if (dt > 0.1) dt = 0.1; update(dt); draw(); requestAnimationFrame(loop); }\n  requestAnimationFrame(loop);\n</logic>\n```\n")
        append("Rules: `@kind` uses a key above; `@orientation landscape|portrait|auto` is optional; `<ui>`, `<style>`, `<logic>`, `<data name=\"X\">JSON</data>` may appear in any order; ")
        append("do not write `<html>`, `<head>` or `<body>` inside ```aio (AIO builds them). A complete `<!DOCTYPE html>` page in ```html or ```aio-ark also works seamlessly. One creation per reply unless asked for more.")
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
