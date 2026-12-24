package com.example

import com.example.engine.AioKit
import com.example.engine.AioLibraryCatalog
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AioMotionAndVectorTest {

    @Test
    fun aioKit_containsVectorAndMotionStageModules() {
        assertTrue(AioKit.MODULES.containsKey("vector"))
        assertTrue(AioKit.MODULES.containsKey("motion_stage"))
        val vectorSrc = AioKit.MODULES["vector"] ?: ""
        assertTrue(vectorSrc.contains("springProgress"))
        assertTrue(vectorSrc.contains("shapes"))
        assertTrue(vectorSrc.contains("word"))
        assertTrue(vectorSrc.contains("path"))
        assertTrue(vectorSrc.contains("createMotion"))
        assertTrue(vectorSrc.contains("alignPts"))

        val motionSrc = AioKit.MODULES["motion_stage"] ?: ""
        assertTrue(motionSrc.contains("createStage"))
        assertTrue(motionSrc.contains("validate"))
        assertTrue(motionSrc.contains("eases"))
        assertTrue(motionSrc.contains("layers"))
    }

    @Test
    fun aioKit_autoInjectsVectorAndMotionOnTriggers() {
        val bundle1 = AioKit.bundleFor(emptyList(), "const m = aio.vector.createMotion(canvas, beats);")
        assertTrue(bundle1.contains("aio.vector"))
        assertTrue(bundle1.contains("springProgress"))

        val bundle2 = AioKit.bundleFor(emptyList(), "const stage = aio.motionStage.createStage(el, scene);")
        assertTrue(bundle2.contains("aio.motionStage"))
        assertTrue(bundle2.contains("createStage"))

        val bundle3 = AioKit.bundleFor(emptyList(), "aio.museMotion.createStage(el);")
        assertTrue(bundle3.contains("aio.motionStage"))

        val bundle4 = AioKit.bundleFor(listOf("vector", "motion_stage"), "")
        assertTrue(bundle4.contains("aio.vector"))
        assertTrue(bundle4.contains("aio.motionStage"))
    }

    @Test
    fun aioLibraryCatalog_resolvesMuseVectorAndMuseMotion() {
        val museVec = AioLibraryCatalog.resolve("muse-vector")
        assertNotNull(museVec)
        assertTrue(museVec?.aliases?.contains("musevector") == true)

        val museMotion = AioLibraryCatalog.resolve("muse-motion")
        assertNotNull(museMotion)
        assertTrue(museMotion?.aliases?.contains("motion-stage") == true)
        assertTrue(museMotion?.aliases?.contains("living-ink") == true)
        assertTrue(museMotion?.globalHint == "window.Muse")
        assertTrue(museMotion?.urls?.any { it.contains("muse-motion.global.js") } == true)
    }

    @Test
    fun aioKit_promptMentionsV03Capabilities() {
        assertTrue(AioKit.PROMPT.contains("v0.3.0") || AioKit.PROMPT.contains("v3.0"))
        assertTrue(AioKit.PROMPT.contains("vector"))
        assertTrue(AioKit.PROMPT.contains("window.Muse"))
    }

    @Test
    fun legacyNormalizer_autoInjectsMuseMotionGlobal() {
        val html = "<!doctype html><html><head><title>Ink</title></head><body><canvas id='c'></canvas><script>Muse.createPlayer(document.getElementById('c'), {});</script></body></html>"
        val normalized = com.example.engine.LegacyHtmlNormalizer.ensurePlayableHtml(html)
        assertTrue(normalized.contains("https://aio.ark.local/vendor/muse-motion.global.js"))

        val htmlSeed = "<!doctype html><html><head><title>Seed</title></head><body><div id='stage'></div><script>Muse.defineSeed('ink', {fill:'halftone'}); const doc = Muse.direct(['HELLO'], {seed:'ink'});</script></body></html>"
        val normalizedSeed = com.example.engine.LegacyHtmlNormalizer.ensurePlayableHtml(htmlSeed)
        assertTrue(normalizedSeed.contains("https://aio.ark.local/vendor/muse-motion.global.js"))
    }

    @Test
    fun legacyNormalizer_injectsMuseMotionImportMapForEsmImports() {
        val html = "<!doctype html><html><head><title>ESM Muse</title></head><body><div id='stage'></div><script>import { createPlayer, direct } from 'muse-motion'; createPlayer(stage, direct('ALIVE'));</script></body></html>"
        val normalized = com.example.engine.LegacyHtmlNormalizer.ensurePlayableHtml(html)
        assertTrue(normalized.contains(""""muse-motion":"https://aio.ark.local/vendor/muse-motion.js""""))
        assertTrue(normalized.contains("""type="module""""))
    }

    @Test
    fun aioCreationCatalog_infersMotionGraphicForMuseCode() {
        val code = "<canvas id='stage'></canvas><script>Muse.createPlayer(document.body, Muse.direct('INK'));</script>"
        val inferred = com.example.engine.AioCreationCatalog.inferFromCode(code)
        assertTrue(inferred == com.example.engine.CreationCategory.MOTION_GRAPHIC)
    }

    @Test
    fun aioSkillRegistry_matchesMuseMotionAndGivesClaudeSingleFileBrief() {
        val skills = com.example.engine.AioSkillRegistry.matchSkills("create a kinetic typography living ink animation with muse motion")
        assertTrue(skills.any { it.id == "motion_director" })
        val brief = com.example.engine.AioSkillRegistry.buildDirectorBrief("living ink kinetic poster in muse motion")
        assertTrue(brief.contains("window.Muse"))
        assertTrue(brief.contains("dusk_scaffold"))
    }
}
