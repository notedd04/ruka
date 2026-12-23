package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AioDatabase
import com.example.engine.AioLocalShellEngine
import com.example.engine.AioPatchEngine
import com.example.engine.AioSandboxVfs
import com.example.engine.DuskProjectCompiler
import com.example.engine.FindingSeverity
import com.example.engine.PlanPoint
import com.example.engine.PlanPointStatus
import com.example.engine.PlanRoadmapManager
import com.example.engine.ProjectFileCacheRepository
import com.example.engine.ProjectMemoryBank
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V01ReliabilitySweepTest {

    private lateinit var context: Context
    private lateinit var vfs: AioSandboxVfs
    private lateinit var planManager: PlanRoadmapManager
    private val createdProjectIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        vfs = AioSandboxVfs(context)
        planManager = PlanRoadmapManager(vfs)
    }

    @After
    fun tearDown() = runBlocking {
        createdProjectIds.forEach { pid ->
            runCatching { vfs.deleteProjectDirectory(pid) }
        }
    }

    private fun newProject(prefix: String): String {
        val pid = "${prefix}_${UUID.randomUUID().toString().take(8)}"
        createdProjectIds += pid
        return pid
    }

    @Test
    fun `dusk compiler rejects Android project missing manifest or gradle and malformed xml`() {
        val missingFiles = mapOf(
            "app/src/main/java/com/demo/MainActivity.kt" to "package com.demo\nclass MainActivity {\n}\n"
        )
        val reportMissing = DuskProjectCompiler.compileAndCheck("v01_missing", missingFiles, isExplicitUserRetry = true)
        assertFalse("Missing AndroidManifest.xml / build.gradle.kts must fail", reportMissing.passed)
        assertTrue(reportMissing.findings.any { it.severity == FindingSeverity.ERROR && it.file.contains("AndroidManifest.xml") })
        assertTrue(reportMissing.findings.any { it.severity == FindingSeverity.ERROR && it.file.contains("build.gradle.kts") })
        assertTrue(reportMissing.toCompactSummary().contains("dusk_build_apk"))

        val brokenXml = mapOf(
            "app/src/main/java/com/demo/MainActivity.kt" to "package com.demo\nclass MainActivity {\n}\n",
            "app/build.gradle.kts" to "android {\n}\n",
            "app/src/main/AndroidManifest.xml" to "<manifest><application></manifest>"
        )
        val reportXml = DuskProjectCompiler.compileAndCheck("v01_xml", brokenXml, isExplicitUserRetry = true)
        assertFalse("Malformed XML with mismatched tags must fail", reportXml.passed)
        assertTrue(reportXml.findings.any { it.message.contains("Malformed XML") })
    }

    @Test
    fun `dusk compiler ignores placeholder markers inside comments`() {
        val validWithComment = mapOf(
            "app/src/main/java/com/demo/MainActivity.kt" to """
                package com.demo
                // TODO: implement optional caching later
                /*
                 * workspace ready.
                 */
                class MainActivity {
                    fun run(): Int = 1
                }
            """.trimIndent(),
            "app/build.gradle.kts" to "plugins {\n}\n",
            "app/src/main/AndroidManifest.xml" to """<manifest package="com.demo"><application/></manifest>"""
        )
        val report = DuskProjectCompiler.compileAndCheck("v01_comments", validWithComment, isExplicitUserRetry = true)
        assertTrue("Comments mentioning TODO must not false-fail: ${report.toCompactSummary()}", report.passed)
    }

    @Test
    fun `stale pending roadmap without explicit plan meta does not lock writes`() = runBlocking {
        val pid = newProject("v01_stale_plan")
        vfs.ensureProjectWorkspace(pid, "Stale Roadmap")
        vfs.writeDocFile(
            pid,
            "ROADMAP.md",
            """
                # Roadmap
                - [ ] **P1** Setup files · check: `aio check` · out: `src/a.js`
                - [ ] **P2** Finish UI · check: `aio check` · out: `src/b.js`
            """.trimIndent()
        )
        planManager.clearActiveInMemory()
        val rehydrated = planManager.loadOrRehydrate(pid)
        assertFalse("Stale ROADMAP.md without plan_meta.json must not default awaitingApproval=true", rehydrated.awaitingApproval)
        val guard = planManager.guardToolExecution(pid, "write_file", "src/a.js")
        assertTrue("Normal write must not be blocked by stale unapproved ROADMAP.md: ${guard.exceptionOrNull()?.message}", guard.isSuccess)
    }

    @Test
    fun `plan manager allows shared entry files across steps and resets retryCount on success`() = runBlocking {
        val pid = newProject("v01_retries")
        vfs.ensureProjectWorkspace(pid, "Retry & Shared Files")
        val points = listOf(
            PlanPoint("P1", "Setup project", PlanPointStatus.PENDING, "aio check", "src/feature_a.kt"),
            PlanPoint("P2", "Wire UI", PlanPointStatus.PENDING, "aio check", "MainActivity.kt"),
            PlanPoint("P3", "Configure Gradle", PlanPointStatus.PENDING, "aio check", "build.gradle.kts"),
            PlanPoint("P4", "Verify", PlanPointStatus.PENDING, "aio check", "src/verify.kt")
        )
        planManager.createPlan(pid, points, "Android Plan", "# Plan\n" + "Detailed architecture step. ".repeat(6), isPlanMode = false)

        // Shared entry files are allowed even if listed as later deliverables
        assertTrue(planManager.guardToolExecution(pid, "write_file", "app/src/main/java/com/demo/MainActivity.kt").isSuccess)
        assertTrue(planManager.guardToolExecution(pid, "write_file", "app/build.gradle.kts").isSuccess)

        // Two failures -> one success -> two more failures must NOT auto-block P1
        repeat(2) {
            val st = planManager.recordToolOutcome(pid, "write_file", "Write", "syntax err", ok = false, syntaxOk = false)
            assertEquals(PlanPointStatus.IN_PROGRESS, st.points[0].status)
        }
        val recovered = planManager.recordToolOutcome(pid, "write_file", "Write", "ok", ok = true, syntaxOk = true)
        assertEquals("Successful mutation must reset consecutive retryCount", 0, recovered.points[0].retryCount)

        repeat(2) {
            val st = planManager.recordToolOutcome(pid, "write_file", "Write", "syntax err again", ok = false, syntaxOk = false)
            assertEquals(PlanPointStatus.IN_PROGRESS, st.points[0].status)
            assertFalse("Non-consecutive failures must not block P1", st.points[0].status == PlanPointStatus.BLOCKED)
        }
    }

    @Test
    fun `dusk shell does not falsely fail cat when file content contains NOT_FOUND`() = runBlocking {
        val pid = newProject("v01_shell_cat")
        val db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val fileCache = ProjectFileCacheRepository(db)
            val memoryBank = ProjectMemoryBank(context, db)
            val patchEngine = AioPatchEngine(db, fileCache, memoryBank, vfs)
            val shell = AioLocalShellEngine(vfs, db, fileCache, patchEngine)
            vfs.ensureProjectWorkspace(projectId = pid, title = "Error Enum App")
            vfs.syncSourceFileToVfs(
                pid,
                "src/errors.kt",
                "enum class ApiErr { NOT_FOUND, TIMEOUT }\n// No such file message mapping\n"
            )

            val catOk = shell.execute(pid, "cat src/errors.kt")
            assertEquals("Existing file containing NOT_FOUND must return exit 0", 0, catOk.exitCode)
            assertTrue(catOk.output.contains("enum class ApiErr"))

            val catMissing = shell.execute(pid, "cat src/does_not_exist.kt")
            assertEquals("Actually missing file must still return exit 1", 1, catMissing.exitCode)
        } finally {
            db.close()
        }
    }

    @Test
    fun `dusk compiler catches unclosed delimiters and strings while allowing Kotlin raw strings`() {
        val validRaw = mapOf(
            "app/src/main/java/com/demo/MainActivity.kt" to """
                package com.demo
                class MainActivity {
                    val json = ${"\"\"\""}{"msg": "unclosed { ( [ in raw string is valid"}${"\"\"\""}
                }
            """.trimIndent(),
            "app/build.gradle.kts" to "android {\n}\n",
            "app/src/main/AndroidManifest.xml" to """<manifest package="com.demo"><application/></manifest>"""
        )
        val okReport = DuskProjectCompiler.compileAndCheck("v01_raw_ok", validRaw, isExplicitUserRetry = true)
        assertTrue("Valid Kotlin raw string must pass: ${okReport.toCompactSummary()}", okReport.passed)

        val badDelims = mapOf(
            "app/src/main/java/com/demo/Broken.kt" to "package com.demo\nfun f(x: Int {\n    val items = listOf(1, 2\n    val a = arr[0\n}\n",
            "app/build.gradle.kts" to "android {\n}\n",
            "app/src/main/AndroidManifest.xml" to """<manifest package="com.demo"><application/></manifest>"""
        )
        val badReport = DuskProjectCompiler.compileAndCheck("v01_bad_delim", badDelims, isExplicitUserRetry = true)
        assertFalse("Unclosed paren/bracket must fail", badReport.passed)
        assertTrue(badReport.findings.any { it.message.contains("parenthesis") })
        assertTrue(badReport.findings.any { it.message.contains("bracket") })

        val badString = mapOf(
            "app/src/main/java/com/demo/BadStr.kt" to "package com.demo\nval s = \"hello\n",
            "app/build.gradle.kts" to "android {\n}\n",
            "app/src/main/AndroidManifest.xml" to """<manifest package="com.demo"><application/></manifest>"""
        )
        val strReport = DuskProjectCompiler.compileAndCheck("v01_bad_str", badString, isExplicitUserRetry = true)
        assertFalse("Unclosed string literal must fail", strReport.passed)
        assertTrue(strReport.findings.any { it.message.contains("string literal") })
    }
}
