package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.ModelExecutionProfile
import com.example.ai.ModelExecutionTier
import com.example.ai.ProviderId
import com.example.data.local.AioDatabase
import com.example.engine.AioPatchEngine
import com.example.engine.AioSandboxVfs
import com.example.engine.CheckpointVerifyStatus
import com.example.engine.CreationCategory
import com.example.engine.CreationInspectionReport
import com.example.engine.CreationProject
import com.example.engine.DuskProjectCompiler
import com.example.engine.ExtractedCreation
import com.example.engine.JamCheckpointCoordinator
import com.example.engine.ProjectFileCacheRepository
import com.example.engine.ProjectMemoryBank
import com.example.engine.StaticIssueSeverity
import com.example.engine.StaticValidationIssue
import com.example.engine.StaticValidationReport
import com.example.engine.TurnQualityGateCoordinator
import com.example.engine.TurnSteeringMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MaturityAndJamReliabilityTest {

    private lateinit var context: Context
    private lateinit var db: AioDatabase
    private lateinit var fileCache: ProjectFileCacheRepository
    private lateinit var memoryBank: ProjectMemoryBank
    private lateinit var vfs: AioSandboxVfs
    private lateinit var patchEngine: AioPatchEngine
    private lateinit var checkpoints: JamCheckpointCoordinator

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fileCache = ProjectFileCacheRepository(db)
        memoryBank = ProjectMemoryBank(context, db)
        vfs = AioSandboxVfs(context)
        patchEngine = AioPatchEngine(db, fileCache, memoryBank, vfs)
        checkpoints = JamCheckpointCoordinator(db, fileCache, vfs, memoryBank)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun testModel(
        id: String,
        displayName: String,
        contextLength: Int,
        capabilities: Set<ModelCapability> = setOf(ModelCapability.TEXT, ModelCapability.CODING)
    ) = CatalogModel(
        id = id,
        providerId = ProviderId.OPENROUTER,
        displayName = displayName,
        description = "Test model",
        contextLength = contextLength,
        promptPricePerMillion = 0.0,
        completionPricePerMillion = 0.0,
        isFree = true,
        capabilities = capabilities
    )

    @Test
    fun `model execution profile resolves frontier balanced and compact tiers with craft contracts`() {
        val frontier = ModelExecutionProfile.resolve(
            testModel(
                id = "anthropic/claude-sonnet-4",
                displayName = "Claude Sonnet 4",
                contextLength = 200_000,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING, ModelCapability.REASONING)
            )
        )
        assertEquals(ModelExecutionTier.FRONTIER_REASONING, frontier.tier)
        assertEquals(2, frontier.maxCriticRepairPasses)
        assertTrue(frontier.repoMapTokenBudget > 1_400)
        val frontierContract = frontier.buildCraftContract(
            preferSingleRunnableOutput = false,
            hasCachedActiveTarget = false,
            isBrowserGameOrMotion = true
        )
        assertTrue(frontierContract.contains("FRONTIER REASONING"))
        assertTrue(frontierContract.contains("ResizeObserver"))

        val balanced = ModelExecutionProfile.resolve(
            testModel(
                id = "openai/gpt-oss-120b",
                displayName = "Balanced Coder",
                contextLength = 128_000
            )
        )
        assertEquals(ModelExecutionTier.STANDARD_BALANCED, balanced.tier)
        val balancedContract = balanced.buildCraftContract(
            preferSingleRunnableOutput = true,
            hasCachedActiveTarget = true,
            isBrowserGameOrMotion = true
        )
        assertTrue(balancedContract.contains("STANDARD BALANCED"))
        assertTrue(balancedContract.contains("apply_patch"))

        val compact = ModelExecutionProfile.resolve(
            testModel(
                id = "meta/llama-8b-mini",
                displayName = "Fast Mini 8B",
                contextLength = 32_000
            )
        )
        assertEquals(ModelExecutionTier.COMPACT_GUIDED, compact.tier)
        assertEquals(1, compact.maxCriticRepairPasses)
        assertTrue(compact.repoMapTokenBudget < balanced.repoMapTokenBudget)
        val compactContract = compact.buildCraftContract(
            preferSingleRunnableOutput = true,
            hasCachedActiveTarget = true,
            isBrowserGameOrMotion = true
        )
        assertTrue(compactContract.contains("COMPACT GUIDED"))
        assertTrue(compactContract.contains("NEVER abbreviate"))
    }

    @Test
    fun `patch engine handles unique indent normalization rejects ambiguous matches and rolls back syntax errors`() = runBlocking {
        val projectId = "proj_patch_hardening"
        val path = "src/game.js"
        val source = """
            export function step(dt) {
                const clamped = Math.min(dt, 0.05);
                return clamped * 2;
            }
            export function duplicateBlock() {
                const speed = 1;
                return speed;
            }
            export function anotherDuplicate() {
                const speed = 1;
                return speed;
            }
        """.trimIndent()
        val cached = fileCache.cacheFile(projectId, path, source)

        // 1. Unique indentation-normalized match succeeds
        val indentRes = patchEngine.applyPatch(
            projectId = projectId,
            filePath = path,
            oldString = "      const clamped = Math.min(dt, 0.05);\n      return clamped * 2;",
            newString = "    const clamped = Math.min(dt, 0.033);\n    return clamped * 3;",
            expectedHash = cached.contentHash,
            reason = "Tighten timestep clamp"
        )
        assertTrue(indentRes.success)
        assertTrue(indentRes.syntaxOk)
        assertTrue(indentRes.status == "applied" || indentRes.message.contains("Applied"))
        assertTrue(fileCache.getCached(projectId, path)!!.content.contains("0.033"))

        // 2. Ambiguous whitespace-normalized match (>= 2) is strictly rejected
        val ambiguousRes = patchEngine.applyPatch(
            projectId = projectId,
            filePath = path,
            oldString = "  const speed = 1;\n  return speed;",
            newString = "  const speed = 5;\n  return speed;",
            expectedHash = indentRes.newHash
        )
        assertFalse(ambiguousRes.success)
        assertEquals("ambiguous", ambiguousRes.errorCode)

        // 3. Syntax-breaking edit rolls back atomically keeping previous valid hash intact
        val brokenRes = patchEngine.applyPatch(
            projectId = projectId,
            filePath = path,
            oldString = "const clamped = Math.min(dt, 0.033);",
            newString = "if (dt > 0) { const clamped = Math.min(dt, 0.033);",
            expectedHash = indentRes.newHash
        )
        assertFalse(brokenRes.success)
        assertEquals("rolled_back", brokenRes.status)
        assertEquals(indentRes.newHash, fileCache.getCached(projectId, path)?.contentHash)
    }

    @Test
    fun `checkpoint coordinator captures state tracks edits marks outcome and rolls back atomically`() = runBlocking {
        val projectId = "proj_checkpoint_atomic_${System.nanoTime()}"
        val originalHtml = "<!DOCTYPE html><html><body style=\"height:100vh\"><canvas id=\"c\"></canvas></body></html>"
        val originalJs = "export const version = 1;"

        fileCache.cacheFile(projectId, "src/index.html", originalHtml)
        fileCache.cacheFile(projectId, "src/main.js", originalJs)
        vfs.syncSourceFileToVfs(projectId, "src/index.html", originalHtml)
        vfs.syncSourceFileToVfs(projectId, "src/main.js", originalJs)

        val expectedPreFiles = vfs.readTextFilesForCompile(projectId).keys
        val cp = checkpoints.beginTurnCheckpoint(
            projectId = projectId,
            turnId = "turn_1",
            promptSummary = "Add post-processing shader pass"
        )
        assertTrue(expectedPreFiles.size >= 2)
        assertEquals(expectedPreFiles.size, cp.preTurnFileCount)
        assertEquals(CheckpointVerifyStatus.PENDING, cp.verifyStatus)

        // Simulate bad turn: mutate main.js and create an extra broken module
        val brokenJs = "export const version = 2; function broken( {"
        fileCache.cacheFile(projectId, "src/main.js", brokenJs)
        vfs.syncSourceFileToVfs(projectId, "src/main.js", brokenJs)
        fileCache.cacheFile(projectId, "src/broken_extra.js", "export const junk = true;")
        vfs.syncSourceFileToVfs(projectId, "src/broken_extra.js", "export const junk = true;")

        checkpoints.recordModifiedFile(projectId, cp.checkpointId, "src/main.js")
        checkpoints.recordModifiedFile(projectId, cp.checkpointId, "src/broken_extra.js")
        checkpoints.markVerificationOutcome(projectId, cp.checkpointId, passed = false, summary = "Syntax check failed")

        val afterFail = checkpoints.latestSummaryFor(projectId)
        assertNotNull(afterFail)
        assertEquals(CheckpointVerifyStatus.FAILED, afterFail!!.verifyStatus)
        assertEquals(2, afterFail.modifiedFiles.size)
        assertTrue(afterFail.canRollback)

        // Atomic rollback restores v1 and deletes broken_extra.js
        val rollback = checkpoints.rollbackTurnCheckpoint(projectId, cp.checkpointId)
        assertTrue(rollback.success)
        assertEquals(expectedPreFiles.size, rollback.restoredCount)
        assertEquals(1, rollback.deletedNewFilesCount)
        assertEquals(originalHtml, rollback.restoredEntryContent)
        assertEquals(originalJs, fileCache.getCached(projectId, "src/main.js")?.content)
        assertNull(fileCache.getCached(projectId, "src/broken_extra.js"))
        assertEquals(CheckpointVerifyStatus.ROLLED_BACK, checkpoints.latestSummaryFor(projectId)?.verifyStatus)
        assertFalse(checkpoints.latestSummaryFor(projectId)!!.canRollback)
    }

    @Test
    fun `dusk compiler catches missing importmap dynamic ES import and GLSL shader defects`() {
        val projectId = "proj_webgl_checks_${System.nanoTime()}"
        DuskProjectCompiler.resetRetryGuard(projectId)

        val brokenReport = DuskProjectCompiler.compileAndCheck(
            projectId = projectId,
            files = mapOf(
                "src/index.html" to """<!DOCTYPE html><html><head><style>canvas{width:100%;height:100vh;}</style></head><body><canvas id="gl"></canvas></body></html>""",
                "src/scene.js" to """
                    import * as THREE from 'three';
                    export async function loadLevel() {
                        await import('./levels/missing_level.js');
                    }
                    export const mat = {
                        fragmentShader: `
                            varying vec2 vUv;
                            void helper() { vec4 c = vec4(1.0); }
                        `
                    };
                """.trimIndent()
            )
        )
        assertFalse(brokenReport.passed)
        val messages = brokenReport.findings.joinToString("\n") { it.message }
        assertTrue("Expected missing importmap error, got:\n$messages", messages.contains("importmap"))
        assertTrue("Expected unresolved dynamic import error, got:\n$messages", messages.contains("missing_level.js"))
        assertTrue("Expected missing GLSL void main error, got:\n$messages", messages.contains("void main()"))

        val cleanReport = DuskProjectCompiler.compileAndCheck(
            projectId = "${projectId}_clean",
            files = mapOf(
                "src/index.html" to """
                    <!DOCTYPE html>
                    <html>
                    <head>
                        <style>canvas{width:100%;height:var(--aio-vh, 100vh);}</style>
                        <script type="importmap">{"imports":{"three":"https://cdn.jsdelivr.net/npm/three@0.170.0/build/three.module.js"}}</script>
                    </head>
                    <body><canvas id="gl"></canvas></body>
                    </html>
                """.trimIndent(),
                "src/scene.js" to """
                    import * as THREE from 'three';
                    export const mat = {
                        vertexShader: `void main() { gl_Position = vec4(0.0, 0.0, 0.0, 1.0); }`,
                        fragmentShader: `void main() { gl_FragColor = vec4(1.0); }`
                    };
                    export function ok() { return THREE != null; }
                """.trimIndent()
            )
        )
        assertTrue("Expected clean WebGL project to pass, got: ${cleanReport.toCompactSummary()}", cleanReport.passed)
    }

    @Test
    fun `quality gate coordinator and steering modes emit accurate verdicts and repair prompts`() {
        val polishDir = TurnSteeringMode.SURGICAL_POLISH.buildDirectiveBlock()
        assertTrue(polishDir.contains("LOCKED ARCHITECTURE"))
        val rebuildDir = TurnSteeringMode.FOCUSED_REBUILD.buildDirectiveBlock(
            priorFailureSummary = "Collapsed canvas at 0px",
            pinnedSpecsSummary = "3D orbital docking sim"
        )
        assertTrue(rebuildDir.contains("CLEAN SLATE"))
        assertTrue(rebuildDir.contains("Collapsed canvas"))
        assertTrue(rebuildDir.contains("3D orbital docking sim"))

        val profile = ModelExecutionProfile.resolve(
            testModel("openai/gpt-4o", "GPT-4o", 128_000)
        )

        val failStatic = StaticValidationReport(
            filePath = "src/index.html",
            passed = false,
            blockingErrorCount = 1,
            warningCount = 0,
            issues = listOf(
                StaticValidationIssue(
                    code = "JS_SYNTAX",
                    message = "Unexpected token '}'",
                    severity = StaticIssueSeverity.ERROR,
                    lineNumber = 42
                )
            )
        )
        val creation = ExtractedCreation(
            fenceLang = "html",
            rawSource = "<html></html>",
            isAioScript = false,
            isTruncatedFence = false,
            startLine = 1,
            endLineInclusive = 1,
            project = CreationProject(
                category = CreationCategory.GAME,
                title = "Docking Sim",
                htmlContent = "<html></html>"
            ),
            contentHash = "abc123"
        )
        val singleVerdict = TurnQualityGateCoordinator.evaluateSingleCreation(
            creation = creation,
            staticReport = failStatic,
            qualityReport = null,
            inspectReport = CreationInspectionReport(
                contentHash = "abc123",
                thumbFile = null,
                screenshotPngBytes = null,
                runtimeErrors = emptyList(),
                isBlankScreen = false,
                hasHorizontalOverflow = false,
                overflowDeltaPx = 0,
                hasCollapsedCanvas = true,
                minCanvasHeightPx = 0,
                domTextLength = 10
            )
        )
        assertFalse(singleVerdict.passed)
        assertEquals(2, singleVerdict.blockingIssueCount)
        val repairPrompt = TurnQualityGateCoordinator.buildMultiFileRepairPrompt("proj_1", singleVerdict, profile)
        assertTrue(repairPrompt.contains("JS_SYNTAX"))
        assertTrue(repairPrompt.contains("collapsed"))
    }
}
