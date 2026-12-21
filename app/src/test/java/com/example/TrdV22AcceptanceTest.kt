package com.example

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AioDatabase
import com.example.data.local.CreativeAssetEntity
import com.example.data.local.DevFileEntity
import com.example.data.local.DraftBuildEntity
import com.example.data.local.SyncCursorEntity
import com.example.data.local.restoreWipedUnstarred
import com.example.data.local.wipeUnstarredCreationsAndAssets
import com.example.engine.ActiveMemorySliceBuilder
import com.example.engine.AioIconStudioEngine
import com.example.engine.AioIconSymbol
import com.example.engine.AioIndexEngine
import com.example.engine.AioPatchEngine
import com.example.engine.AioRepairRequest
import com.example.engine.AioStaticValidator
import com.example.engine.CreationCategory
import com.example.engine.CrashRecoveryCoordinator
import com.example.engine.ProjectFileCacheRepository
import com.example.engine.ProjectMemoryBank
import com.example.engine.ToolLoopWatchdog
import com.example.ui.components.DotMatrixDraftCard
import com.example.ui.components.ReasoningStatusHeader
import com.example.ui.components.ReasoningStatusParser
import com.example.ui.components.SummaryTimelineSheet
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.ThemeProvider
import com.example.voice.DeviceIntentRouter
import com.example.voice.IntentRiskTier
import com.example.voice.VoiceIntentResolution
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrdV22AcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `room migration 7 to 8 creates all v22 tables and preserves existing rows`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "trd_v22_mig_test_${System.nanoTime()}.db"
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS dev_files (id TEXT NOT NULL PRIMARY KEY, workspaceId TEXT NOT NULL, path TEXT NOT NULL, language TEXT NOT NULL, content TEXT NOT NULL, updatedAtMillis INTEGER NOT NULL, isStarred INTEGER NOT NULL DEFAULT 0)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS creative_assets (id TEXT NOT NULL PRIMARY KEY, workspaceId TEXT NOT NULL, mediaType TEXT NOT NULL, title TEXT NOT NULL, prompt TEXT NOT NULL, modelId TEXT NOT NULL, filePath TEXT NOT NULL, metadataJson TEXT NOT NULL, createdAtMillis INTEGER NOT NULL, isStarred INTEGER NOT NULL DEFAULT 0)"
                    )
                    db.execSQL(
                        "INSERT INTO dev_files (id, workspaceId, path, language, content, updatedAtMillis, isStarred) VALUES ('df_legacy', 'ws_aio_dev', 'creations/legacy.html', 'html', '<html></html>', 100, 1)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val rawHelper = FrameworkSQLiteOpenHelperFactory().create(config)
        val rawDb = rawHelper.writableDatabase
        AioDatabase.MIGRATION_7_8.migrate(rawDb)

        val tables = buildSet {
            rawDb.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
                while (c.moveToNext()) add(c.getString(0))
            }
        }
        assertTrue(tables.contains("event_cache"))
        assertTrue(tables.contains("outbox_commands"))
        assertTrue(tables.contains("code_index_cache"))
        assertTrue(tables.contains("pending_voice_actions"))
        assertTrue(tables.contains("sync_cursors"))
        assertTrue(tables.contains("provider_cooldowns"))
        assertTrue(tables.contains("draft_builds"))

        rawDb.query("SELECT approvalState, thumbnailPath, identityHash FROM dev_files WHERE id='df_legacy'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("APPROVED", c.getString(0))
            assertEquals("", c.getString(1))
            assertEquals("", c.getString(2))
        }
        rawDb.close()
        rawHelper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `transactional wipe unstarred protects starred items and undo restores snapshot`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.devFileDao().upsert(
                DevFileEntity(
                    id = "c_star",
                    workspaceId = "ws_aio_dev",
                    path = "creations/starred.html",
                    language = "html",
                    content = "<html>Starred</html>",
                    isStarred = true
                )
            )
            db.devFileDao().upsert(
                DevFileEntity(
                    id = "c_draft",
                    workspaceId = "ws_aio_dev",
                    path = "creations/unstarred.html",
                    language = "html",
                    content = "<html>Draft</html>",
                    isStarred = false,
                    approvalState = "READY_UNAPPROVED"
                )
            )
            db.creativeAssetDao().upsert(
                CreativeAssetEntity(
                    id = "m_star",
                    workspaceId = "ws_aio_dev",
                    mediaType = "IMAGE",
                    title = "Star Art",
                    prompt = "galaxy",
                    modelId = "imagen",
                    filePath = "/tmp/star.png",
                    isStarred = true
                )
            )
            db.creativeAssetDao().upsert(
                CreativeAssetEntity(
                    id = "m_draft",
                    workspaceId = "ws_aio_dev",
                    mediaType = "IMAGE",
                    title = "Temp Art",
                    prompt = "temp",
                    modelId = "imagen",
                    filePath = "/tmp/temp.png",
                    isStarred = false
                )
            )
            db.draftBuildDao().upsert(
                DraftBuildEntity(
                    id = "draft_temp",
                    workspaceId = "ws_aio_dev",
                    projectId = "ws_aio_dev",
                    title = "Unref Draft",
                    creationType = "Game",
                    status = "READY_UNAPPROVED",
                    entryPath = "creations/unref.html",
                    rawSource = "<html></html>",
                    versionHash = "abc123",
                    linkedCreationId = "nonexistent"
                )
            )

            val snap = db.wipeUnstarredCreationsAndAssets()
            assertEquals(1, snap.deletedDevFiles.size)
            assertEquals(1, snap.deletedCreativeAssets.size)
            assertEquals(1, snap.deletedDraftBuilds.size)
            assertNotNull(db.devFileDao().getById("c_star"))
            assertNull(db.devFileDao().getById("c_draft"))
            assertNotNull(db.creativeAssetDao().getById("m_star"))
            assertNull(db.creativeAssetDao().getById("m_draft"))

            db.restoreWipedUnstarred(snap)
            assertNotNull(db.devFileDao().getById("c_draft"))
            assertNotNull(db.creativeAssetDao().getById("m_draft"))
            assertNotNull(db.draftBuildDao().getById("draft_temp"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `aio index v2 enforces 13 category roots 100 percent coverage and targeted symbol patching`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val fileCache = ProjectFileCacheRepository(db)
            val memoryBank = ProjectMemoryBank(context, db)
            val patchEngine = AioPatchEngine(db, fileCache, memoryBank)

            assertEquals(13, AioIndexEngine.VALID_CATEGORY_ROOTS.size)
            assertTrue(AioIndexEngine.isValidCategory("ui.styles"))
            assertTrue(AioIndexEngine.isValidCategory("domain.logic"))
            assertFalse(AioIndexEngine.isValidCategory("invalidroot.thing"))

            val html = """
                <!DOCTYPE html>
                <html>
                <head><title>Orbit</title></head>
                <body>
                  <div id="hud">0</div>
                  <script>
                    function computeScore(points) {
                      return points * 2;
                    }
                  </script>
                </body>
                </html>
            """.trimIndent()
            val path = "creations/orbit.html"
            val initialDoc = AioIndexEngine.buildIndex(path, html)
            val embeddedHtml = AioIndexEngine.embedIndexInSource(path, html, initialDoc)
            val report = AioIndexEngine.validateIndex(path, embeddedHtml)
            assertTrue("Expected valid AIO_INDEX v2: ${report.toModelText()}", report.valid)
            assertEquals(100, report.coveragePercent)

            val cached = fileCache.cacheFile("proj_idx", path, embeddedHtml)
            val staleRes = patchEngine.patchSymbol(
                projectId = "proj_idx",
                filePath = path,
                symbolName = "computeScore",
                oldString = "return points * 2;",
                newString = "return points * 3;",
                expectedHash = "badhash999"
            )
            assertFalse(staleRes.success)
            assertEquals("stale_hash", staleRes.errorCode)
            assertTrue(staleRes.message.contains("409_STALE_HASH"))

            val okRes = patchEngine.patchSymbol(
                projectId = "proj_idx",
                filePath = path,
                symbolName = "computeScore",
                oldString = "return points * 2;",
                newString = "return points * 3;",
                expectedHash = cached.contentHash
            )
            assertTrue("Expected patchSymbol success: ${okRes.message}", okRes.success)
            assertTrue("Expected syntaxOk but got errors=${okRes.syntaxErrors}", okRes.syntaxOk)
            assertNotEquals(cached.contentHash, okRes.newHash)
        } finally {
            db.close()
        }
    }

    @Test
    fun `static validator watchdog and cooldown formatting behave deterministically`() {
        val broken = "<html><body><div id='a'><script>function x() { if (true) { </script></body></html>"
        val report = AioStaticValidator.validate("creations/broken.html", broken)
        assertFalse(report.passed)
        assertTrue(report.blockingErrorCount > 0)

        val repair = AioRepairRequest(
            title = "Orbit",
            sourceFile = "creations/broken.html",
            errors = listOf("Unexpected end of input"),
            lineNumber = 1,
            symbolName = "x"
        )
        assertTrue(repair.buildRepairPrompt().contains("creations/broken.html"))
        assertTrue(repair.buildRepairPrompt().contains("symbol=`x`"))

        val watchdog = ToolLoopWatchdog(maxToolCallsPerTurn = 25, maxIdenticalCalls = 3)
        assertTrue(watchdog.recordToolCall("read_file", "{}").allowed)
        assertTrue(watchdog.recordToolCall("read_file", "{}").allowed)
        val thirdSame = watchdog.recordToolCall("read_file", "{}")
        assertFalse(thirdSame.allowed)
        assertTrue(thirdSame.abortReason.orEmpty().contains("IDENTICAL_TOOL_LOOP"))

        val now = 1_000_000L
        val formatted = CrashRecoveryCoordinator.formatCooldownRemaining(now + 125_000L, now)
        assertEquals("2m 5s", formatted)
        assertFalse(formatted.contains("Pro", ignoreCase = true))
    }

    @Test
    fun `voice device intent router enforces four tiers and spoken yes no confirmation`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.pendingVoiceActionDao()

            // Tier 1: Safe immediate
            val torch = DeviceIntentRouter.classifyUtterance("turn on flashlight")
            assertNotNull(torch)
            assertEquals(IntentRiskTier.SAFE_IMMEDIATE, torch!!.tier)

            // Tier 4: Blocked destructive
            val blockedRes = DeviceIntentRouter.handleVoiceUtterance(context, dao, "factory reset my phone")
            assertTrue(blockedRes is VoiceIntentResolution.Blocked)

            // Tier 3: Sensitive call requires spoken YES/NO confirmation stored in Room
            val callPrompt = DeviceIntentRouter.handleVoiceUtterance(context, dao, "call 555-0199", nowMillis = 10_000L)
            assertTrue(callPrompt is VoiceIntentResolution.AwaitingSpokenConfirmation)
            assertNotNull(dao.latestAwaiting())

            val cancelled = DeviceIntentRouter.handleVoiceUtterance(context, dao, "no", nowMillis = 12_000L)
            assertTrue(cancelled is VoiceIntentResolution.ConfirmationResolved)
            assertFalse((cancelled as VoiceIntentResolution.ConfirmationResolved).confirmed)
            assertNull(dao.latestAwaiting())

            // Expiry cleans up stale prompt
            DeviceIntentRouter.handleVoiceUtterance(context, dao, "call 555-0199", nowMillis = 20_000L)
            val expiredRes = DeviceIntentRouter.handleVoiceUtterance(context, dao, "yes", nowMillis = 100_000L)
            assertFalse(expiredRes is VoiceIntentResolution.ConfirmationResolved)
        } finally {
            db.close()
        }
    }

    @Test
    fun `icon studio infers concept symbols and renders non-empty vector svg`() {
        val gameBase = AioIconStudioEngine.autoDesignForCreation("Orbit", CreationCategory.GAME)
        val gameDesign = AioIconStudioEngine.applyCustomConcept(
            current = gameBase,
            concept = "Retro Arcade Space Blaster",
            category = CreationCategory.GAME
        )
        val musicBase = AioIconStudioEngine.autoDesignForCreation("Pulse", CreationCategory.MUSIC_PLAYER)
        val musicDesign = AioIconStudioEngine.applyCustomConcept(
            current = musicBase,
            concept = "Synthwave Beat Audio Studio",
            category = CreationCategory.MUSIC_PLAYER
        )
        assertNotEquals(gameDesign.symbol, musicDesign.symbol)
        assertEquals(AioIconSymbol.GAME, gameDesign.symbol)
        assertEquals(AioIconSymbol.MUSIC, musicDesign.symbol)
        val svg = AioIconStudioEngine.generateVectorIconSvg(gameDesign)
        assertTrue(svg.contains("<svg"))
    }

    @Test
    fun `summary header sheet and verify failed clamp work`() {
        var sheetOpened = false
        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                ThemeProvider(
                    themeProfile = ThemeProfile.COBALT_OBSIDIAN,
                    moreVisualsEnabled = true,
                    renderAmbientBackdrop = false
                ) {
                    Column {
                        ReasoningStatusHeader(
                            reasoningTrace = "**Planning UI** Checked layout **Verifying output**",
                            isStreaming = false,
                            onOpenSummarySheet = { sheetOpened = true }
                        )
                        DotMatrixDraftCard(
                            progressPercent = 100,
                            isFinalizing = true,
                            syncCursor = SyncCursorEntity(
                                projectId = "ws_aio_dev",
                                activeBuildJobId = "job_1",
                                activeBuildPhase = "VERIFY_FAILED",
                                focusingOn = "Fix syntax error",
                                issueCount = 2,
                                progressPercent = 100
                            )
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reasoning_status_toggle").performClick()
        assertTrue(sheetOpened)
        composeRule.onNodeWithTag("creation_draft_stage_pill").assertIsDisplayed()
        composeRule.onNodeWithText("CHECK ISSUE").assertIsDisplayed()
    }
}
