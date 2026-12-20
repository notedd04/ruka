package com.example.engine

import com.example.ui.components.ArtifactCategory

/**
 * A compact, composable domain engineering skill injected on demand into AIO's prompt
 * so ambitious short prompts ("create me the universe", "create me a game engine",
 * "create me a full music player") receive deep, production-grade architectural patterns
 * without bloating unrelated chats or destabilizing Web Session streams.
 */
data class AioDomainSkill(
    val id: String,
    val title: String,
    val category: ArtifactCategory,
    val keywords: Regex,
    val instructions: String
)

object AioSkillRegistry {

    val SKILLS: List<AioDomainSkill> = listOf(
        AioDomainSkill(
            id = "cosmos_3d",
            title = "Cosmic, Universe & Orbital 3D Simulation",
            category = ArtifactCategory.THREE_D_MODEL,
            keywords = Regex(
                """\b(?:universe|cosmos|solar\s*system|galaxy|galaxies|nebula|black\s*hole|star\s*system|milky\s*way|planet(?:s|ary)?|exoplanet|saturn|jupiter|mars|astronomy|astrodynamics|orbital|orbit|constellation|big\s*bang|supernova|comet|asteroid)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Use Three.js (`THREE`, bundled offline via importmap) with `ACESFilmicToneMapping`, `THREE.AdditiveBlending` starfield/nebula/corona shaders, and procedural offscreen `<canvas>` textures (`THREE.CanvasTexture`) for realistic surface bands, craters, clouds, continents, ice caps, and translucent Saturn/Uranus ring alpha maps.
                - Drive real orbital mechanics (Keplerian elliptical orbits + axial tilt + sidereal spin + moons + asteroid belt `InstancedMesh` capped cleanly for 60fps mobile WebGL2).
                - Provide a smooth mobile-first HUD: collapsible body selector chips, Time-Warp scrubber (`Pause`, `1x`, `100x`, `10,000x`, reverse/reset), camera lock-on (`tap any planet` to fly smoothly and inspect real telemetry: diameter, orbit period, moons, gravity, surface temp, description), orbit line toggle, and scale-jump selector (Solar System / Galaxy / Deep Field when building a universe).
                - Ensure full touch ergonomics (`OrbitControls` pinch-zoom + 1-finger orbit + double-tap reset) and crisp dark observatory aesthetics with zero flat neon box slop.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "mobile_game_engine",
            title = "Mobile-First Game Engine & Small-Screen Studio",
            category = ArtifactCategory.GAME,
            keywords = Regex(
                """\b(?:game\s*engine|engine\s*editor|level\s*editor|scene\s*editor|tile\s*map\s*editor|shader\s*(?:editor|studio|lab)|sprite\s*editor|physics\s*engine|ecs\s*engine|2d\s*engine|3d\s*engine|make\s+(?:a\s+)?(?:game\s*)?studio)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Design strictly for narrow mobile portrait (~360px CSS width) AND expanded tablets/desktop: NEVER squeeze 3 desktop columns onto a phone screen!
                - Mobile Studio Layout: full-bleed DPR-scaled live `<canvas>` viewport at top/center, compact safe-area top transport bar (`Play / Pause / Step / Reset`, Undo/Redo, FPS & entity counter, `Export HTML` + `Save` via `AIO.files.save` / `AIO.saveData`), and a clean bottom tab switcher (`Scene`, `Inspector`, `Assets`, `Code/Events`) opening a smooth collapsible drawer (`<=42vh`) so the canvas always stays visible and editable.
                - Real Engine Core: entity-component scene graph (add/duplicate/delete/reorder entities, transform/physics/collider/color/shape/sprite/behavior properties), fixed-timestep loop (`dt <= 0.05s`), camera pan/zoom & tap-to-select gizmo on canvas, real AABB/circle physics + gravity/bounce/drag, WebAudio procedural SFX triggers, and rule/script presets (platformer jumper, top-down shooter, bouncing physics toy, collector).
                - Playtest Mode: immediately hides editor chrome, activates responsive virtual touch controls (left floating thumbstick / D-pad + right action buttons, 48px+ targets), and returns cleanly to Edit mode with state restored.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "music_studio",
            title = "Studio Music Player & WebAudio Workbench",
            category = ArtifactCategory.MUSIC_AUDIO,
            keywords = Regex(
                """\b(?:music\s*player|audio\s*player|mp3\s*player|media\s*player|spotify|apple\s*music|soundcloud|podcast|playlist|synth|synthesizer|sequencer|drum\s*machine|beat\s*maker|daw|piano|turntable|equalizer|mixer|sampler|lo-?fi\s*player|radio)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Wire dual-mode playback: integrate `window.AIO.media` (`scanLibrary`, `searchOnline`, `setQueue`, `play`, `toggle`, `next`, `prev`, `seekTo`, `setShuffle`, `setRepeat`, `onStateChange`) AND a real offline WebAudio polyphonic synthesis engine (oscillator/filter/envelope DSP, real-time FFT frequency visualizer canvas, scrubbable progress clock, working volume/mute & parametric EQ sliders) so audio plays reliably even before local media is imported.
                - Full Player UX: bottom mini-player + expandable Now Playing sheet, queue reordering/remove, favorites/starred filter, playlists CRUD persisted via `AIO.saveData` + `localStorage`, search/filter library, synchronized lyrics/notes tab, sleep timer (`AIO.notify.setTimer`), and keyboard/media parity.
                - Default to crisp editorial light studio surface (`#FAF9F6` / `#FFFFFF`, deep ink `#111318`, single refined accent) with generous album art and `tabular-nums` timestamps unless the user asks for dark mode.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "production_app",
            title = "Production Multi-Screen App & Workspace",
            category = ArtifactCategory.APP_SOFTWARE,
            keywords = Regex(
                """\b(?:full\s*app|complete\s*app|operating\s*system|desktop\s*os|mobile\s*os|browser|file\s*manager|email\s*client|chat\s*app|notes?\s*app|finance|budget|expense|banking|habit|fitness|workout|nutrition|recipe|calendar|kanban|crm|dashboard|analytics|store|shop|marketplace|weather\s*app|map\s*app|clock|alarm|timer|calculator|ide|code\s*editor)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Build an installed-grade multi-screen app from first principles: responsive bottom nav bar on `<768px` mobile (48px+ touch targets) and clean side rail on `>=768px` tablet/desktop, 3–5 genuinely deep screens with zero stubs or dead buttons.
                - Complete Data Flow: real interactive state schema (no Lorem Ipsum or dead placeholders), full create/edit/delete CRUD with inline validation, instant search/filter/sort, undo snackbar on destructive deletes, `AIO.saveData` + `localStorage` persistence, and JSON/CSV export via `AIO.files.save`.
                - Intentional Art Direction: cohesive color tokens (`prefers-color-scheme` aware), 1px structural hairlines, crisp typographic hierarchy, `tabular-nums` on every metric/currency/timer, inline `<svg viewBox="0 0 24 24">` icons everywhere.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "simulation_lab",
            title = "Interactive Physics & Systems Simulation",
            category = ArtifactCategory.THREE_D_MODEL,
            keywords = Regex(
                """\b(?:simulation|sim\s*lab|fluid|water\s*sim|sand\s*box|falling\s*sand|particle\s*(?:sim|system|life)|boids|flocking|ecosystem|evolution|cellular\s*automata|game\s*of\s*life|chemistry|molecule|wave\s*sim|weather\s*sim|traffic\s*sim|city\s*sim|ecosystem|anatomy|physics\s*lab)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Paint an alive, interactive DPR-scaled canvas/WebGL world on frame 1 with touch/drag poking, emitter/brush tools, and capped body counts for smooth 60fps on mobile phones.
                - Provide clean collapsible parameter sliders (gravity/speed/density/temperature/count/rules), Play/Pause/Step/Reset transport, curated presets that transform the simulation dramatically, and live compact telemetry (`tabular-nums`).
                - Briefly explain the physical or algorithmic rule being simulated right inside the info sheet so the user learns as they experiment.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "game_craft",
            title = "Polished Mobile-First Game Craft",
            category = ArtifactCategory.GAME,
            keywords = Regex(
                """\b(?:game|arcade|platformer|shooter|racer|racing|puzzle|snake|tetris|flappy|roguelike|rpg|open\s*world|sandbox|chess|pong|runner|tower\s*defense|survivor|adventure|fighter|horror|mystery|card\s*game)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Complete Game Loop: live animated title stage (no blank black screen!), touch-first `"Tap to Start"` button (never `"Press any key"`), clear first-10-second affordance, pause/resume/settings/mute modal, progressive difficulty curve, escalating rewards/combos, game-over recap with best score persisted via `AIO.saveData`/`localStorage`, and instant zero-latency retry.
                - Game Feel & Mobile Ergonomics: hit-stop/screen-shake/particles/trails/easing, synthesized WebAudio SFX + `AIO.haptic(...)` feedback, responsive virtual thumbstick/swipe/tap zones with 48px+ targets and safe-area HUD padding (`env(safe-area-inset-top/bottom)`).
            """.trimIndent()
        )
    )

    /**
     * Returns up to [maxSkills] best-matching engineering skills for [prompt],
     * keeping prompt injection lean and directly relevant.
     */
    fun matchSkills(prompt: String, maxSkills: Int = 2): List<AioDomainSkill> {
        val text = prompt.trim()
        if (text.isBlank()) return emptyList()
        val lower = text.lowercase()
        val scored = SKILLS.mapNotNull { skill ->
            val hits = skill.keywords.findAll(lower).count()
            if (hits == 0) return@mapNotNull null
            // Boost highly specific visionary skills so "game engine" picks mobile_game_engine before generic game_craft
            val specificityBoost = when (skill.id) {
                "cosmos_3d" -> 6
                "mobile_game_engine" -> 8
                "music_studio" -> 5
                "simulation_lab" -> 3
                "production_app" -> 2
                else -> 1
            }
            skill to (hits * 10 + specificityBoost)
        }.sortedByDescending { it.second }

        return scored.map { it.first }.take(maxSkills.coerceIn(1, 3))
    }

    /**
     * Formats matched skills into a compact, zero-fluff engineering brief ready for system prompts.
     */
    fun formatSkillsBlock(skills: List<AioDomainSkill>, compactForWebSession: Boolean = false): String {
        if (skills.isEmpty()) return ""
        return buildString {
            append("ACTIVE DOMAIN SKILLS (apply directly with zero placeholder shortcuts):\n")
            skills.forEach { skill ->
                append("## ").append(skill.title).append('\n')
                val body = if (compactForWebSession) {
                    skill.instructions.lines().take(3).joinToString("\n")
                } else {
                    skill.instructions
                }
                append(body).append("\n\n")
            }
        }.trimEnd()
    }

    /**
     * Detects whether a prompt describes an ambitious cosmic/universe simulation.
     */
    fun isCosmicPrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "cosmos_3d" }?.keywords?.containsMatchIn(prompt) == true

    /**
     * Detects whether a prompt asks to build a game engine, level editor, or creative studio.
     */
    fun isGameEnginePrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "mobile_game_engine" }?.keywords?.containsMatchIn(prompt) == true

    /**
     * Detects whether a prompt asks for a full music/audio studio or player.
     */
    fun isMusicStudioPrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "music_studio" }?.keywords?.containsMatchIn(prompt) == true
}
