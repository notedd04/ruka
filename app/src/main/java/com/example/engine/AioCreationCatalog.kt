package com.example.engine

import org.json.JSONObject

/** One thing AIO knows how to make, with the bar a finished version must clear. */
data class CreationKind(
    val category: CreationCategory,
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
            CreationCategory.GAME, "game", "Arcade and casual games with juice",
            "Cobalt Deflector",
            setOf("game", "arcade", "arcade_game", "platformer", "puzzle", "shooter", "racer", "runner"),
            "passionate visual identity (distinct palette, readable characters/props — not grey boxes or stock geometry), " +
                "immediate playable first frame (title or live scene, never blank), clear one-line goal, on-screen mobile controls, " +
                "pause, juice (hitstop, shake, particles, floating score), rAF loop ~60fps, retry + score; feel hand-authored not generated",
            interactive = true
        ),
        CreationKind(
            CreationCategory.OPEN_WORLD, "open_world", "3D worlds, universes, solar systems & missions",
            "Helios Atlas",
            setOf("open_world", "openworld", "sandbox", "gta", "rpg", "3d", "world", "universe", "cosmos", "solar_system", "galaxy", "nebula", "planet", "space", "black_hole", "astrodynamics"),
            "immediate painted 3D scene on load, procedural CanvasTexture or PBR materials, atmospheric lighting/fog/shaders, smooth orbit/pinch zoom + tap-to-inspect, on-screen control legend, time-warp or mission controls, minimap or jump selector, pause/settings, audio, safe-area HUD, never a black WebGL void",
            interactive = true
        ),
        CreationKind(
            CreationCategory.VISUAL_NOVEL, "story", "Branching stories and interactive fiction",
            "Orbital Relay",
            setOf("story", "novel", "visual_novel", "interactive_fiction", "adventure_text"),
            "title screen, chapter flow with real branching and consequences, text speed, backlog, save/load, multiple endings, ending gallery"
        ),
        CreationKind(
            CreationCategory.MINI_APP, "app", "Tools, trackers, timers, calculators, utilities",
            "Focus Chronometer",
            setOf("app", "mini_app", "widget", "tool", "calculator", "tracker", "timer", "planner", "todo", "notes"),
            "first-run empty state with a sample, create/edit/delete, persistence, undo for destructive actions, search or filter when lists grow, export or copy, keyboard and touch parity, settings that matter"
        ),
        CreationKind(
            CreationCategory.MOTION_GRAPHIC, "motion", "Generative art, animation and visual toys",
            "Harmonic Wave",
            setOf("motion", "motion_art", "motion_graphic", "art", "animation", "generative", "visual"),
            "auto-playing on first frame with a clear visual thesis (not random particles or default cube grids), touch response, " +
                "palette or variation control, pause, never a static image or effortless noise field pretending to be art",
            interactive = true
        ),
        CreationKind(
            CreationCategory.GEOMETRY, "geometry", "Math plots and science explorers (only when asked)",
            "Parametric Garden",
            setOf("geometry", "math", "plot", "graph_plot", "science", "physics_demo", "maths explorer"),
            "ONLY when the user explicitly wants math/science exploration: live parameter controls, readable axes, presets, short explanation — " +
                "never use this kind as a fallback for games, art, or websites"
        ),
        CreationKind(
            CreationCategory.MUSIC_PLAYER, "music", "Players, synths, drum machines, audio tools",
            "Pocket Synth",
            setOf("music", "music_player", "audio", "player", "synth", "drum_machine", "beat", "sequencer"),
            "Web Audio + native AIO.media engine with local scan + online search + instant Web Audio fallback demo tracks, transport controls, live progress/scrubbing, shuffle/repeat, visualizer, volume/mute, latency-safe scheduling"
        ),
        CreationKind(
            CreationCategory.AI_PLAYGROUND, "ai", "Neural and algorithm playgrounds",
            "Neural Garden",
            setOf("ai", "ai_playground", "neural", "playground", "ml", "algorithm"),
            "visible training or search state, speed control, reset, explanation of each knob, honest labelling of what is simulated"
        ),
        CreationKind(
            CreationCategory.UTILITY_DASHBOARD, "dashboard", "Dashboards and control panels",
            "Pulse Board",
            setOf("dashboard", "utility", "utility_dashboard", "control_panel", "monitor", "analytics"),
            "KPI summary with tabular-nums, at least two interactive SVG/Canvas chart types, range selector, touch tooltips, live filter/search, empty/loading states, number formatting, CSV/JSON export via AIO.files.save"
        ),
        CreationKind(
            CreationCategory.PRODUCTION_APP, "production_app", "Multi-screen apps that feel installed",
            "Studio Suite",
            setOf("production", "production_app", "full_app", "full_application", "product", "saas"),
            "adaptive bottom nav (mobile) + side rail (tablet/desktop), 3 to 5 complete deep screens with full CRUD workflows, realistic domain dataset, settings & theme toggle, undoable actions, AIO.saveData persistence, native AIO bridge wiring, zero stub buttons"
        ),
        CreationKind(
            CreationCategory.DOCUMENT, "document", "Documents, reports, resumes, letters, worksheets",
            "Project Brief",
            setOf("document", "doc", "report", "resume", "cv", "letter", "essay", "worksheet", "invoice", "proposal", "handbook", "guide"),
            "real, specific content (no filler), clear editorial typography hierarchy, A4-aware print stylesheet, edit in place, copy text, print or save via AIO.files.save, font size control"
        ),
        CreationKind(
            CreationCategory.PRESENTATION, "presentation", "Slide decks and pitches",
            "Pitch Deck",
            setOf("presentation", "slides", "slide_deck", "deck", "pitch", "pitch_deck", "keynote"),
            "6 to 10 slides with one idea each, swipe/tap/keyboard navigation, progress, overview grid, fullscreen, purposeful transitions, a closing call to action"
        ),
        CreationKind(
            CreationCategory.WEBSITE, "website", "Landing pages, portfolios, personal bios, invitations",
            "Launch Page",
            setOf(
                "website", "site", "landing", "landing_page", "portfolio", "webpage", "page",
                "invitation", "menu", "link_in_bio", "bio", "personal page", "about page", "profile page"
            ),
            "intentional art direction first (limited palette, distinctive type pairing, one signature motion or texture — never generic AI neon gradients or template card grids). " +
                "For personal/bio/portfolio: quiet hierarchy, real voice, optional portrait, restrained interaction (details/accordion or copy button), safe-area padding, reduced-motion respect — do NOT force FAQ, pricing, nav bars, or forms. " +
                "For marketing/landing only: hero, one clear CTA, optional sections, footer, 360px–1120px responsive"
        ),
        CreationKind(
            CreationCategory.DATA_VISUAL, "data_visual", "Charts, infographics, data stories",
            "Quarter in Numbers",
            setOf("data_visual", "chart", "charts", "infographic", "data", "visualization", "visualisation", "data_viz"),
            "data kept in one clearly labelled object so it is easy to replace, honest axes, direct labels, touch tooltips, a one-line takeaway headline"
        ),
        CreationKind(
            CreationCategory.DIAGRAM, "diagram", "Flowcharts, mind maps, architecture and org charts",
            "System Map",
            setOf("diagram", "flowchart", "mindmap", "mind_map", "architecture", "org_chart", "timeline", "graph"),
            "data-driven nodes and edges, automatic layout, pan and pinch-zoom, tap a node for details, highlight connections, fit-to-screen button"
        ),
        CreationKind(
            CreationCategory.QUIZ_FORM, "quiz", "Quizzes, surveys, forms, checklists, flashcards",
            "Quick Quiz",
            setOf("quiz", "form", "survey", "poll", "test", "checklist", "flashcards", "trivia", "questionnaire"),
            "progress indicator, validation with helpful messages, instant feedback, results screen with a shareable summary, retry, answers stored on-device"
        ),
        CreationKind(
            CreationCategory.SIMULATION, "simulation", "Simulations, engines & sandboxes you can poke",
            "Flocking Lab",
            setOf("simulation", "sim", "sandbox_sim", "physics", "boids", "particles", "ecosystem", "cellular_automata", "game_engine", "engine", "level_editor", "scene_editor", "shader_lab"),
            "sliders or inspector for key parameters, mobile-safe collapsible drawers, pause/play/step/reset, live stats, presets, stable frame rate with capped body count, save/export",
            interactive = true
        )
    )

    private val byCategory: Map<CreationCategory, CreationKind> = kinds.associateBy { it.category }
    private val byAlias: Map<String, CreationCategory> = buildMap {
        kinds.forEach { kind ->
            put(kind.key, kind.category)
            kind.aliases.forEach { put(it, kind.category) }
        }
    }

    fun kindFor(category: CreationCategory): CreationKind? = byCategory[category]

    private fun normalise(raw: String): String =
        raw.trim().lowercase().replace(Regex("[\\s\\-/&]+"), "_")

    /** Exact alias lookup. Null when the text is not a known kind. */
    fun resolve(raw: String): CreationCategory? = byAlias[normalise(raw)]

    /** Best guess for finished code when the caller did not (or could not) say what it is. */
    fun inferFromCode(code: String): CreationCategory {
        val lower = code.lowercase()
        val slideCount = Regex("class=\"[^\"]*\\bslide\\b").findAll(lower).count()
        val hasCanvas = lower.contains("<canvas") || lower.contains("requestanimationframe")
        val hasMuseMotion = lower.contains("muse-motion") ||
            lower.contains("window.muse") ||
            Regex("""\bmuse\.(?:createplayer|compile|validate|direct|seedblock|defineseed|riot|posters|drawcanvas|tosvg|shadesolid)\b""").containsMatchIn(lower) ||
            lower.contains("aio.motionstage") ||
            lower.contains("aio.vector.createmotion")
        val hasMotionMarker = Regex("""@kind\s+motion\b|name=["']aio-kind["'][^>]*content=["']motion["']|aio:motion-(?:play|pause|restart)""").containsMatchIn(lower)
        return when {
            lower.contains("pointflow") || lower.contains("pointscape") -> CreationCategory.OPEN_WORLD
            slideCount >= 3 -> CreationCategory.PRESENTATION
            hasMuseMotion || hasMotionMarker -> CreationCategory.MOTION_GRAPHIC
            hasCanvas && (lower.contains("boid") || lower.contains("simulation") || lower.contains("particles")) -> CreationCategory.SIMULATION
            hasCanvas -> CreationCategory.GAME
            lower.contains("<nav") && (lower.contains("<footer") || lower.contains("hero")) -> CreationCategory.WEBSITE
            lower.contains("quiz") || (lower.contains("<form") && lower.contains("required")) -> CreationCategory.QUIZ_FORM
            lower.contains("<svg") && (lower.contains("kpi") || lower.contains("chart")) -> CreationCategory.DATA_VISUAL
            lower.contains("@media print") -> CreationCategory.DOCUMENT
            else -> CreationCategory.MINI_APP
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
        if (!header.matches(lines.firstOrNull()?.trim().orEmpty())) return null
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
    fun qualityNotes(code: String, category: CreationCategory): List<String> {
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
        append("AIO CREATION ENGINE. You run inside a full Chrome-grade hardware-accelerated Android WebView engine (WebGL2, Three.js ES Modules & UMD pre-bundled offline via importmap + unlimited online CDN/npm/REST/WebSocket/WebAudio/IndexedDB/FilePicker/Canvas2D + full native Android hardware bridge `window.AIO`). ")
        append("Build anything that can live on a mobile or tablet screen — deep multi-screen web apps with APK-grade device control, studio music players, editorial websites, interactive data tools, 3D worlds, shaders, native Android Kotlin/Compose specs — complete, production-caliber software, never bare demos or stub prototypes. Kinds (use the key in `kind`):\n")
        kinds.forEach { append("- ${it.key}: ${it.tagline}\n") }
        append("If a request fits none, pick the closest kind and push further; never refuse an ambitious prompt.\n\n")
        append("VISUAL DIRECTION STANDARD (NON-NEGOTIABLE — THIS IS THE PRODUCT):\n")
        append("- Default to ambitious, passionate, hand-authored looking work. The user would rather have fewer features than lifeless output.\n")
        append("- FORBIDDEN as defaults: grey box geometry, wireframe cubes, random particle fields, generic neon-on-black templates, stock card grids, Lorem, \"Click to start\" on empty void, effortless low-energy layouts that look auto-generated.\n")
        append("- Geometry/math explorers ONLY when the user explicitly asks for math/science plots — never as a fallback for games, motion, sites, or apps.\n")
        append("- Art direction: limited palette, distinctive type or character silhouette, one signature moment (motion, texture, lighting, or layout). Editorial dark or paper light is fine when intentional — never default AI-slop gradients.\n")
        append("- First frame must already look finished (title/hero/scene/HUD visible). Gallery thumbnail and phone screen should feel intentional, not prototype.\n")
        append("- Personal/bio pages: voice and craft first — no forced FAQ/nav/pricing. Games: readable subjects + juice, not primitive shapes. Motion: a thesis, not noise.\n")
        append("- Icons: inline SVG when controls need them; pure text pages may skip icon chrome. Reject emoji-as-UI.\n\n")
        append("NATIVE ANDROID ENGINEERING & APK CAPABILITY MODE:\n")
        append("- AIO web apps have the FULL power of a native Android APK through `window.AIO`! Proactively wire real `window.AIO` APIs (media scanning/playback, flashlight, sensors, notifications, alarms, timers, file export, photo picker, device diagnostics, haptics) whenever an app can touch hardware, storage, or background playback — always with graceful fallback when testing off-device.\n")
        append("- When the user explicitly asks for native Android source code (Kotlin, Jetpack Compose, Gradle, Android architecture) rather than an in-app runnable web app: emit production Kotlin 2.x + Material 3 + `ViewModel`/`StateFlow` + `enableEdgeToEdge()` + Compose `testTag`s across clean ```file:app/src/main/java/... blocks with zero deprecated APIs or TODO stubs.\n\n")
        append("3D GAMES, OPEN WORLDS, PBR SHADERS & UNLIMITED WEB CAPABILITIES:\n")
        append("- Full internet & CDN support is enabled: use ES module imports (`<script type=\"module\">` with `import * as THREE from 'three';`, `import { OrbitControls } from 'three/addons/controls/OrbitControls.js';`, `GLTFLoader`, `BufferGeometryUtils`, `EffectComposer`/`UnrealBloomPass` — all bundled offline in the runtime importmap!), external CDN libraries (`esm.sh`, `cdn.jsdelivr.net`, `unpkg.com`), fetch/REST APIs, WebSockets, or `@use three` inside an ```aio header.\n")
        append("- Pair `THREE` with `THREE.ACESFilmicToneMapping`, soft `PCFShadowMap`, atmospheric `FogExp2` / sky dome shader, procedural offscreen `<canvas>` textures (`THREE.CanvasTexture`), custom GLSL shaders, OrbitControls or damped third-person camera, dual-thumb touch controls, and Web Audio.\n")
        append("- Always write plain valid JS inside `<script>` / `<logic>` (NEVER leave TypeScript type annotations like `: THREE.Scene` or `as THREE.Mesh`).\n\n")
        append("MOBILE VIEWPORT, TOUCH START & SAFE-AREA CONTRACT (CRITICAL):\n")
        if (!targetViewportHint.isNullOrBlank()) {
            append("- Actual device screen: $targetViewportHint. Support both narrow portrait phones AND expanded 1120px desktop mode cleanly.\n")
        } else {
            append("- Target narrow handheld phones (~360x780 CSS px portrait, ~780x360 landscape) up to 1120px+ desktop layouts.\n")
        }
        append("- Fullscreen stages fill 100% cleanly: `html, body { width: 100%; height: 100%; min-height: var(--aio-vh, 100dvh); margin: 0; padding: 0; }`. Games & single-frame canvases set `overflow: hidden` on `#app`; scrollable sites/apps allow vertical scroll (`overflow-x: hidden; overflow-y: auto`) without clipping content. Use `box-sizing: border-box` and responsive CSS grids (`repeat(auto-fit, minmax(0, 1fr))` or media queries) so mobile cards never overflow horizontally and desktop mode expands cleanly across all 1120px without sticking to a narrow left column.\n")
        append("- SAFE HUD PADDING: Always position fixed top headers/HUDs with `padding-top: max(12px, var(--aio-safe-top, env(safe-area-inset-top, 12px)))` and bottom bars with `padding-bottom: max(12px, var(--aio-safe-bottom, env(safe-area-inset-bottom, 12px)))` so notches and nav pills never collide.\n")
        append("- TOUCH-FIRST START SCREENS: Never show desktop-only `'Press any key to start'` prompts — always wire `'Tap to Start'` buttons to `pointerdown`/`click`.\n")
        append("- For wide side-scrollers or 3D worlds, declare `@orientation landscape` when landscape fits better.\n\n")
        append("NATIVE BRIDGE (`window.AIO` v2 — full native Android power): Always guard `var AIO = window.AIO;`. Available APIs:\n")
        append("- Core, SaaS DB & UI: `AIO.haptic('tick'|'light'|'medium'|'heavy'|'success'|'error')`, `AIO.setOrientation('landscape'|'portrait'|'auto')`, `AIO.keepScreenOn(bool)`, `AIO.saveData(k,v)` / `AIO.loadData(k,fb)` / `AIO.loadJson(k,fb)` / `AIO.removeData(k)`, `AIO.db.list(col)` / `get(col,id)` / `upsert(col,doc)` / `remove(col,id)` / `clear(col)`, `AIO.getViewport()`, `AIO.toast(msg)`, `AIO.share(title,text)`, `AIO.print(title)` (native Android Print/Save-as-PDF).\n")
        append("- Media & Background Audio: `AIO.media.scanLibrary()`, `AIO.media.searchOnline(q)`, `AIO.media.requestPermission()`, `AIO.media.setQueue(tracks,startIndex)`, `AIO.media.play(track)`, `AIO.media.toggle()`, `AIO.media.pause()`, `AIO.media.resume()`, `AIO.media.next()`, `AIO.media.prev()`, `AIO.media.seekTo(ms)`, `AIO.media.setShuffle(bool)`, `AIO.media.setRepeat('off'|'all'|'one')`, `AIO.media.getState()`, `AIO.media.onStateChange(fn)`. Assets generated via `generate_image` / `generate_voice_audio` / `generate_music_track` also load directly via `https://aio.ark.local/aio-media/<filename>` in `<img>`/`<audio>`/`THREE.TextureLoader`.\n")
        append("- Sensors & Device: `AIO.sensors.start('accelerometer'|'gyroscope'|'magnetometer'|'light'|'step_counter', ms, fn)`, `AIO.sensors.stop(type)`, `AIO.device.flashlight(bool)`, `AIO.device.adjustVolume('up'|'down'|'mute')`, `AIO.device.getVolume()`, `AIO.device.setVolume(0..100)`, `AIO.device.getBattery()`, `AIO.device.getBrightness()`, `AIO.device.setBrightness(0.05..1|-1)`, `AIO.device.getDiagnostics()`.\n")
        append("- Storage Cleanup & App Inspector (Play-policy compliant): `AIO.storage.getStats()` (total/free/used/appCacheBytes), `AIO.storage.clearAppCache()` (safely clears app-owned cache), `AIO.storage.openSystemStorage()`, `AIO.apps.listInstalled()` (launchable apps via `<queries>`), `AIO.apps.getPermissions(packageName)`, `AIO.apps.openSettings(packageName)`.\n")
        append("- Notifications, Pickers & Files: `AIO.notify.show(title, body)`, `AIO.notify.setAlarm(hr, min, label)`, `AIO.notify.setTimer(sec, label)`, `AIO.pickImage()` (Photo Picker -> dataUrl), `AIO.files.save(name, mime, textDataUrlOrBlob)` (supports CSV, JSON, HTML, PNG/WAV Blobs, Uint8Array) / `AIO.files.open(accept)`, `AIO.clipboard.copy(text)` / `AIO.clipboard.read()`, `AIO.requestPermission('camera'|'mic'|'audio'|'notifications')`.\n")
        append("Music Players must wire BOTH `AIO.media` (scan + online + lockscreen queue) AND full stateful Web Audio fallback playback for synth/demo tracks even when `window.AIO` is present, with white/light editorial surface unless user asks for dark.\n")
        append("ITERATIVE EDITING: When `[ACTIVE CREATION SOURCE]` is present, MODIFY AND EXTEND that exact codebase rather than rewriting from scratch.\n\n")
        append("FIRST-FRAME & HUD LAYERING: Paint an active live UI/canvas immediately behind any modal (`z-index: 40` modals vs `z-index: 10` HUD), never emit `alert`/`confirm`/`prompt`, and keep overlay drawers compact (`max-height: 44vh`).\n\n")
        append("PER-KIND COMPLETENESS:\n")
        kinds.forEach { append("- ${it.key}: ${it.completeness}\n") }
        append("\n").append(AioKit.PROMPT).append("\n")
        append("\n").append(AioLibraryCatalog.PROMPT_SUMMARY).append("\n")
        append("\n").append(AioStudioBar.CHECKLIST_PROMPT).append("\n")
        append("\nOUTPUT FORMAT: Single ```aio fence (Line 1 `@kind ...`, zero prose inside the fence; `<ui>`, `<style>`, `<logic>`, `<data name=\"X\">JSON</data>`) OR a complete `<!DOCTYPE html>` page in ```html. Write the complete runnable code with zero skeleton placeholders:\n")
        append("```aio\n@kind production_app\n@title FieldLedger\n@subtitle Native-bridged offline focus & device telemetry suite\n@orientation auto\n@palette #111318 #2563eb #ffffff light crisp\n<ui>\n  <div id=\"app\">\n    <header class=\"topbar\">\n      <div class=\"brand\"><svg width=\"18\" height=\"18\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2.2\" stroke-linecap=\"round\"><circle cx=\"12\" cy=\"12\" r=\"9\"/><polyline points=\"12 7 12 12 15.5 14\"/></svg><span>FieldLedger</span></div>\n      <button id=\"exportBtn\" class=\"ghostBtn\" aria-label=\"Export CSV\"><svg width=\"16\" height=\"16\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\"><path d=\"M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4\"/><polyline points=\"7 10 12 15 17 10\"/><line x1=\"12\" y1=\"15\" x2=\"12\" y2=\"3\"/></svg><span>Export</span></button>\n    </header>\n    <main class=\"workspace\">\n      <section class=\"heroCard\">\n        <div class=\"eyebrow\">ACTIVE SESSION</div>\n        <div id=\"timerReadout\" class=\"clock\">25:00</div>\n        <div class=\"controls\">\n          <button id=\"toggleBtn\" class=\"primaryBtn\"><svg width=\"16\" height=\"16\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><polygon points=\"6,4 20,12 6,20\"/></svg><span>Start Focus</span></button>\n          <button id=\"resetBtn\" class=\"ghostBtn\">Reset</button>\n        </div>\n      </section>\n      <section class=\"logList\" id=\"logList\"></section>\n    </main>\n  </div>\n</ui>\n<style>\n  * { box-sizing: border-box; }\n  #app { width: 100%; min-height: var(--aio-vh, 100dvh); background: #FAF9F6; color: #111318; font-family: Inter, system-ui, sans-serif; padding-top: max(12px, var(--aio-safe-top, 12px)); }\n  .topbar { display: flex; align-items: center; justify-content: space-between; padding: 12px 20px; border-bottom: 1px solid #E5E7EB; background: #FFFFFF; }\n  .brand { display: inline-flex; align-items: center; gap: 8px; font-weight: 700; font-size: 16px; }\n  .workspace { max-width: 960px; margin: 0 auto; padding: 20px; display: grid; gap: 16px; }\n  .heroCard { background: #FFFFFF; border: 1px solid #E5E7EB; border-radius: 18px; padding: 24px; text-align: center; }\n  .eyebrow { font-size: 11px; letter-spacing: 0.1em; color: #6B7280; font-weight: 600; }\n  .clock { font-size: 52px; font-weight: 700; font-variant-numeric: tabular-nums; margin: 8px 0 18px; letter-spacing: -0.03em; }\n  .controls { display: flex; justify-content: center; gap: 10px; }\n  .primaryBtn { display: inline-flex; align-items: center; gap: 8px; background: #2563EB; color: #fff; border: 0; border-radius: 12px; padding: 12px 20px; font-weight: 600; cursor: pointer; }\n  .ghostBtn { display: inline-flex; align-items: center; gap: 6px; background: #F3F4F6; color: #111318; border: 0; border-radius: 12px; padding: 10px 14px; font-weight: 600; cursor: pointer; }\n  .logList { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px; }\n  .logItem { background: #FFFFFF; border: 1px solid #E5E7EB; border-radius: 14px; padding: 14px; display: flex; justify-content: space-between; align-items: center; }\n</style>\n<logic>\n  var AIO = window.AIO || null;\n  var secs = 1500, running = false, timer = null;\n  var logs = (AIO && AIO.loadJson ? AIO.loadJson('fl_logs', null) : null) || [{ name: 'Architecture Spec', mins: 45 }, { name: 'UI Polish Pass', mins: 25 }];\n  var readout = document.getElementById('timerReadout'), toggleBtn = document.getElementById('toggleBtn'), logList = document.getElementById('logList');\n  function fmt(s) { var m = Math.floor(s / 60), r = s % 60; return (m < 10 ? '0' : '') + m + ':' + (r < 10 ? '0' : '') + r; }\n  function renderLogs() { logList.innerHTML = logs.map(function(l) { return '<div class=\"logItem\"><strong>' + l.name + '</strong><span>' + l.mins + ' min</span></div>'; }).join(''); }\n  toggleBtn.addEventListener('click', function() {\n    running = !running; if (AIO && AIO.haptic) AIO.haptic('light');\n    toggleBtn.querySelector('span').textContent = running ? 'Pause' : 'Start Focus';\n    if (running) { timer = setInterval(function() { if (secs > 0) { secs--; readout.textContent = fmt(secs); } else { clearInterval(timer); running = false; if (AIO && AIO.notify) AIO.notify.show('Focus Complete', 'Session logged to FieldLedger'); } }, 1000); }\n    else if (timer) { clearInterval(timer); }\n  });\n  document.getElementById('resetBtn').addEventListener('click', function() { running = false; if (timer) clearInterval(timer); secs = 1500; readout.textContent = fmt(secs); toggleBtn.querySelector('span').textContent = 'Start Focus'; });\n  document.getElementById('exportBtn').addEventListener('click', function() {\n    var csv = 'Task,Minutes\\n' + logs.map(function(l) { return l.name + ',' + l.mins; }).join('\\n');\n    if (AIO && AIO.files && AIO.files.save) AIO.files.save('fieldledger.csv', 'text/csv', csv); else if (AIO && AIO.toast) AIO.toast('Copied CSV export');\n  });\n  renderLogs();\n</logic>\n```\n")
        append("Rules: `@kind` uses a key above; `@orientation landscape|portrait|auto`, `@aspect 16:9|9:16|auto`, `@fps 60`, `@multiplayer local|room|p2p|colyseus|off`, `@target web|itch|crazygames|poki|android`, `@use store,ui,router,charts,dom,motion,sfx,juice,timeline,vector,spatial,stage3d,net,three`, and `@lib gsap,anime,flubber,rive,dotlottie,rough,paper,two,pixi,muse-motion` are optional; `<ui>`, `<style>`, `<logic>`, `<data name=\"X\">JSON</data>`, and optional `<native lang=\"kotlin|java\" file=\"Hook.kt\">` blocks may appear in any order (do not write `<html>`, `<head>` or `<body>` inside ```aio); declarative `data-aio-sfx`, `data-aio-haptic`, `data-aio-juice`, `data-aio-share`, `data-aio-action` attributes auto-wire sound, juice, and Kotlin/Java bridges. A complete `<!DOCTYPE html>` page in ```html or ```aio-ark also works seamlessly.")
    }

    private fun refine(instruction: String) =
        "Revise your last creation: " + instruction + ". Keep everything that already works and the established design direction unless told to change it. " +
            "Send the COMPLETE updated file in a single ```aio fence, with one line on what changed."

    /** Follow-up chips for a creation: label to the full request sent back to the model. */
    fun refinements(category: CreationCategory): List<Pair<String, String>> {
        val common = listOf(
            "New direction" to refine("reimagine it with a completely different art direction (new palette, typography, layout metaphor and motion) while keeping every feature and all content"),
            "Bolder" to refine("push the visual design much further: stronger typography, richer depth, a more distinctive layout and one unforgettable signature moment"),
            "Add sound" to refine("add synthesised sound and haptics for every meaningful action, with a mute toggle that persists"),
            "Add settings" to refine("add a proper settings sheet with the options that matter for this creation, saved on-device")
        )
        val extra = when (category) {
            CreationCategory.GAME, CreationCategory.OPEN_WORLD -> listOf(
                "Make it peak" to refine("upgrade to peak quality: procedural sprites/textures or layered rigs, strong value contrast, aio.juice (hitstop, shake, flash, particles, floating text), aio.sfx.fx combo audio, haptic feedback, and a live animated title screen"),
                "2D↔3D switch" to refine("add a seamless orthographic-to-perspective camera transition toggle using aio.stage3d.createHybridCamera with HD-2D lit sprite depth and smooth easing"),
                "Horror vibe" to refine("transform atmosphere with aio.stage3d.horrorRig (FogExp2, flickering spot, flashlight cone) and aio.spatial HRTF 3D audio (corridor reverb, occlusion low-pass, heartbeat/drone tension)"),
                "Vector rigs" to refine("upgrade characters and VFX with aio.vector (drawPath reveals, SVG path morphs, springs, articulated 2D bone rigs with sway)"),
                "Motion intro" to refine("add a slick multi-beat aio.timeline intro/showreel sequence with kinetic title typography, palette shift, sound-synced cuts, and a Skip/Tap-to-Start button"),
                "Play with friends" to refine("add @multiplayer room using aio.net with a crisp Host/Join room-code lobby, honest transport mode badge, instant Local 2P/pass-and-play or Solo-vs-Bots fallback, and end-of-round rematch scoreboard"),
                "Prep to sell" to refine("add @target itch store readiness: try/catch safe storage, visible mute/pause/retry controls, crisp aspect framing, shareable score card hook, clean credits/AI-disclosure note, and zero external requests"),
                "Juice it up" to refine("add game feel: screen shake, particles, hit flash, trails, easing and haptics on every impact and pickup"),
                "More depth" to refine("add levels or waves with a difficulty curve, a clear goal, and a reward at the end of each")
            )
            CreationCategory.PRESENTATION -> listOf("Speaker notes" to refine("add speaker notes and a presenter view"))
            CreationCategory.WEBSITE -> listOf("More sections" to refine("add testimonials, a gallery and a stronger closing section with real, specific content"))
            CreationCategory.DATA_VISUAL, CreationCategory.UTILITY_DASHBOARD -> listOf("Add insights" to refine("add an insights panel that explains what the numbers mean in plain language"))
            else -> emptyList()
        }
        return extra + common
    }
}
