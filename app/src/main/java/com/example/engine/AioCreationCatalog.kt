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

    private val CURATED_CDN_HOSTS = setOf(
        "cdn.jsdelivr.net",
        "unpkg.com",
        "cdnjs.cloudflare.com",
        "esm.sh"
    )
    private val EXTERNAL_RESOURCE = Regex("(?:src|href)\\s*=\\s*[\"'](https?://[^\"'\\s>]+)|@import\\s+url\\(\\s*[\"']?(https?://[^\"'\\s)]+)", RegexOption.IGNORE_CASE)
    private val BROWSER_DIALOG = Regex("\\b(?:alert|confirm|prompt)\\s*\\(")
    private val PLACEHOLDER = Regex("lorem ipsum|\\bTODO\\b|your text here|coming soon", RegexOption.IGNORE_CASE)

    fun isCuratedCdnUrl(url: String): Boolean {
        val host = url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
        return host in CURATED_CDN_HOSTS
    }

    /** Cheap static checks on finished code. Short, human-readable, at most four. */
    fun qualityNotes(code: String, category: ArkCategory): List<String> {
        val notes = mutableListOf<String>()
        val externalMatches = EXTERNAL_RESOURCE.findAll(code).map { m ->
            m.groupValues[1].ifBlank { m.groupValues[2] }
        }.toList()
        if (externalMatches.isNotEmpty()) {
            val allCurated = externalMatches.all { isCuratedCdnUrl(it) }
            val hasOfflineFallback = code.contains("THREE", ignoreCase = true) ||
                code.contains("importmap", ignoreCase = true)
            if (!allCurated && !hasOfflineFallback) {
                notes += "Loads files from the internet (requires connection when running)."
            }
        }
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
        append("AIO CREATION ENGINE. You run inside a full Chrome-grade hardware-accelerated Android WebView engine (WebGL2, Three.js ES Modules & UMD pre-bundled offline via importmap + unlimited online CDN/npm/REST/WebSocket/WebAudio/IndexedDB/FilePicker/Canvas2D + native Android bridge `window.AIO`). ")
        append("Build anything that can live on a mobile or tablet screen — complete 3D games, physics sandboxes, shaders, interactive web apps, API dashboards, audio synths — finished, playable, visually rich software, never bare prototypes. Kinds (use the key in `kind`):\n")
        kinds.forEach { append("- ${it.key}: ${it.tagline}\n") }
        append("If a request fits none, pick the closest kind and push further; never refuse an ambitious prompt.\n\n")
        append("3D GAMES, OPEN WORLDS, PBR SHADERS & UNLIMITED WEB CAPABILITIES:\n")
        append("- Full internet & CDN support is enabled: you may use ES module imports (`<script type=\"module\">` with `import * as THREE from 'three';` and `import { OrbitControls } from 'three/addons/controls/OrbitControls.js';` — `'three'` and `'three/addons/'` are also bundled offline in the runtime importmap!), classic `<script src=\"https://cdn.jsdelivr.net/npm/three@0.160.0/build/three.min.js\"></script>`, external CDN libraries (`esm.sh`, `cdn.jsdelivr.net`, `unpkg.com`), fetch/REST APIs, WebSockets, or `@use three` inside an ```aio header.\n")
        append("- Always pair `THREE` with rich procedural craft: `THREE.ACESFilmicToneMapping`, soft `PCFShadowMap`, atmospheric `FogExp2` / sky dome shader, procedural offscreen `<canvas>` albedo + bump/roughness textures (`THREE.CanvasTexture`), custom GLSL `ShaderMaterial` water/rim/glow effects, OrbitControls or third-person/first-person damped camera, responsive dual-thumb touch controls (analog stick driving movement + right-side swipe camera + action buttons), and synthesized Web Audio.\n")
        append("- For maximum reliability when offline, prefer standard `three` + `three/addons/controls/OrbitControls.js` + `three/addons/loaders/GLTFLoader.js` + procedural textures (which work 100% offline AND online).\n")
        append("- Ensure valid plain JavaScript syntax (NEVER leave TypeScript type annotations like `: THREE.Scene` or `as THREE.Mesh` inside `<script>` tags).\n\n")
        append("CRAFT & COMPLETENESS BAR:\n")
        append("- For apps & websites: multi-view navigation, 8px spacing grid, crisp inline `<svg viewBox=\"0 0 24 24\">` icons (zero emoji UI chrome), live search/filter, undoable actions, realistic domain data (never Lorem Ipsum), light/dark themes, and persistent `AIO.saveData` / `aio.store`.\n")
        append("- For motion/video (`motion` / `animation`): multi-scene 60fps keyframe timeline with play/pause/scrubber, cubic easing, Web Audio sync, and PNG / `MediaRecorder` WebM export where supported.\n")
        append("- For 2D platformers / arcade games: procedural offscreen pixel/vector sprites (never plain flat boxes), parallax backgrounds, coyote time, jump buffering, enemies, pickups, particles, screen shake, and Web Audio SFX.\n\n")
        append("MOBILE VIEWPORT, TOUCH START & SAFE-AREA CONTRACT (CRITICAL):\n")
        if (!targetViewportHint.isNullOrBlank()) {
            append("- Actual device screen: $targetViewportHint. Design for this exact viewport and both orientations.\n")
        } else {
            append("- Target narrow handheld phones (~360x780 CSS px portrait, ~780x360 landscape) up to tablets.\n")
        }
        append("- Fullscreen stages MUST fill 100% of the screen: `html, body { width: 100%; height: 100%; height: var(--aio-vh, 100dvh); margin: 0; padding: 0; overflow: hidden; }`. Every ancestor wrapping `<canvas>` MUST have explicit `height: 100%`. Use `box-sizing: border-box` and responsive CSS grids (`grid-template-columns: repeat(auto-fit, minmax(0, 1fr))`) so cards and toolbars never overflow horizontally. Size renderer/canvas backing pixels from `Math.max(rect.width, window.innerWidth)` x `Math.max(rect.height, window.innerHeight)` with DPR capped at `Math.min(window.devicePixelRatio || 1, 2)` on boot and `resize` / `aio-viewport`.\n")
        append("- SAFE HUD PADDING: Always position fixed top HUD bars with `top: calc(max(12px, var(--aio-safe-top, env(safe-area-inset-top, 16px))))` so score counters never overlap the status bar or camera cutout.\n")
        append("- TOUCH-FIRST START SCREENS: Never show desktop-only `'Press any key to start'` prompts — always render a clear `'Tap to Start'` button wired to `pointerdown`/`click` (and optionally keyboard fallback).\n")
        append("- For wide side-scrollers or 3D worlds, declare `@orientation landscape` when landscape fits better.\n\n")
        append("NATIVE BRIDGE (`window.AIO` v2 — full native Android power): Always guard `var AIO = window.AIO;`. Available APIs:\n")
        append("- Core & UI: `AIO.haptic('tick'|'light'|'medium'|'heavy'|'success'|'error')`, `AIO.setOrientation('landscape'|'portrait'|'auto')`, `AIO.keepScreenOn(bool)`, `AIO.saveData(k,v)` / `AIO.loadData(k,fb)` / `AIO.loadJson(k,fb)` / `AIO.removeData(k)`, `AIO.getViewport()`, `AIO.toast(msg)`, `AIO.share(title,text)`.\n")
        append("- Media & Background Audio: `AIO.media.scanLibrary()` (returns Promise<{permissionGranted,tracks:[{id,title,artist,album,durationMs,uri,artwork,source}]}>), `AIO.media.searchOnline(q)` (Promise<{tracks}>), `AIO.media.requestPermission()` (Promise<bool>), `AIO.media.setQueue(tracks,startIndex)`, `AIO.media.play(track)`, `AIO.media.toggle()`, `AIO.media.pause()`, `AIO.media.resume()`, `AIO.media.next()`, `AIO.media.prev()`, `AIO.media.seekTo(ms)`, `AIO.media.setShuffle(bool)`, `AIO.media.setRepeat('off'|'all'|'one')`, `AIO.media.getState()`, `AIO.media.onStateChange(fn)`.\n")
        append("- Sensors & Device: `AIO.sensors.start('accelerometer'|'gyroscope'|'magnetometer'|'light'|'step_counter', ms, fn)`, `AIO.sensors.stop(type)`, `AIO.device.flashlight(bool)`, `AIO.device.adjustVolume('up'|'down'|'mute')`, `AIO.device.getDiagnostics()` (battery, network, screen, model).\n")
        append("- Notifications, Pickers & Storage: `AIO.notify.show(title, body)`, `AIO.notify.setAlarm(hr, min, label)`, `AIO.notify.setTimer(sec, label)`, `AIO.pickImage()` (Promise<dataUrl> via Photo Picker), `AIO.files.save(name, mime, textOrDataUrl)` / `AIO.files.open(accept)` (Promise), `AIO.clipboard.copy(text)` / `AIO.clipboard.read()`, `AIO.requestPermission('camera'|'mic'|'audio'|'notifications')`.\n")
        append("Whenever building a Music Player, match clean white editorial surface or user reference styling, wire `AIO.media.scanLibrary()` + `AIO.media.searchOnline()` + `AIO.media.setQueue()` with lockscreen notification playback AND an instant Web Audio fallback demo track.\n")
        append("ITERATIVE EDITING: When `[ACTIVE CREATION SOURCE]` is present, MODIFY AND EXTEND that exact codebase rather than rewriting from scratch.\n\n")
        append("FIRST-FRAME & HUD LAYERING: Paint an actively animating scene immediately behind any translucent glass title/start card (never a static box over a black void), hide gameplay HUD buttons while `.overlay` is active (`z-index: 40` modals vs `z-index: 10` HUD), never emit `alert`/`confirm`/`prompt`, and keep control drawers compact (`max-height: 44vh`) so >=56% of the canvas stays visible.\n\n")
        append("PER-KIND COMPLETENESS:\n")
        kinds.forEach { append("- ${it.key}: ${it.completeness}\n") }
        append("\n").append(AioKit.PROMPT).append("\n")
        append("\n").append(AioStudioBar.CHECKLIST_PROMPT).append("\n")
        append("\nOUTPUT FORMAT: Single ```aio fence (Line 1 `@kind ...`, zero prose inside the fence; `<ui>`, `<style>`, `<logic>`, `<data name=\"X\">JSON</data>`) OR a complete `<!DOCTYPE html>` page in ```html. Write the complete runnable code with zero skeleton placeholders:\n")
        append("```aio\n@kind game\n@title Cyber Surge\n@subtitle Neon runner with touch controls & Web Audio\n@orientation portrait\n@palette #00f0ff #ff0055 #0b0f19 dark cool\n<ui>\n  <div id=\"app\">\n    <canvas id=\"gameCanvas\"></canvas>\n    <div id=\"hud\">\n      <div id=\"scoreBox\">SHARDS <span id=\"scoreVal\">0</span></div>\n      <div id=\"hpBar\"><div id=\"hpFill\"></div></div>\n    </div>\n    <div id=\"startModal\" class=\"overlay\">\n      <h1>CYBER SURGE</h1>\n      <p>Drag across the lane to dodge rogue nodes and gather solar shards.</p>\n      <button id=\"startBtn\" data-aio-start=\"1\">Enter Arena</button>\n    </div>\n    <div id=\"gameOverModal\" class=\"overlay hidden\">\n      <h2>SIGNAL LOST</h2>\n      <p>Final Shards: <span id=\"finalScore\">0</span></p>\n      <button id=\"retryBtn\">Retry Sector</button>\n    </div>\n  </div>\n</ui>\n<style>\n  #app { width: 100%; height: 100%; position: relative; background: var(--bg); font-family: system-ui, sans-serif; overflow: hidden; }\n  canvas { display: block; width: 100%; height: 100%; }\n  .overlay { position: absolute; inset: 0; background: rgba(5,6,12,0.82); backdrop-filter: blur(12px); display: flex; flex-direction: column; align-items: center; justify-content: center; z-index: 40; padding: 24px; text-align: center; }\n  .overlay.hidden { display: none; }\n  h1 { font-size: 30px; font-weight: 800; color: var(--accent); margin: 0 0 8px 0; text-shadow: 0 0 20px var(--accent); }\n  h2 { font-size: 26px; font-weight: 800; color: #ff0055; margin: 0 0 8px 0; }\n  p { color: var(--text); font-size: 14px; margin: 0 0 24px 0; opacity: 0.85; max-width: 280px; }\n  button { background: var(--accent); color: #0b0f19; font-weight: 700; font-size: 15px; border: none; padding: 14px 32px; border-radius: 999px; cursor: pointer; box-shadow: 0 0 25px var(--accent); }\n  #hud { position: absolute; top: calc(max(16px, var(--aio-safe-top, 16px))); left: 16px; right: 16px; display: flex; justify-content: space-between; align-items: center; pointer-events: none; z-index: 10; }\n  #scoreBox { font-weight: 800; font-size: 16px; color: #fff; letter-spacing: 1px; }\n  #hpBar { width: 100px; height: 8px; background: rgba(255,255,255,0.15); border-radius: 4px; overflow: hidden; }\n  #hpFill { width: 100%; height: 100%; background: #10b981; transition: width 0.2s; }\n</style>\n<logic>\n  var canvas = document.getElementById('gameCanvas');\n  var ctx = canvas.getContext('2d');\n  var scoreVal = document.getElementById('scoreVal');\n  var hpFill = document.getElementById('hpFill');\n  var finalScore = document.getElementById('finalScore');\n  var startModal = document.getElementById('startModal');\n  var gameOverModal = document.getElementById('gameOverModal');\n  var startBtn = document.getElementById('startBtn');\n  var retryBtn = document.getElementById('retryBtn');\n  var W = window.innerWidth || 360, H = window.innerHeight || 640;\n  var dpr = Math.min(window.devicePixelRatio || 1, 2);\n  canvas.width = W * dpr; canvas.height = H * dpr; ctx.setTransform(dpr, 0, 0, dpr, 0, 0);\n  var state = 'MENU', score = 0, hp = 100, player = { x: W/2, y: H - 120, r: 22 }, obstacles = [];\n  var touchX = W / 2;\n  window.addEventListener('pointermove', function(e) { touchX = e.clientX; });\n  window.addEventListener('pointerdown', function(e) { touchX = e.clientX; if (window.AIO && AIO.haptic) AIO.haptic('light'); });\n  startBtn.addEventListener('click', function() { startModal.classList.add('hidden'); state = 'PLAYING'; score = 0; hp = 100; hpFill.style.width = '100%'; obstacles = []; if (window.AIO && AIO.haptic) AIO.haptic('success'); });\n  retryBtn.addEventListener('click', function() { gameOverModal.classList.add('hidden'); state = 'PLAYING'; score = 0; hp = 100; hpFill.style.width = '100%'; obstacles = []; if (window.AIO && AIO.haptic) AIO.haptic('medium'); });\n  function spawnObstacle() { obstacles.push({ x: Math.random() * (W - 60) + 30, y: -40, r: Math.random() * 18 + 16, vy: Math.random() * 3 + 4, color: Math.random() > 0.5 ? '#00f0ff' : '#ff0055' }); }\n  var lastSpawn = 0;\n  function update(dt) {\n    if (state !== 'PLAYING') return;\n    score += Math.round(dt * 60); scoreVal.textContent = score;\n    player.x += (touchX - player.x) * 0.2; player.x = Math.max(30, Math.min(W - 30, player.x));\n    lastSpawn += dt; if (lastSpawn > 0.7) { spawnObstacle(); lastSpawn = 0; }\n    for (var i = obstacles.length - 1; i >= 0; i--) {\n      var ob = obstacles[i]; ob.y += ob.vy;\n      if (Math.hypot(player.x - ob.x, player.y - ob.y) < player.r + ob.r) {\n        hp -= 25; hpFill.style.width = Math.max(0, hp) + '%'; if (window.AIO && AIO.haptic) AIO.haptic('heavy'); obstacles.splice(i, 1);\n        if (hp <= 0) { state = 'GAMEOVER'; finalScore.textContent = score; gameOverModal.classList.remove('hidden'); }\n        continue;\n      }\n      if (ob.y > H + 50) obstacles.splice(i, 1);\n    }\n  }\n  function draw() {\n    ctx.fillStyle = '#0b0f19'; ctx.fillRect(0, 0, W, H);\n    ctx.strokeStyle = 'rgba(0, 240, 255, 0.08)'; ctx.lineWidth = 1;\n    var gridY = (Date.now() * 0.15) % 40;\n    for (var y = gridY; y < H; y += 40) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(W, y); ctx.stroke(); }\n    for (var i = 0; i < obstacles.length; i++) { var ob = obstacles[i]; ctx.fillStyle = ob.color; ctx.beginPath(); ctx.arc(ob.x, ob.y, ob.r, 0, Math.PI * 2); ctx.fill(); }\n    ctx.fillStyle = '#00f0ff'; ctx.beginPath(); ctx.arc(player.x, player.y, player.r, 0, Math.PI * 2); ctx.fill();\n  }\n  var lastTime = performance.now();\n  function loop(now) { var dt = (now - lastTime) / 1000; lastTime = now; if (dt > 0.1) dt = 0.1; update(dt); draw(); requestAnimationFrame(loop); }\n  requestAnimationFrame(loop);\n</logic>\n```\n")
        append("Rules: `@kind` uses a key above; `@orientation landscape|portrait|auto` and `@use store,ui,sfx,three` are optional; `<ui>`, `<style>`, `<logic>`, `<data name=\"X\">JSON</data>` may appear in any order; do not write `<html>`, `<head>` or `<body>` inside ```aio. A complete `<!DOCTYPE html>` page in ```html or ```aio-ark also works seamlessly.")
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
