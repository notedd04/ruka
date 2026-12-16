package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.ConversationContextCompactor
import com.example.ai.ModelCapability
import com.example.ai.PromptInjectionBuilder
import com.example.ai.ProviderId
import com.example.core.AioContainer
import com.example.data.local.AioDatabase
import com.example.data.local.MessageEntity
import com.example.engine.ActiveMemorySliceBuilder
import com.example.engine.AioPatchEngine
import com.example.engine.AioToolRegistry
import com.example.engine.DreamingConsolidationWorker
import com.example.engine.PatchHunk
import com.example.engine.ProjectFileCacheRepository
import com.example.engine.ProjectMemoryBank
import com.example.engine.RepoMapBuilder
import com.example.engine.ToolCategory
import com.example.engine.ToolEnvironmentCapabilities
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProjectMemoryAndPatchEngineTest {

    private lateinit var context: Context
    private lateinit var db: AioDatabase
    private lateinit var fileCache: ProjectFileCacheRepository
    private lateinit var memoryBank: ProjectMemoryBank
    private lateinit var patchEngine: AioPatchEngine
    private lateinit var sliceBuilder: ActiveMemorySliceBuilder

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fileCache = ProjectFileCacheRepository(db)
        memoryBank = ProjectMemoryBank(context, db)
        patchEngine = AioPatchEngine(db, fileCache, memoryBank)
        sliceBuilder = ActiveMemorySliceBuilder(db, fileCache, memoryBank)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun buildLargeHtmlCreation(extraLines: Int = 220): String = buildString {
        appendLine("<!DOCTYPE html>")
        appendLine("<html lang=\"en\">")
        appendLine("<head>")
        appendLine("  <style>")
        appendLine("    :root { --accent-color: #2563EB; }")
        appendLine("    body { margin: 0; font-family: sans-serif; }")
        appendLine("  </style>")
        appendLine("</head>")
        appendLine("<body>")
        appendLine("  <div id=\"hud-score\">Score: 0</div>")
        appendLine("  <button id=\"start-btn\">Start Game</button>")
        for (i in 1..extraLines) {
            appendLine("  <!-- spacer line $i -->")
        }
        appendLine("  <script>")
        appendLine("    const state = { score: 0, speed: 1.0 };")
        appendLine("    function updateScore(delta) {")
        appendLine("      state.score += delta;")
        appendLine("      return state.score;")
        appendLine("    }")
        appendLine("    function resetArena() {")
        appendLine("      state.score = 0;")
        appendLine("      state.speed = 1.0;")
        appendLine("    }")
        appendLine("    console.log(updateScore(1));")
        appendLine("  </script>")
        appendLine("</body>")
        appendLine("</html>")
    }

    @Test
    fun `semantic file cache returns unchanged on matching hash and structure or range on large files`() = runBlocking {
        val projectId = "proj_m1_test"
        val path = "creations/orbit_game.html"
        val source = buildLargeHtmlCreation(220)
        val cached = fileCache.cacheFile(projectId, path, source)

        // Matching known_hash -> unchanged (~0 tokens)
        val unchanged = fileCache.readFile(projectId, path, knownHash = cached.contentHash)
        assertEquals("unchanged", unchanged.status)
        assertTrue(unchanged.toModelText().contains("UNCHANGED"))

        // Large file without range/known_hash -> structure skeleton
        val structure = fileCache.readFile(projectId, path)
        assertEquals("structure", structure.status)
        assertTrue(structure.body.contains("updateScore"))

        // Specific symbol read -> bounded range containing updateScore
        val bySymbol = fileCache.readFile(projectId, path, symbol = "updateScore")
        assertEquals("range", bySymbol.status)
        assertTrue(bySymbol.body.contains("state.score += delta"))

        // Explicit line range capped cleanly
        val byRange = fileCache.readFile(projectId, path, startLine = 1, endLine = 12)
        assertEquals("range", byRange.status)
        assertEquals(1, byRange.startLine)
        assertEquals(12, byRange.endLine)
    }

    @Test
    fun `repo map builder ranks symbols and fits within strict token budget`() {
        val source = buildLargeHtmlCreation(60)
        val summary = RepoMapBuilder.extractStructure("creations/orbit_game.html", source)
        assertTrue(summary.symbols.any { it.name == "updateScore" })
        assertTrue(summary.symbols.any { it.name == "#hud-score" })
        assertTrue(summary.symbols.any { it.name == "--accent-color" })

        val cachedEntity = com.example.data.local.FileCacheEntity(
            path = "creations/orbit_game.html",
            projectId = "proj_m2",
            content = source,
            contentHash = ProjectFileCacheRepository.sha256Hex(source),
            lineCount = source.lines().size,
            structureSummary = RepoMapBuilder.toStructureJson(summary),
            lastReadAt = 1L,
            lastModifiedAt = 1L
        )
        val map = RepoMapBuilder.renderRepoMap(
            files = listOf(cachedEntity),
            tokenBudget = 160,
            focusPath = "creations/orbit_game.html",
            focusKeywords = setOf("score", "updatescore")
        )
        assertTrue(map.contains("creations/orbit_game.html"))
        assertTrue(com.example.ai.ConversationContextCompactor.estimateTokens(map) <= 180)
    }

    @Test
    fun `patch engine enforces exact match, expected_hash concurrency, hunks dry_run, and syntax verification`() = runBlocking {
        val projectId = "proj_m3_test"
        val path = "creations/orbit_game.html"
        val initial = buildLargeHtmlCreation(10)
        val cached = fileCache.cacheFile(projectId, path, initial)

        // 1. Line-number-only edit must be rejected
        val lineOnlyRes = patchEngine.applyPatch(projectId, path, oldString = "L10-L12", newString = "foo")
        assertFalse(lineOnlyRes.success)
        assertEquals("invalid_input", lineOnlyRes.errorCode)

        // 2. Stale hash must be rejected
        val staleRes = patchEngine.applyPatch(
            projectId = projectId,
            filePath = path,
            oldString = "state.speed = 1.0",
            newString = "state.speed = 2.5",
            expectedHash = "0000deadbeef"
        )
        assertFalse(staleRes.success)
        assertEquals("stale_hash", staleRes.errorCode)

        // 3. Valid exact patch succeeds, writes PatchRecordEntity, and semantic read with old hash returns diff
        val okRes = patchEngine.applyPatch(
            projectId = projectId,
            filePath = path,
            oldString = "    function updateScore(delta) {\n      state.score += delta;\n      return state.score;\n    }",
            newString = "    function updateScore(delta) {\n      state.score += delta * 2;\n      return state.score;\n    }",
            expectedHash = cached.contentHash,
            reason = "Double score multiplier"
        )
        assertTrue(okRes.success)
        assertTrue(okRes.syntaxOk)
        assertNotEquals(cached.contentHash, okRes.newHash)
        assertTrue(okRes.unifiedDiff.contains("state.score += delta * 2"))

        val diffRead = fileCache.readFile(projectId, path, knownHash = cached.contentHash)
        assertEquals("diff", diffRead.status)
        assertTrue(diffRead.unifiedDiff.contains("state.score += delta * 2"))

        // 4. Dry-run multi-hunk leaves stored hash intact
        val dryHunk = patchEngine.applyPatchHunks(
            projectId = projectId,
            filePath = path,
            hunks = listOf(
                PatchHunk(
                    contextBefore = listOf("  <div id=\"hud-score\">Score: 0</div>"),
                    oldLines = listOf("  <button id=\"start-btn\">Start Game</button>"),
                    newLines = listOf("  <button id=\"start-btn\">Launch</button>")
                )
            ),
            expectedHash = okRes.newHash,
            dryRun = true
        )
        assertTrue(dryHunk.success)
        assertEquals("dry_run", dryHunk.status)
        assertEquals(okRes.newHash, fileCache.getCached(projectId, path)?.contentHash)

        // 5. Post-patch syntax verification catches unclosed brace & rolls back atomically (disk stays intact)
        val brokenRes = patchEngine.applyPatch(
            projectId = projectId,
            filePath = path,
            oldString = "    function resetArena() {\n      state.score = 0;\n      state.speed = 1.0;\n    }",
            newString = "    function resetArena() {\n      state.score = 0;\n      if (state.speed > 0) {\n        state.speed = 1.0;",
            expectedHash = okRes.newHash,
            reason = "Introduce syntax error"
        )
        assertFalse(brokenRes.success)
        assertEquals("rolled_back", brokenRes.status)
        assertFalse(brokenRes.syntaxOk)
        assertTrue(brokenRes.syntaxErrors.isNotEmpty())
        assertTrue(brokenRes.toModelText().contains("POST-PATCH SYNTAX ERRORS"))
        assertEquals(okRes.newHash, fileCache.getCached(projectId, path)?.contentHash)
    }

    @Test
    fun `memory bank caps MEMORY md at 200 lines and dreaming worker consolidates patches and constraints`() = runBlocking {
        val projectId = "proj_m4_m5_test"
        // Insert 230 memory entries to verify 200-line / 25 KB cap
        for (i in 1..230) {
            memoryBank.saveMemory(
                projectId = projectId,
                title = "Rule $i",
                content = "Keep invariant number $i intact across updates",
                type = "fact",
                tags = listOf("invariant")
            )
        }
        val boundedIndex = memoryBank.loadMemoryIndexBounded(projectId)
        val lines = boundedIndex.lines().filter { it.isNotBlank() }
        assertTrue("Expected <= 200 lines, got ${lines.size}", lines.size <= ProjectMemoryBank.MEMORY_INDEX_MAX_LINES)
        assertTrue(boundedIndex.toByteArray().size <= ProjectMemoryBank.MEMORY_INDEX_MAX_BYTES)

        // Test search_memory
        val hitsText = memoryBank.searchMemory(projectId, "Rule 230")
        assertTrue(hitsText.contains("Rule 230"))

        // Test Dreaming consolidation from patch journal + conversation constraints
        val container = AioContainer.getInstance(context)
        val dreamProj = "proj_dream_real"
        val path = "creations/dream_app.html"
        val src = buildLargeHtmlCreation(5)
        container.projectFileCacheRepository.cacheFile(dreamProj, path, src)
        container.aioPatchEngine.applyPatch(
            projectId = dreamProj,
            filePath = path,
            oldString = "Score: 0",
            newString = "Score: 100",
            reason = "Start with 100 bonus points"
        )
        val convId = "conv_dream_1"
        container.database.messageDao().upsert(
            MessageEntity(
                id = "m_u1",
                conversationId = convId,
                role = "user",
                content = "Always preserve the cobalt palette and never remove the score HUD.",
                providerId = "gemini",
                modelId = "gemini-4-hydrogen",
                createdAtMillis = 1_000L
            )
        )
        DreamingConsolidationWorker.consolidateNow(dreamProj, convId, container)
        assertNotNull(container.projectMemoryBank.loadConstitutionExcerpt(dreamProj))
        val consolidated = container.projectMemoryBank.searchMemory(dreamProj, "dream_app")
        assertTrue(consolidated.contains("dream_app.html") && consolidated.contains("[fact]"))
        val prefHits = container.projectMemoryBank.searchMemory(dreamProj, "cobalt")
        assertTrue(prefHits.contains("[decision]"))
        val dreamIndex = container.projectMemoryBank.loadMemoryIndexBounded(dreamProj)
        assertTrue(dreamIndex.contains("dream_app.html"))
        container.database.fileCacheDao().deleteByProject(dreamProj)
        container.database.patchJournalDao().deleteByProject(dreamProj)
        container.database.projectMemoryDao().deleteByProject(dreamProj)
        container.database.messageDao().deleteByConversation(convId)
    }

    @Test
    fun `active slice builder, compactor above 75 percent, and tool registry work together`() = runBlocking {
        val projectId = "proj_m6_m7_test"
        val path = "creations/slate_dash.html"
        val largeHtml = buildLargeHtmlCreation(210)
        val cached = fileCache.cacheFile(projectId, path, largeHtml)
        memoryBank.saveMemory(projectId, "Slate Palette", "Always use #1E293B background", "architecture")

        val slice = sliceBuilder.buildSlice(
            projectId = projectId,
            userPrompt = "Update updateScore so combo points double",
            focusFilePath = path
        )
        val xml = slice.toXmlBlock()
        assertTrue(xml.contains("<project_constitution>"))
        assertTrue(xml.contains("<memory_index>"))
        assertTrue(xml.contains("<repo_map>"))
        assertTrue(xml.contains("<active_files>"))
        assertTrue(xml.contains(cached.contentHash))
        assertTrue(xml.contains("updateScore"))

        // Context compactor >75% check replaces older giant fenced code blocks with hash placeholders
        val smallModel = CatalogModel(
            id = "test-16k",
            providerId = ProviderId.OPENROUTER,
            displayName = "Test 16K",
            description = "Test",
            contextLength = 16_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
        )
        val bigFence = "```html\n${largeHtml}\n```"
        val turns = listOf(
            ChatTurn("user", "Build a dashboard"),
            ChatTurn("assistant", "Here it is:\n$bigFence"),
            ChatTurn("user", "Change the title"),
            ChatTurn("assistant", "Updated title."),
            ChatTurn("user", "Now adjust the score multiplier")
        )
        val compacted = ConversationContextCompactor.compactForRequest(
            messages = turns,
            systemPrompt = xml.repeat(25), // force >75% window load
            model = smallModel
        )
        val joined = compacted.turns.joinToString("\n") { it.content }
        assertTrue(joined.contains("apply_patch") || joined.contains("omitted") || compacted.summarizedTurnCount > 0)

        // PromptInjectionBuilder puts active_memory_slice inside <documents>/<context> and instructs apply_patch
        val prompt = PromptInjectionBuilder.buildCodingPrompt(
            model = smallModel,
            identityName = "AIO",
            autoApproveEnabled = true,
            activeMemorySliceXml = xml,
            hasCachedActiveTarget = true
        )
        assertTrue(prompt.contains("active_memory_slice"))
        assertTrue(prompt.contains("apply_patch"))
        assertTrue(prompt.contains("<repo_map>"))

        // AioToolRegistry exposes and parses all M1-M4 tools under READ category (silent loop execution)
        val manifest = AioToolRegistry.buildUnifiedToolManifest(
            caps = ToolEnvironmentCapabilities(false, false, false, false, false),
            compactForVoice = false
        )
        assertTrue(manifest.contains("apply_patch"))
        assertTrue(manifest.contains("read_file"))
        assertTrue(manifest.contains("get_repo_map"))
        assertTrue(manifest.contains("search_memory"))

        val parsed = AioToolRegistry.extractAllToolInvocations(
            markdown = """<tool_call name="apply_patch">{"path":"$path","old_string":"Score: 0","new_string":"Score: 1","expected_hash":"${cached.contentHash}"}</tool_call>"""
        )
        assertEquals(1, parsed.size)
        assertEquals("apply_patch", parsed.first().toolName)
        assertEquals(ToolCategory.READ, parsed.first().category)
    }

    @Test
    fun `cross-provider adapters preserve nested apply_patch_hunks schema and core v19 tools under budget`() {
        val toolsArray = AioToolRegistry.toOpenAiToolsJsonArray(
            ToolEnvironmentCapabilities(
                isOnline = true,
                isGoogleSignedIn = false,
                hasWorkspaceConsent = false,
                hasCodespaces = false,
                hasRemoteBridge = false
            )
        )
        val geminiDecls = AioToolRegistry.toGeminiFunctionDeclarationsJson(toolsArray.toString())
        val geminiNames = (0 until geminiDecls.length()).map { geminiDecls.getJSONObject(it).getString("name") }
        assertTrue(geminiNames.contains("read_file"))
        assertTrue(geminiNames.contains("apply_patch"))
        assertTrue(geminiNames.contains("apply_patch_hunks"))
        assertTrue(geminiNames.contains("save_memory"))

        val hunkDecl = (0 until geminiDecls.length())
            .map { geminiDecls.getJSONObject(it) }
            .first { it.getString("name") == "apply_patch_hunks" }
        val hunksProp = hunkDecl.getJSONObject("parameters")
            .getJSONObject("properties")
            .getJSONObject("hunks")
        assertEquals("array", hunksProp.getString("type"))
        assertEquals("object", hunksProp.getJSONObject("items").getString("type"))

        val sampleMsgs = org.json.JSONArray().apply {
            put(org.json.JSONObject().put("role", "system").put("content", "System prompt"))
            put(org.json.JSONObject().put("role", "user").put("content", "Fix score multiplier"))
        }
        // Set a cap slightly smaller than full openAi tools array so bulky tools trim down to core 9 v19 tools
        val fullToolsLen = toolsArray.toString().length
        val (_, narrowedTools) = com.example.ai.PollinationsAdapter.fitMessagesForCharBudget(
            messagesJson = sampleMsgs,
            toolsArray = toolsArray,
            maxTotalChars = (fullToolsLen - 200).coerceAtLeast(3_500)
        )
        assertNotNull(narrowedTools)
        val narrowedNames = (0 until narrowedTools!!.length())
            .map { narrowedTools.getJSONObject(it).getJSONObject("function").getString("name") }
            .toSet()
        assertTrue(narrowedNames.contains("apply_patch"))
        assertTrue(narrowedNames.contains("read_file"))
        assertTrue(narrowedNames.contains("apply_patch_hunks"))
        assertTrue(narrowedNames.contains("get_repo_map"))
    }
}
