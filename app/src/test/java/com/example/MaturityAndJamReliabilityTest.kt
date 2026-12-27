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

    @Test
    fun `worker turn request and tool invocation codec round trip cleanly across disk`() {
        val taskId = "turn_disk_${System.nanoTime()}"
        val model = testModel(
            id = "anthropic/claude-sonnet-4",
            displayName = "Claude Sonnet 4",
            contextLength = 200_000,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING, ModelCapability.REASONING)
        )
        val request = com.example.engine.AiWorkerTurnRequest(
            taskId = taskId,
            conversationId = "conv_123",
            projectId = "proj_abc",
            workspaceId = "ws_aio_dev",
            userTextSummary = "Build modular WebGL orbital arena",
            model = model,
            attachmentMessageId = "msg_att_1",
            workspaceSystemPrompt = "System prompt",
            knowledgeContextSummary = "Knowledge notes",
            customInstructions = "Strict clean code",
            includeWorkspaceKnowledge = true,
            routingNote = "Preferred tier",
            searchGroundingEnabled = true,
            highThinkingEnabled = true,
            allowAutoFallback = false,
            steeringModeName = TurnSteeringMode.SURGICAL_POLISH.name,
            rebuildFailureSummary = "Previous GLSL error",
            pastedArtifacts = listOf(
                com.example.ai.PastedArtifactDescriptor(
                    artifactId = "art_1",
                    label = "main.js",
                    language = "javascript",
                    lineCount = 140,
                    previewExcerpt = "export function init() {}"
                )
            ),
            isApprovedPlanOverride = true,
            approvedStepOverridePrompt = "Step P1 only",
            deferMessageSaveForSequencer = true
        )

        com.example.engine.AiWorkerTurnRequest.writeDisk(context, request)
        val loaded = com.example.engine.AiWorkerTurnRequest.readDisk(context, taskId)
        assertNotNull(loaded)
        assertEquals(request.taskId, loaded!!.taskId)
        assertEquals(request.conversationId, loaded.conversationId)
        assertEquals(request.projectId, loaded.projectId)
        assertEquals(request.model.id, loaded.model.id)
        assertEquals(request.model.providerId, loaded.model.providerId)
        assertEquals(1, loaded.pastedArtifacts.size)
        assertEquals("art_1", loaded.pastedArtifacts.first().artifactId)
        assertTrue(loaded.isApprovedPlanOverride)
        assertTrue(loaded.deferMessageSaveForSequencer)

        val invocations = listOf(
            com.example.engine.AioToolInvocation(
                id = "tool_1",
                toolName = "write_files_batch",
                category = com.example.engine.ToolCategory.WRITE_OR_EXTERNAL,
                title = "Write 3 files",
                subtitle = "src/main.js",
                rawJson = """{"files":[]}""",
                requiresNetwork = false,
                status = com.example.engine.ToolConfirmationStatus.PENDING,
                resultDetail = "Awaiting user approval"
            )
        )
        val encodedTools = com.example.engine.AioToolInvocationJsonCodec.encodeList(invocations)
        val decodedTools = com.example.engine.AioToolInvocationJsonCodec.decodeList(encodedTools)
        assertEquals(1, decodedTools.size)
        assertEquals("tool_1", decodedTools.first().id)
        assertEquals(com.example.engine.ToolConfirmationStatus.PENDING, decodedTools.first().status)

        com.example.engine.AiWorkerTurnRequest.deleteDisk(context, taskId)
        assertNull(com.example.engine.AiWorkerTurnRequest.readDisk(context, taskId))
    }

    @Test
    fun `worker journal snapshot preserves awaiting approval error metadata and prompt payloads`() {
        val snap = com.example.engine.AiWorkerJournalSnapshot(
            taskId = "task_snap_1",
            conversationId = "conv_9",
            projectId = "proj_9",
            promptSummary = "Fix collision grid",
            modelId = "gemini-2.5-pro",
            status = com.example.engine.AiWorkerTaskStatus.AWAITING_APPROVAL,
            streamedText = "Checking workspace...",
            reasoningText = "Inspecting spatial hash",
            toolStatus = "Awaiting approval: write_files_batch",
            noticeMessage = "Compacted older context",
            segmentsJson = """[{"type":"text"}]""",
            todosJson = """[{"title":"Fix grid"}]""",
            toolConfirmationsJson = """[{"id":"t1"}]""",
            pendingApprovalMsgId = "msg_42",
            pendingApprovalToolId = "t1",
            errorCode = "429",
            failedProviderId = "gemini",
            failedModelId = "gemini-2.5-pro",
            failedModelName = "Gemini 2.5 Pro",
            retryAfterMs = 15_000L,
            canSwitchWebAccount = true,
            isEmptyResponse = false,
            errorConsumed = false,
            rateLimitPromptJson = """{"nextModelId":"gemini-2.5-flash"}""",
            emptyReplyPromptJson = null
        )

        assertTrue(snap.isOngoing())
        val restored = com.example.engine.AiWorkerJournalSnapshot.fromJson(snap.toJson())
        assertNotNull(restored)
        assertEquals(com.example.engine.AiWorkerTaskStatus.AWAITING_APPROVAL, restored!!.status)
        assertEquals("msg_42", restored.pendingApprovalMsgId)
        assertEquals("t1", restored.pendingApprovalToolId)
        assertEquals("429", restored.errorCode)
        assertEquals(15_000L, restored.retryAfterMs)
        assertTrue(restored.canSwitchWebAccount)
        assertFalse(restored.errorConsumed)
        assertEquals("""{"nextModelId":"gemini-2.5-flash"}""", restored.rateLimitPromptJson)
    }

    @Test
    fun `worker service handles start stream complete and cancel intents and coordinator recovers turns`() {
        val controller = org.robolectric.Robolectric.buildService(com.example.engine.AiWorkerProcessService::class.java)
        val service = controller.create().get()
        val taskId = "task_svc_${System.nanoTime()}"

        service.onStartCommand(
            android.content.Intent(context, com.example.engine.AiWorkerProcessService::class.java).apply {
                action = com.example.engine.AiWorkerProcessService.ACTION_START_TASK
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_TASK_ID, taskId)
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_CONVERSATION_ID, "conv_live")
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_PROJECT_ID, "proj_live")
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_PROMPT_SUMMARY, "Build shader")
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_MODEL_ID, "model_x")
            },
            0,
            1
        )
        val coordinator = com.example.engine.AiWorkerCoordinator(context)
        val started = coordinator.findRecoverableTurn("conv_live")
        assertNotNull(started)
        assertEquals(com.example.engine.AiWorkerTaskStatus.INITIALIZING, started!!.status)
        assertNull(coordinator.findRecoverableTurn("conv_other"))

        service.onStartCommand(
            android.content.Intent(context, com.example.engine.AiWorkerProcessService::class.java).apply {
                action = com.example.engine.AiWorkerProcessService.ACTION_UPDATE_STREAM
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_TASK_ID, taskId)
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_STREAM_DELTA, "Hello ")
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_TASK_STATUS, com.example.engine.AiWorkerTaskStatus.STREAMING.name)
            },
            0,
            2
        )
        val streaming = coordinator.getActiveTask()
        assertEquals("Hello ", streaming?.streamedText)
        assertEquals(com.example.engine.AiWorkerTaskStatus.STREAMING, streaming?.status)

        service.onStartCommand(
            android.content.Intent(context, com.example.engine.AiWorkerProcessService::class.java).apply {
                action = com.example.engine.AiWorkerProcessService.ACTION_COMPLETE_TASK
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_TASK_ID, taskId)
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_ERROR_MESSAGE, "Upstream rate limit")
            },
            0,
            3
        )
        val failed = coordinator.getActiveTask()
        assertEquals(com.example.engine.AiWorkerTaskStatus.FAILED, failed?.status)
        assertEquals("Upstream rate limit", failed?.errorMessage)
        assertFalse(failed?.errorConsumed ?: true)

        coordinator.markErrorConsumed(taskId)
        assertTrue(coordinator.getActiveTask()?.errorConsumed == true)

        // Cancelled status check
        service.onStartCommand(
            android.content.Intent(context, com.example.engine.AiWorkerProcessService::class.java).apply {
                action = com.example.engine.AiWorkerProcessService.ACTION_CANCEL_TASK
                putExtra(com.example.engine.AiWorkerProcessService.EXTRA_TASK_ID, taskId)
            },
            0,
            4
        )
        assertEquals(com.example.engine.AiWorkerTaskStatus.CANCELLED, coordinator.getActiveTask()?.status)

        // Stale journal (>15 min old) is automatically evicted
        com.example.engine.AiWorkerProcessService.writeJournalDisk(
            context,
            com.example.engine.AiWorkerJournalSnapshot(
                taskId = "stale_task",
                conversationId = "conv_live",
                projectId = "proj_live",
                promptSummary = "Old",
                modelId = "m",
                status = com.example.engine.AiWorkerTaskStatus.STREAMING,
                updatedAtMillis = System.currentTimeMillis() - 16 * 60 * 1000L
            )
        )
        assertNull(coordinator.findRecoverableTurn("conv_live"))
        assertNull(coordinator.getActiveTask())
        controller.destroy()
    }

    @Test
    fun `provider catalog cache persists models and connected providers across processes`() {
        val m = testModel("openrouter/qwen-coder", "Qwen Coder", 131_072)
        com.example.ai.ProviderCatalogCache.save(
            context = context,
            catalog = listOf(m),
            connectedProviders = setOf(ProviderId.OPENROUTER, ProviderId.ANTHROPIC)
        )
        val loaded = com.example.ai.ProviderCatalogCache.load(context)
        assertEquals(1, loaded.catalog.size)
        assertEquals("openrouter/qwen-coder", loaded.catalog.first().id)
        assertTrue(loaded.connectedProviderIds.contains(ProviderId.OPENROUTER))
        assertTrue(loaded.connectedProviderIds.contains(ProviderId.ANTHROPIC))
        assertFalse(com.example.core.ProcessIdentity.isWorkerProcess(context))
    }
}
