package com.example

import com.example.engine.EngineeringLoopCheck
import com.example.engine.EngineeringLoopState
import com.example.engine.EngineeringStage
import com.example.engine.IterativeEngineeringLoop
import com.example.engine.NativeAppSceneParser
import com.example.engine.NativeRuntimeKind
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
class Step6And7ArchitectureTest {

    @Test
    fun `native scene parser resolves OpenGL ES 3D runtime and entities`() {
        val json = """
            {
              "title": "Orbital Sandbox",
              "runtime": "gles3",
              "subtitle": "Real-time native 3D",
              "controls": [
                {"id": "speed", "kind": "slider", "label": "Spin Speed", "min": 0, "max": 60, "value": "20"}
              ],
              "entities3d": [
                {"id": "core", "shape": "cube", "x": 0, "y": 0, "z": 0, "scale": 1.2, "color": "#4F8CFF", "spinSpeed": 1.5}
              ]
            }
        """.trimIndent()
        val spec = NativeAppSceneParser.parseOrNull(json)
        assertNotNull(spec)
        assertEquals(NativeRuntimeKind.OPENGLES_3D, spec!!.runtime)
        assertEquals(1, spec.controls.size)
        assertEquals(1, spec.entities3d.size)
    }

    @Test
    fun `iterative engineering loop blocks shipping when checks fail or are missing`() {
        val start = EngineeringLoopState(
            runId = "run_1",
            projectId = "proj_1",
            stage = EngineeringStage.COMPILE_CHECK,
            checks = listOf(EngineeringLoopCheck("cat docs/PLAN.md", passed = false, exitCode = 1, detail = "NOT_FOUND"))
        )
        val afterFail = IterativeEngineeringLoop.evaluateNextStage(start)
        assertEquals(EngineeringStage.REPAIR, afterFail.stage)
        assertFalse(afterFail.shipAllowed)

        val verifyFail = start.copy(stage = EngineeringStage.VERIFY, checks = emptyList())
        assertFalse(IterativeEngineeringLoop.evaluateNextStage(verifyFail).shipAllowed)
    }

    @Test
    fun `iterative engineering loop allows shipping only when all checks pass`() {
        val verifyPass = EngineeringLoopState(
            runId = "run_2",
            projectId = "proj_2",
            stage = EngineeringStage.VERIFY,
            checks = listOf(EngineeringLoopCheck("compile", passed = true, exitCode = 0))
        )
        val shipped = IterativeEngineeringLoop.evaluateNextStage(verifyPass)
        assertEquals(EngineeringStage.SHIP, shipped.stage)
        assertTrue(shipped.shipAllowed)
    }
}
