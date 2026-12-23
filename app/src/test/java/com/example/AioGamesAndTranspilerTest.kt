package com.example

import com.example.engine.AioFormat
import com.example.engine.AioKit
import com.example.engine.AioNativeLibraryGenerator
import com.example.engine.AioPublishTarget
import com.example.engine.AioSkillRegistry
import com.example.engine.LintSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AioGamesAndTranspilerTest {

    @Test
    fun aioFormat_parsesNewDirectives_autoLoadsRuntime_andProducesCleanLint() {
        val source = """
            @kind game
            @title Sky Duel
            @subtitle Fast 1v1 arena fighter with room codes
            @orientation landscape
            @aspect 16:9
            @fps 60
            @multiplayer room
            @target itch
            @palette #3D6BFF #FF6B4A dark cool
            <ui>
              <div id="stage" class="aio-stage">
                <header class="aio-hud-top">
                  <button id="muteBtn" class="aio-btn-touch" data-aio-sfx="click" data-aio-haptic="light" data-aio-juice="pop" data-aio-action="toggle_mute">Mute</button>
                  <button id="pauseBtn" class="aio-btn-touch" data-aio-action="toggle_pause">Pause</button>
                </header>
                <button id="startBtn" data-aio-share="Beat my score in Sky Duel!">Tap to Start</button>
              </div>
            </ui>
            <style>
              :root {
                --bg: #070A12;
                --accent: #3D6BFF;
                --hit: #FF6B4A;
              }
              .aio-btn-touch { color: var(--accent); }
            </style>
            <data name="fighters">[{"id":"nova","hp":100},{"id":"volt","hp":90}]</data>
            <logic>
              var state = aio.store('sky_duel', { best: 0, muted: false });
              var room = aio.net.createRoom('Host');
              aio.sfx.fx({ freq: 440, slide: -120, dur: 0.14, combo: 2 });
              aio.juice.burst(120, 120, 12, {});
              var intro = aio.timeline([{ at: 0, dur: 0.6, onUpdate: function() {} }], { loop: false });
              document.getElementById('startBtn').addEventListener('click', function() {
                if (room) aio.toast('Ready ' + room);
              });
            </logic>
            <native lang="kotlin" file="SkyDuelHook.kt">
              object SkyDuelHook {
                  fun tag(): String = "sky-duel"
              }
            </native>
        """.trimIndent()

        val compiled = AioFormat.compile(source)
        assertNotNull(compiled)
        assertEquals("Sky Duel", compiled.title)
        assertEquals("room", compiled.multiplayer)
        assertEquals("itch", compiled.target)
        assertEquals("16:9", compiled.aspect)
        assertEquals(60, compiled.fps)

        assertTrue(compiled.html.contains("""<meta name="aio-multiplayer" content="room">"""))
        assertTrue(compiled.html.contains("""<meta name="aio-target" content="itch">"""))
        assertTrue(compiled.html.contains("""<meta name="aio-aspect" content="16:9">"""))
        assertTrue(compiled.html.contains("""<meta name="aio-fps" content="60">"""))

        val errors = compiled.lint.filter { it.severity == LintSeverity.ERROR }
        assertTrue("Expected 0 lint errors but found: $errors", errors.isEmpty())

        // Verify generated HTML carries upgraded AIO Kit modules
        assertTrue(compiled.html.contains("aio.sfx.fx"))
        assertTrue(compiled.html.contains("aio.juice"))
        assertTrue(compiled.html.contains("aio.timeline"))
        assertTrue(compiled.html.contains("aio.net"))
        assertTrue(compiled.html.contains("data-aio-action"))

        // Verify native library translation emits Kotlin + Java + custom blocks
        val bundle = AioNativeLibraryGenerator.generate(compiled, packageName = "com.example.skyduel", rawSource = source)
        val paths = bundle.files.keys
        assertTrue(paths.any { it.endsWith("SkyDuelConfig.kt") })
        assertTrue(paths.any { it.endsWith("SkyDuelStyles.kt") })
        assertTrue(paths.any { it.endsWith("AioMultiplayerTransport.kt") })
        assertTrue(paths.any { it.endsWith("SkyDuelBridge.kt") })
        assertTrue(paths.any { it.endsWith("SkyDuelFacade.java") })
        assertTrue(paths.any { it.endsWith("custom/SkyDuelHook.kt") })

        assertTrue(bundle.extractedActions.contains("toggle_mute"))
        assertTrue(bundle.extractedActions.contains("toggle_pause"))
        assertEquals("#3D6BFF", bundle.extractedPalette["accent"])
        assertEquals(AioPublishTarget.ITCH, bundle.target)

        val configKt = bundle.files.entries.first { it.key.endsWith("SkyDuelConfig.kt") }.value
        assertTrue(configKt.contains("""MULTIPLAYER_MODE: String = "room""""))
        assertTrue(configKt.contains("""PUBLISH_TARGET: String = "itch""""))
        assertTrue(configKt.contains("DATA_FIGHTERS"))

        val flat = AioNativeLibraryGenerator.generateFlatMap(compiled, rawSource = source)
        assertTrue(flat.containsKey("AioMultiplayerTransport.kt"))
        assertTrue(flat.containsKey("SkyDuelFacade.java"))

        val itchReadiness = AioNativeLibraryGenerator.evaluatePublishReadiness(compiled, AioPublishTarget.ITCH)
        assertTrue(itchReadiness.ready)
        assertTrue(itchReadiness.actionItems.any { it.contains("AI-assistance disclosure") })

        val manifestJson = AioNativeLibraryGenerator.buildPublishManifestJson(compiled, AioPublishTarget.ANDROID)
        assertTrue(manifestJson.contains(""""target": "android""""))
        assertTrue(manifestJson.contains(""""multiplayer": "room""""))
    }

    @Test
    fun publishReadiness_flagsExternalUrlsForPoki() {
        val source = """
            @kind game
            @title Portal Test
            @target poki
            <ui><button id="play">Mute Pause</button></ui>
            <logic>
              fetch('https://example.com/external-asset.json');
            </logic>
        """.trimIndent()
        val compiled = AioFormat.compile(source)
        val readiness = AioNativeLibraryGenerator.evaluatePublishReadiness(compiled, AioPublishTarget.POKI)
        assertFalse(readiness.ready)
        assertTrue(readiness.actionItems.any { it.contains("external URL") })
    }

    @Test
    fun aioKit_bundleFor_pullsDeclarativeBindingsAndDependencies() {
        val js = AioKit.bundleFor(
            declared = emptyList(),
            code = """<button data-aio-sfx="click" data-aio-haptic="light" data-aio-juice="pop">Hit</button>"""
        )
        assertTrue(js.contains("aio.sfx"))
        assertTrue(js.contains("aio.sfx.fx"))
        assertTrue(js.contains("aio.juice"))
        assertTrue(js.contains("data-aio-juice"))
    }

    @Test
    fun skillRegistry_matchesPeakGameMotionMultiplayerStoreSkills_andPreservesCompactGuidance() {
        val motion = AioSkillRegistry.matchSkills("make a slick motion graphics launch video showreel with style shifts", maxSkills = 3)
        assertTrue(motion.any { it.id == "motion_director" })

        val pixelMpStore = AioSkillRegistry.matchSkills(
            "build a pixel art fighting game to play with friends via room code and sell on itch.io",
            maxSkills = 3
        )
        val ids = pixelMpStore.map { it.id }
        assertTrue("Expected pixel_and_rig_art in $ids", "pixel_and_rig_art" in ids)
        assertTrue("Expected multiplayer_room_code in $ids", "multiplayer_room_code" in ids)
        assertTrue("Expected store_ready_polish in $ids", "store_ready_polish" in ids)

        val juice = AioSkillRegistry.matchSkills("make a juicy roguelike survivor with combos and hitstop", maxSkills = 2)
        assertTrue(juice.any { it.id == "game_juice_and_audio" })

        val directorBrief = AioSkillRegistry.buildDirectorBrief("multiplayer pixel fighter I can sell")
        assertTrue(directorBrief.contains("CREATIVE DIRECTOR BRIEF"))
        assertTrue(directorBrief.contains("@multiplayer room"))
        assertTrue(directorBrief.contains("@target itch"))

        val compactBlock = AioSkillRegistry.formatSkillsBlock(
            skills = pixelMpStore,
            compactForWebSession = true,
            directorBrief = directorBrief
        )
        assertTrue(compactBlock.contains("aio.net"))
        assertTrue(compactBlock.contains("aio.juice"))
        assertTrue(compactBlock.length > 600)
    }

    @Test
    fun libraryCatalog_resolvesGsapPluginsAndModuleLibs_andSkipsExternalOnPoki() {
        val source = """
            @kind animation
            @title Vector Reel
            @lib gsap,flubber,rough
            <ui><svg id="logo" viewBox="0 0 100 100"><path id="p" d="M10,10 L90,90"/></svg></ui>
            <logic>
              var m = aio.vector.morph('M0,0 L10,10', 'M0,10 L10,0', 16);
              var s = aio.vector.spring({ stiffness: 200, damping: 16 });
              var r = aio.vector.rig([{ id: 'root', x: 50, y: 50, len: 10 }]);
              var _ok = m(0.5) && s.step(0.016) >= 0 && r.solve().root;
            </logic>
        """.trimIndent()

        val compiled = AioFormat.compile(source)
        assertEquals(listOf("gsap", "flubber", "rough"), compiled.libs)
        assertTrue(compiled.html.contains("""<meta name="aio-libs" content="gsap,flubber,rough">"""))
        assertTrue(compiled.html.contains("MorphSVGPlugin.min.js"))
        assertTrue(compiled.html.contains("DrawSVGPlugin.min.js"))
        assertTrue(compiled.html.contains("SplitText.min.js"))
        assertTrue(compiled.html.contains("flubber@0.4.2"))
        assertTrue(compiled.html.contains(""""roughjs":"https://esm.sh/roughjs""""))
        assertTrue(compiled.html.contains("aio.vector"))
        assertTrue(compiled.lint.none { it.severity == LintSeverity.ERROR })

        val pokiSource = source.replace("@kind animation", "@kind game\n@target poki")
        val pokiCompiled = AioFormat.compile(pokiSource)
        assertFalse(pokiCompiled.html.contains("MorphSVGPlugin.min.js"))
        assertFalse(pokiCompiled.html.contains("esm.sh/roughjs"))
        assertTrue(pokiCompiled.html.contains("aio.vector"))
        val readiness = AioNativeLibraryGenerator.evaluatePublishReadiness(pokiCompiled, AioPublishTarget.POKI)
        assertFalse(readiness.ready)
        assertTrue(readiness.actionItems.any { it.contains("external @lib") })
    }

    @Test
    fun hybrid3dAndHorrorSpatialModules_bundleCleanly_andBridgeExposesSystemApis() {
        val source = """
            @kind game
            @title Hollow Corridor
            @target android
            <ui><canvas id="gameCanvas"></canvas><button>Mute Pause</button></ui>
            <logic>
              var rig = aio.stage3d.horrorRig;
              var cam = aio.stage3d.createHybridCamera;
              var sp = aio.stage3d.hd2dSprite;
              aio.spatial.setRoom('corridor');
              aio.spatial.heartbeat(88, 0.7);
              var _refs = [rig, cam, sp];
            </logic>
        """.trimIndent()
        val compiled = AioFormat.compile(source)
        assertTrue(compiled.html.contains("aio.stage3d"))
        assertTrue(compiled.html.contains("createHybridCamera"))
        assertTrue(compiled.html.contains("horrorRig"))
        assertTrue(compiled.html.contains("aio.spatial"))
        assertTrue(compiled.html.contains("setOcclusion"))
        assertTrue(compiled.lint.none { it.severity == LintSeverity.ERROR })

        val bundle = AioNativeLibraryGenerator.generate(compiled, packageName = "com.example.hollow", rawSource = source)
        val bridgeKt = bundle.files.entries.first { it.key.endsWith("HollowCorridorBridge.kt") }.value
        assertTrue(bridgeKt.contains("fun getStorageStats()"))
        assertTrue(bridgeKt.contains("fun clearAppCache()"))
        assertTrue(bridgeKt.contains("fun listInstalledApps()"))
        assertTrue(bridgeKt.contains("fun getAppPermissions("))
        assertTrue(bridgeKt.contains("fun getBattery()"))
        assertTrue(bridgeKt.contains("fun setVolume("))
        assertTrue(bridgeKt.contains("fun setBrightness("))
    }

    @Test
    fun skillRegistry_matchesVectorHorrorHybridAndAndroidSystemSkills() {
        val vec = AioSkillRegistry.matchSkills("build an SVG path morph vector animation with GSAP and a bone rig", maxSkills = 3)
        assertTrue(vec.any { it.id == "vector_motion_and_rigs" })
        assertTrue(AioSkillRegistry.buildDirectorBrief("svg morph vector animation").contains("aio.vector"))

        val horror = AioSkillRegistry.matchSkills("make a horror corridor game with flashlight fog spatial audio and 2d to 3d transitions", maxSkills = 3)
        assertTrue(horror.any { it.id == "horror_and_hybrid_3d" })
        assertTrue(AioSkillRegistry.buildDirectorBrief("horror game with 2d to 3d camera").contains("aio.stage3d"))

        val sys = AioSkillRegistry.matchSkills("build a storage cleaner and installed app permission inspector with torch and battery stats", maxSkills = 3)
        assertTrue(sys.any { it.id == "android_system_utilities" })
        val sysBrief = AioSkillRegistry.buildDirectorBrief("storage cleaner and permission inspector")
        assertTrue(sysBrief.contains("window.AIO.storage"))
        assertTrue(sysBrief.contains("QUERY_ALL_PACKAGES"))
    }

    @Test
    fun reliabilityFixes_coverImportmapMergeAnimeUrlAndRuntimeSafety() {
        // 1. Anime.js v4 uses real dist/bundles/anime.umd.min.js and GSAP filters missing plugins safely
        val animeCompiled = AioFormat.compile(
            """
            @kind animation
            @title Anime Check
            @lib anime,gsap
            <ui><div id="box">Hi</div></ui>
            <logic>console.log(typeof anime, typeof gsap);</logic>
            """.trimIndent()
        )
        assertTrue(animeCompiled.html.contains("animejs@4/dist/bundles/anime.umd.min.js"))
        assertFalse(animeCompiled.html.contains("animejs@4/lib/anime.min.js"))
        assertTrue(animeCompiled.html.contains("filter(Boolean)"))

        // 2. @lib rough + @use three still includes classic Three.js UMD
        val hybridClassic = AioFormat.compile(
            """
            @kind game
            @title Rough 3D
            @use three
            @lib rough
            <ui><canvas id="gameCanvas"></canvas></ui>
            <logic>console.log(typeof THREE);</logic>
            """.trimIndent()
        )
        assertTrue(hybridClassic.html.contains("three.min.js"))
        assertTrue(hybridClassic.html.contains("esm.sh/roughjs"))

        // 3. @lib rough + bare ES module `import * as THREE from 'three'` merges cleanly into ONE importmap
        val esmSource = """
            @kind game
            @title Hybrid ESM
            @lib rough
            <ui><canvas id="gameCanvas"></canvas></ui>
            <logic>
              import * as THREE from 'three';
              import rough from 'roughjs';
              var cam = aio.stage3d.createHybridCamera(THREE, 360, 720);
              var r = aio.vector.rig([{ id: 'a', parent: 'b' }, { id: 'b', parent: 'a' }]);
              aio.spatial.stopAll();
              aio.net.joinRoom('ABCDEF');
              console.log(rough, cam, r.solve());
            </logic>
        """.trimIndent()
        val project = com.example.engine.LegacyHtmlNormalizer.buildLegacyBundle("game", "Hybrid ESM", "", esmSource)
        assertTrue(project.htmlContent.contains(""""roughjs":"https://esm.sh/roughjs""""))
        assertTrue(project.htmlContent.contains(""""three":"https://aio.ark.local/vendor/three/three.module.min.js""""))
        assertTrue(project.htmlContent.contains(""""three/addons/":"https://aio.ark.local/vendor/three/jsm/""""))
        assertEquals(1, Regex("""type\s*=\s*["']importmap["']""", RegexOption.IGNORE_CASE).findAll(project.htmlContent).count())

        // 4. Runtime safety guards present in generated output
        assertTrue(project.htmlContent.contains("projectionMatrixInverse"))
        assertTrue(project.htmlContent.contains("visiting"))
        assertTrue(project.htmlContent.contains("visibilitychange"))
        assertTrue(project.htmlContent.contains("{ _room = null; return false; }"))
        assertTrue(project.htmlContent.contains("copyVec3"))
    }
}
