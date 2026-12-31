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
            title = "Production Multi-Screen SaaS App & Workspace",
            category = ArtifactCategory.APP_SOFTWARE,
            keywords = Regex(
                """\b(?:saas|full\s*app|complete\s*app|operating\s*system|desktop\s*os|mobile\s*os|browser|file\s*manager|email\s*client|chat\s*app|notes?\s*app|finance|budget|expense|invoice|billing|subscription|banking|habit|fitness|workout|nutrition|recipe|calendar|kanban|crm|erp|inventory|booking|pos|dashboard|analytics|store|shop|ecommerce|marketplace|weather\s*app|map\s*app|clock|alarm|timer|calculator|ide|code\s*editor)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Build an installed-grade multi-screen SaaS app from first principles: responsive bottom nav bar on `<768px` mobile (48px+ touch targets) and clean side rail on `>=768px` tablet/desktop (`@use store,ui,router,charts`), 3–5 genuinely deep views with zero stub buttons.
                - Complete Data & Native Android Flow: real interactive schema persisted via `AIO.db.list/upsert/remove` (or `AIO.saveData` + `localStorage`), full create/edit/delete CRUD with inline validation, instant search/filter/sort, undo toast on destructive deletes, live SVG analytics (`aio.charts.line/bar/donut`), photo import (`AIO.pickImage`), document import (`AIO.files.open`), JSON/CSV/Blob export (`AIO.files.save`), and native PDF/print (`AIO.print`) + share (`AIO.share`).
                - Intentional Art Direction: cohesive design tokens (`prefers-color-scheme` aware), 1px structural hairlines, crisp typographic hierarchy, `tabular-nums` on every metric/currency/timer, inline `<svg viewBox="0 0 24 24">` icons everywhere.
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
            id = "motion_director",
            title = "Muse Motion 3.0 Director & Kinetic Sequence",
            category = ArtifactCategory.ANIMATION_MOTION,
            keywords = Regex(
                """\b(?:muse(?:\s*motion)?|living\s*ink|motion\s*graphics?|motion\s*design|motion\s*piece|showreel|reel|launch\s*video|product\s*video|brand\s*film|short\s*film|explainer|title\s*sequence|intro(?:\s*animation)?|outro|opener|bumper|teaser|promo(?:\s*video)?|logo\s*(?:reveal|anim(?:ation)?)|kinetic\s*type|kinetic\s*typography|animate(?:d)?|animation(?:s)?|animated\s*card|animated\s*poster|poster|loop(?:ing)?|storyboard|cutscene|trailer|visual\s*story|timeline\s*animation|choreograph(?:y|ed)?|lyric\s*video|music\s*video)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - PICK THE RIGHT ENGINE FIRST (never force the wrong engine or invent fake APIs!):
                  1. **Pure HTML5 `<canvas>` 2D** (DPR-scaled, `requestAnimationFrame` beat-by-beat timeline with easing, squash/stretch, speed lines, camera zoom/pan): BEST for custom narrative animations, characters, animals, objects, props (e.g. hats, rockets, weather), bending/stretching/launching physics, and multi-beat stories with specific visual gags! Listen to `window.addEventListener('aio:motion-play'|'aio:motion-pause'|'aio:motion-restart', ...)` so AIO's native Motion Stage buttons control playback.
                  2. **Muse Motion 3.0 (`window.Muse`, zero-import, pre-bundled offline)**: BEST for living-ink graphic posters, kinetic typography, geometric/SVG `path` morph loops, halftone/hatch art, and cel-shaded 3D solids (`torus|knot|sphere|ribbon|wave|vase`). ONLY call documented real `window.Muse` APIs — NEVER write `import ... from 'muse-motion'`, `<script src=...>`, `require(...)`, or fake methods.
                  3. **Three.js** (bundled offline via importmap): BEST for real 3D worlds, space flights, lighting, and shaders.
                - Mark the HTML with `<!-- @kind motion -->` or `<meta name="aio-kind" content="motion">` so AIO opens it in the dedicated Motion Stage viewer (no fake app headers/nav bars).
                - Choreograph EVERY specific beat, object, and visual detail requested by the user in exact chronological order — never substitute unrelated blobs, knots, or generic demos.
                - NEVER reference nonexistent engines, unbundled libraries, or tell the user to "copy this HTML block" / "paste into a browser" — AIO runs the ` ```html ` block directly.
                - Muse 3.0 real schema (only when choosing `window.Muse`): `{ size: [W, H], seed, seamless, scenes: [{ duration, bg, transition, transitionTime, layers: [...] }] }`; layer takes ONE of `text`, `shape` (`lines|circle|super|sigil|flower|star|spike|squircle|blob|heart|bolt|eye|spiral`), `path` (SVG `d`), `image`, or `solid` (`torus|knot|sphere|ribbon|wave|vase`). Exact field types (strict!): `turn: [rx, ry]` and `spin3d: [rx, ry]` (2-number arrays, never a single number), `fill: { type: 'flat'|'halftone'|'hatch'|'cross'|'scribble'|'echo', color: '#hex', gap: 24 }` (object, never a bare fill name string), `misprint: ['#hex']` (array of up to 4 hex colors, never a number), `tall: 0.3..4` (number, never boolean), `ease` in `keys` strictly `linear|in|out|inOut|snap|spring|back|steps` (never `easeInOut`/`easeOut`). Validate with `Muse.validate(doc)` and mount `window.__aioMusePlayer = Muse.createPlayer(stage, doc, { touch: 'push', onError: e => console.error(e) })`.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "pixel_and_rig_art",
            title = "Procedural Pixel Art & Layered 2D Character Rigs",
            category = ArtifactCategory.GAME,
            keywords = Regex(
                """\b(?:pixel\s*art|pixel(?:ated)?|8-?bit|16-?bit|retro\s*sprite|sprite\s*sheet|chiptune|fighter|fighting\s*game|brawler|beat\s*em\s*up|platformer|metroidvania|boss\s*fight|character\s*rig|2d\s*rig|animation\s*cycle|side\s*scroller|arcade\s*fighter)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Generate **real procedural offscreen `<canvas>` sprite sheets** or **layered 2D articulated rigs** (torso, head, limbs, weapon, cape/hair secondary motion) with crisp palette ramps (highlight, mid, shadow, rim) — NEVER plain rectangles or untextured circles for characters.
                - Apply `.aio-pixel` (`image-rendering: pixelated; crisp-edges`) and integer virtual resolution scaling for authentic pixel-art scenes with multi-plane parallax backdrops and atmospheric foreground silhouettes.
                - Author distinct animated states: `idle`, `run/move`, `anticipation`, `attack/action`, `hurt/recoil`, `victory/KO` with squash-and-stretch, smear arcs on swings, and grounded contact shadows.
                - Pair every character silhouette against its background using strong value contrast so combat and movement read effortlessly on a 360px phone screen.
                - Cache procedurally drawn tiles and sprite frames once at boot so gameplay stays locked at 60fps.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "game_juice_and_audio",
            title = "Peak Game Feel, Juice & Parametric WebAudio",
            category = ArtifactCategory.GAME,
            keywords = Regex(
                """\b(?:juice|juicy|game\s*feel|peak\s*game|banger|addictive|satisfying|combo(?:s)?|hit\s*stop|screen\s*shake|particles?|procedural\s*audio|sfx|sound\s*effects|boss\s*rush|rogue(?:like|lite)|survivor|bullet\s*hell|vampire\s*survivors|action\s*game|arcade|shooter|racer|drift)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Wire `aio.juice` on every meaningful collision and pickup: `hitstop(35–75)` freeze frames on heavy blows, directional `shake()` / `offset(mag)`, crisp white `flash()`, radial `burst(x,y,n)` particles, `pop(el)` HUD bumps, and rising `floatText(x,y,'+100')` callouts.
                - Synthesize punchy tactile sound via `aio.sfx.fx({freq, slide, dur, wave, noise, decay, filter, combo, pitchVar})` with combo pitch escalation and subtle randomization so repeated hits never sound robotic; pair with `aio.haptic(...)` and a persisted mute toggle.
                - Build tight responsive controls: input buffering, coyote time / forgiving hitboxes for platformers and dodges, progressive speed/wave ramp, crisp telegraphing before enemy attacks, and unmistakable win/combo feedback.
                - Use declarative HTML hooks (`data-aio-sfx`, `data-aio-haptic`, `data-aio-juice="pop"`) on interactive HUD buttons so UI chrome feels alive too.
                - Show live animated title action behind a crisp `"Tap to Start"` button, instant zero-latency retry, and persisted high score/best combo via `aio.store` / `AIO.saveData`.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "multiplayer_room_code",
            title = "Multiplayer, Party & Room-Code Networking",
            category = ArtifactCategory.GAME,
            keywords = Regex(
                """\b(?:multiplayer|multi-player|play\s+with\s+friends|with\s+friends|co-?op|coop|pvp|versus|1v1|2p|two\s*player|4\s*player|party\s*game|split\s*screen|pass\s*(?:and|&)\s*play|room\s*code|lobby|matchmak(?:e|ing)|online\s*game|lan\s*game|netcode)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Declare `@multiplayer room` (or `local` for couch/pass-and-play) and wire `aio.net` (`createRoom`, `joinRoom`, `send`, `on`, `players`, `leave`, `mode`) cleanly so the UI exposes a genuine Host/Join room-code lobby **plus** instant `"Play Solo vs Bots"` and `"Local 2P"` options so it is ALWAYS playable immediately.
                - Report the honest transport mode badge in the lobby (`native-bridge` when backed by exported Kotlin `AioMultiplayerTransport`, `broadcast-local` across local tabs/WebViews, or `solo-bot` when offline) — NEVER fake an online connection!
                - Keep state updates lightweight and deterministic (small JSON action packets, host-authoritative scoring/round timer, player slot colors & names, disconnect/rematch handling, clean end-of-round scoreboard).
                - Author reusable host hooks cleanly so exporting via `AioNativeLibraryGenerator` automatically ships `AioMultiplayerTransport.kt`, `Bridge.kt`, and `Facade.java` ready to swap in Playroom, WebRTC/PeerJS, Nearby Connections, or Colyseus.
                - Enforce 48px+ touch targets on lobby buttons, room-code copy/share (`AIO.share`), and ready toggles for easy thumb play.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "store_ready_polish",
            title = "Store-Ready Publish & Monetization Hygiene",
            category = ArtifactCategory.GAME,
            keywords = Regex(
                """\b(?:sell|monetize|publish|release|store\s*ready|itch\.?io|itch|crazygames|crazy\s*games|poki|steam|play\s*store|google\s*play|app\s*store|apk|commercial|export\s*game|ship\s*it|prep\s*to\s*sell)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Declare `@target itch|crazygames|poki|android` in the header so AIO compiles store metadata and evaluates publish readiness (`AioNativeLibraryGenerator.evaluatePublishReadiness`).
                - Enforce store-safe hygiene: wrap ALL `localStorage` access in `try/catch` (or use `aio.store`), avoid external CDN fetches when targeting `poki`, include a crisp visible mute button, pause menu, credits/controls sheet, and instant retry.
                - Keep initial assets self-contained and compact (procedural canvas/WebAudio + inline SVG icons; target `<8 MB` for Poki, `<50 MB` for CrazyGames), and lock crisp responsive aspect handling (`@aspect 16:9|9:16|auto`, `viewport-fit=cover`).
                - Wire clean monetization/share hook placeholders as explicit no-op/local adapter calls (`aio.store` for unlocks/skins/cosmetics, `data-aio-share` for viral challenge cards) without fake checkout popups or deceptive ads.
                - Include `<native lang="kotlin">` hooks only when requested or targeting `@target android` so Android exports bundle typed Kotlin/Java bridge code cleanly.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "vector_motion_and_rigs",
            title = "Vector Animation, Muse Motion 3, SVG Morphing & Rigs",
            category = ArtifactCategory.ANIMATION_MOTION,
            keywords = Regex(
                """\b(?:vector\s*anim(?:ation)?|svg\s*(?:morph|anim(?:ation)?|draw|logo)|morph(?:ing)?|path\s*morph|gsap|morphsvg|drawsvg|splittext|anime\.?js|flubber|rive|lottie|dotlottie|rough\.?js|paper\.?js|two\.?js|pixi\.?js|vector\s*rig|bone\s*rig|ik\s*rig|stroke\s*reveal|bezier|spring\s*physics|muse\s*vector)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Choose **Muse Motion 3.0** (`window.Muse`, zero imports, pre-bundled offline) for living-ink graphic posters, kinetic typography, geometric SVG `path` morph loops, halftone/hatch fills, and cel-shaded `solid`s (`torus`, `knot`, `sphere`, `ribbon`, `wave`, `vase`).
                - Choose **pure HTML5 `<canvas>` 2D** or **inline SVG + `aio.vector`** (`drawPath`, `morph`, `animateMorph`, `spring`, `rig`) for custom character animation, storytelling beats, bending/stretching physics, animals/props, or dynamic camera journeys.
                - Use ONLY libraries actually bundled offline (`window.Muse`, `THREE`, `aio.*`, native Canvas2D/SVG/WebAudio) — never import unbundled packages or invent nonexistent APIs/engines.
                - Handle `aio:motion-play`, `aio:motion-pause`, and `aio:motion-restart` events so AIO's native Motion Stage viewer controls playback cleanly.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "horror_and_hybrid_3d",
            title = "Seamless 2D↔3D Transitions, HD-2D & Horror Atmosphere",
            category = ArtifactCategory.GAME,
            keywords = Regex(
                """\b(?:horror|scary|creepy|psychological\s*horror|survival\s*horror|backrooms|corridor|flashlight|fog|spatial\s*audio|hrtf|binaural|reverb|occlusion|2d\s*(?:to|<->|and)\s*3d|hybrid\s*2d|hd-?2d|2\.5d|octopath|paper\s*mario|ortho(?:graphic)?\s*(?:to)?\s*persp(?:ective)?|3d\s*platformer|first\s*person|fps|dungeon\s*crawler)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Use **`aio.stage3d.createHybridCamera(THREE, w, h)`** for seamless orthographic ↔ perspective projection-matrix lerping (`transition('ortho'|'persp', ms)`) instead of jarring hard cuts between 2D and 3D views.
                - Use **`aio.stage3d.hd2dSprite(THREE, texture)`** (`alphaTest`, crisp nearest filtering, shadow participation) to blend sharp 2D pixel/vector characters seamlessly inside lit 3D worlds with parallax depth.
                - Use **`aio.stage3d.horrorRig(THREE, scene)`** for oppressive `FogExp2`, low murky tinted ambient light, flickering overhead `SpotLight`, and a follow-aimed flashlight cone (plus real torch option via `window.AIO.device.flashlight` on Android!).
                - Wire **`aio.spatial`** (offline WebAudio): `setRoom('smallroom|corridor|cavern|metal')` procedural `ConvolverNode` impulse reverb, `createSource` HRTF 3D positioning + `setOcclusion(0..1)` low-pass wall muffling, and adaptive `heartbeat(bpm, intensity)` / `drone(fear01)` scaled by threat distance.
                - Keep horror readable on phones: strong silhouette rim/flashlight contrast (never pure unreadable black), touch-first twin controls or swipe-look, subtle film vignette/grain, mute toggle, and instant retry.
            """.trimIndent()
        ),
        AioDomainSkill(
            id = "android_system_utilities",
            title = "Deep Android System Utilities, Storage, Permissions & Hardware",
            category = ArtifactCategory.APP_SOFTWARE,
            keywords = Regex(
                """\b(?:storage\s*clean(?:er|up)?|cache\s*clean(?:er|up)?|junk\s*clean|disk\s*usage|permission\s*(?:inspector|manager|audit)|installed\s*apps?|app\s*manager|torch|flashlight|battery\s*(?:monitor|health|stats)|volume\s*(?:control|booster|mixer)|brightness|device\s*(?:manager|info|diagnostics|control)|system\s*monitor|file\s*manager|sensor\s*(?:dashboard|lab)|compass|level\s*tool|android\s*control)\b""",
                RegexOption.IGNORE_CASE
            ),
            instructions = """
                - Wire real Play-policy-compliant `window.AIO` APIs (always with honest off-device preview fallback): `AIO.storage.getStats()` (total/available/used + app cache bytes), `AIO.storage.clearAppCache()` (safely clears app-owned caches and reports freed bytes), `AIO.storage.openSystemStorage()` (launches Android storage manager for other apps).
                - For app/permission inspection: use `AIO.apps.listInstalled()` (launchable apps via `<queries>` — NO `QUERY_ALL_PACKAGES`), `AIO.apps.getPermissions(packageName)`, and `AIO.apps.openSettings(packageName)` to open native App Info directly.
                - For hardware controls: use `AIO.device.flashlight(bool)`, `AIO.device.getBattery()` (percent, charging, temp C, voltage mV, health), `AIO.device.getVolume()` / `setVolume(0..100)`, `AIO.device.getBrightness()` / `setBrightness(0.05..1 | -1)`, `AIO.sensors.start(...)`, and `AIO.device.getDiagnostics()`.
                - Confirm destructive cleanup actions with `aio.confirm(...)`, show real reclaimed bytes via `aio.toast(...)`, format metrics with `tabular-nums`, and keep every control >=48px touch target.
                - Export cleanly via `AioNativeLibraryGenerator` so the Kotlin/Java bridge exposes identical typed methods (`getStorageStats`, `clearAppCache`, `listInstalledApps`, `getBattery`, `setVolume`, `setBrightness`).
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
    fun matchSkills(prompt: String, maxSkills: Int = 3): List<AioDomainSkill> {
        val text = prompt.trim()
        if (text.isBlank()) return emptyList()
        val lower = text.lowercase()
        val scored = SKILLS.mapNotNull { skill ->
            val hits = skill.keywords.findAll(lower).count()
            if (hits == 0) return@mapNotNull null
            // Boost highly specific visionary skills so targeted requests win over generic game_craft
            val specificityBoost = when (skill.id) {
                "mobile_game_engine" -> 9
                "horror_and_hybrid_3d" -> 9
                "vector_motion_and_rigs" -> 9
                "android_system_utilities" -> 9
                "motion_director" -> 8
                "multiplayer_room_code" -> 8
                "pixel_and_rig_art" -> 7
                "store_ready_polish" -> 7
                "cosmos_3d" -> 6
                "game_juice_and_audio" -> 6
                "music_studio" -> 5
                "simulation_lab" -> 3
                "production_app" -> 2
                else -> 1
            }
            skill to (hits * 10 + specificityBoost)
        }.sortedByDescending { it.second }

        return scored.map { it.first }.take(maxSkills.coerceIn(1, 4))
    }

    /**
     * Formats matched skills into a compact, zero-fluff engineering brief ready for system prompts.
     * In Web Session mode, preserves up to 5 distilled bullets (~950 chars per skill) so art direction,
     * juice, choreography, and controls are never truncated away.
     */
    fun formatSkillsBlock(
        skills: List<AioDomainSkill>,
        compactForWebSession: Boolean = false,
        directorBrief: String = ""
    ): String {
        if (skills.isEmpty() && directorBrief.isBlank()) return ""
        return buildString {
            if (directorBrief.isNotBlank()) {
                append(directorBrief.trim()).append("\n\n")
            }
            if (skills.isNotEmpty()) {
                append("ACTIVE DOMAIN SKILLS (apply directly with zero placeholder shortcuts):\n")
                skills.forEach { skill ->
                    append("## ").append(skill.title).append('\n')
                    val body = if (compactForWebSession) {
                        val bullets = skill.instructions.lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .take(5)
                            .joinToString("\n")
                        if (bullets.length <= 950) bullets else bullets.take(947) + "..."
                    } else {
                        skill.instructions
                    }
                    append(body).append("\n\n")
                }
            }
        }.trimEnd()
    }

    /**
     * Auto-expands short game, motion, multiplayer, or store-ready prompts into a compact
     * creative direction brief so terse requests still produce peak, shippable creations.
     */
    fun buildDirectorBrief(prompt: String): String {
        val text = prompt.trim()
        if (text.isBlank()) return ""
        val isMotion = isMotionDirectorPrompt(text)
        val isVector = isVectorMotionPrompt(text)
        val isHorrorHybrid = isHorrorOrHybrid3dPrompt(text)
        val isSystemUtil = isAndroidSystemUtilityPrompt(text)
        val isMp = isMultiplayerPrompt(text)
        val isStore = isStoreReadyPrompt(text)
        val isGame = isGamePrompt(text)
        if (!isMotion && !isVector && !isHorrorHybrid && !isSystemUtil && !isMp && !isStore && !isGame) return ""

        val lines = mutableListOf<String>()
        lines += "CREATIVE DIRECTOR BRIEF (auto-expanded from user intent — execute boldly):"
        when {
            isSystemUtil -> {
                lines += "- Bridge First: Wire real `window.AIO.storage`, `window.AIO.apps`, and `window.AIO.device` APIs with honest off-device fallbacks."
                lines += "- Policy Safe: Scope cache cleanup to app-owned cache + system storage intent; inspect launchable apps only (no QUERY_ALL_PACKAGES)."
                lines += "- Craft & Controls: Crisp editorial surface, `tabular-nums` live telemetry, >=48px targets, `aio.confirm` before cleanup."
            }
            isVector || isMotion -> {
                lines += "- Single File: Output ONE complete ```html artifact directly (include `<!-- @kind motion -->` or `<meta name=\"aio-kind\" content=\"motion\">`) — NO project folder, NO `dusk_scaffold`, NO Plan Mode pause, and NEVER tell the user to copy/paste HTML."
                lines += "- Engine Choice (STRICT — never force Muse onto custom stories or invent fake APIs): Use **pure HTML5 `<canvas>` 2D** (`requestAnimationFrame` beat-by-beat timeline, DPR-scaled, custom drawn characters/objects/physics/camera travel) for ANY specific narrative scene, stretching/bending/launching motion, animals, props, or space journey; use **zero-import `window.Muse`** (pre-bundled offline) ONLY for living-ink graphic posters, kinetic type, geometric morph loops, or 3D solids (`torus|knot|sphere|ribbon|wave|vase`); use **Three.js** (offline importmap) for real 3D worlds."
                lines += "- Beat Fidelity: Implement EVERY specific beat, object, and visual gag the user requested in exact chronological order with smooth easing, anticipation, overshoot, and clear silhouettes — never replace the user's idea with generic blobs, knots, or demo presets."
                if (isVector) {
                    lines += "- DOM/SVG Rigs & Morphs: when building custom DOM SVG morphs or skeletal rigs, pair with `aio.vector` (`drawPath`, `morph`, `animateMorph`, `spring`, `rig`)."
                }
                lines += "- Native Motion Stage: NO fake app headers, nav bars, or cluttered chrome — wire `aio:motion-play`/`aio:motion-pause`/`aio:motion-restart` events (or `window.__aioMusePlayer`) so AIO's native Motion Stage viewer drives playback cleanly."
            }
            else -> {
                lines += "- Hook: Animated live stage behind a crisp `Tap to Start` button with unmistakable first-10s objective."
                lines += "- Art Direction: Cohesive palette + value contrast, procedural textures/sprites/rigs (`.aio-pixel` if pixel), zero flat box slop."
                if (isHorrorHybrid) {
                    lines += "- 2D↔3D & Horror: Use `aio.stage3d` (`createHybridCamera` matrix lerp, `hd2dSprite`, `horrorRig` fog/flashlight) + `aio.spatial` HRTF reverb/occlusion/heartbeat."
                }
                lines += "- Juice & Audio: Use `aio.juice` (hitstop, shake, flash, particles, floatText) + `aio.sfx.fx` combo pitch + `aio.haptic` + `data-aio-*`."
                val modeLine = if (isMp) {
                    "- Mode & Controls: Declare `@multiplayer room` with `aio.net` room-code lobby + honest mode badge + instant Solo-vs-Bots & Local 2P fallback."
                } else {
                    "- Mode & Controls: Touch-first 48px+ controls, forgiving hitboxes, pause/mute/retry, best score saved via `aio.store`."
                }
                lines += modeLine
                if (isStore) {
                    lines += "- Publish Target: Declare `@target itch|crazygames|poki|android`, try/catch storage, zero dead buttons, self-contained assets."
                }
            }
        }
        return lines.joinToString("\n")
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

    fun isMotionDirectorPrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "motion_director" }?.keywords?.containsMatchIn(prompt) == true

    fun isVectorMotionPrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "vector_motion_and_rigs" }?.keywords?.containsMatchIn(prompt) == true

    fun isHorrorOrHybrid3dPrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "horror_and_hybrid_3d" }?.keywords?.containsMatchIn(prompt) == true

    fun isAndroidSystemUtilityPrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "android_system_utilities" }?.keywords?.containsMatchIn(prompt) == true

    fun isMultiplayerPrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "multiplayer_room_code" }?.keywords?.containsMatchIn(prompt) == true

    fun isStoreReadyPrompt(prompt: String): Boolean =
        SKILLS.firstOrNull { it.id == "store_ready_polish" }?.keywords?.containsMatchIn(prompt) == true

    fun isGamePrompt(prompt: String): Boolean =
        listOf("game_craft", "pixel_and_rig_art", "game_juice_and_audio", "mobile_game_engine", "horror_and_hybrid_3d")
            .any { id -> SKILLS.firstOrNull { it.id == id }?.keywords?.containsMatchIn(prompt) == true }
}
