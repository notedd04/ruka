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
    }

    @Test
    fun aioKit_promptMentionsV03Capabilities() {
        assertTrue(AioKit.PROMPT.contains("v0.3.0") || AioKit.PROMPT.contains("v3.0"))
        assertTrue(AioKit.PROMPT.contains("vector"))
    }
}
