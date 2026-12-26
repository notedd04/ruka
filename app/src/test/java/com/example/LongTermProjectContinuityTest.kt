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
import com.example.data.local.DevFileEntity
import com.example.data.local.MessageEntity
import com.example.engine.ActiveMemorySliceBuilder
import com.example.engine.AioSandboxVfs
import com.example.engine.DreamingConsolidationWorker
import com.example.engine.ProjectFileCacheRepository
import com.example.engine.ProjectMemoryBank
import com.example.engine.RepoMapBuilder
import com.example.engine.WorkMode
import com.example.engine.WorkModeResolver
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
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LongTermProjectContinuityTest {

    private lateinit var context: Context
    private lateinit var db: AioDatabase
    private lateinit var fileCache: ProjectFileCacheRepository
    private lateinit var memoryBank: ProjectMemoryBank
    private lateinit var sliceBuilder: ActiveMemorySliceBuilder

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fileCache = ProjectFileCacheRepository(db)
        memoryBank = ProjectMemoryBank(context, db)
        sliceBuilder = ActiveMemorySliceBuilder(db, fileCache, memoryBank)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun testModel(contextLen: Int = 64_000): CatalogModel = CatalogModel(
        id = "test-coder",
        providerId = ProviderId.OPENROUTER,
        displayName = "Test Coder",
        description = "Test",
        contextLength = contextLen,
        promptPricePerMillion = 0.0,
        completionPricePerMillion = 0.0,
        isFree = true,
        capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
    )

    @Test
    fun `work mode resolver keeps modular or active projects out of single-shot trap`() {
        val longTermPrompt = "Build a long-term modular TypeScript RPG game with an inventory system"
        assertFalse(WorkModeResolver.prefersSingleShotCreation(longTermPrompt))
        assertTrue(WorkModeResolver.shouldUseDuskScaffold(longTermPrompt, projectIsEmpty = true))
        assertFalse(WorkModeResolver.shouldUseDuskScaffold(longTermPrompt, projectIsEmpty = false))

        // Follow-up in an existing bound project must stay TARGETED_EDIT even without modular keywords
        val followUpMode = WorkModeResolver.resolve(
            prompt = "make combat feel snappier",
            planModeEnabled = false,
            planApproved = false,
            hasActiveProjectTarget = true,
            isDeviceAction = false,
            isCasual = false
        )
        assertEquals(WorkMode.TARGETED_EDIT, followUpMode)

        // Standalone game without an active project remains SINGLE_SHOT
        val freshArcadeMode = WorkModeResolver.resolve(
            prompt = "make a flappy bird game",
            planModeEnabled = false,
            planApproved = false,
            hasActiveProjectTarget = false,
            isDeviceAction = false,
            isCasual = false
        )
        assertEquals(WorkMode.SINGLE_SHOT, freshArcadeMode)
    }

    @Test
    fun `prompt injection instructs active project continuity and allows modular folders`() {
        val prompt = PromptInjectionBuilder.buildCodingPrompt(
            model = testModel(),
            identityName = "AIO",
            autoApproveEnabled = true,
            activeMemorySliceXml = "<repo_map>src/combat.ts</repo_map>",
            hasCachedActiveTarget = true,
            preferSingleRunnableOutput = false
        )
        assertTrue(prompt.contains("ACTIVE PROJECT CONTINUITY"))
        assertTrue(prompt.contains("save_memory"))
        assertTrue(prompt.contains("TARGETED PATCHING"))
        assertFalse(prompt.contains("do NOT need project folders"))
    }

    @Test
    fun `repo map builder extracts symbols across ts, cs, gdscript, and lua`() {
        val tsSummary = RepoMapBuilder.extractStructure(
            "src/systems/inventory.ts",
            """
            export interface ItemStack { id: string; qty: number; }
            export class InventoryManager {
                private slots: ItemStack[] = [];
            }
            export function addItem(id: string) {
                return id;
            }
            """.trimIndent()
        )
        assertEquals("ts", tsSummary.language)
        assertTrue(tsSummary.symbols.any { it.name == "ItemStack" && it.kind == "class" })
        assertTrue(tsSummary.symbols.any { it.name == "InventoryManager" && it.kind == "class" })
        assertTrue(tsSummary.symbols.any { it.name == "addItem" && it.kind == "function" })

        val csSummary = RepoMapBuilder.extractStructure(
            "Assets/Scripts/PlayerStats.cs",
            """
            public struct DamagePacket { public int amount; }
            public class PlayerStats {
                public int hp = 100;
            }
            """.trimIndent()
        )
        assertEquals("cs", csSummary.language)
        assertTrue(csSummary.symbols.any { it.name == "DamagePacket" })
        assertTrue(csSummary.symbols.any { it.name == "PlayerStats" })

        val gdSummary = RepoMapBuilder.extractStructure(
            "scripts/player.gd",
            """
            class_name PlayerBody
            signal health_changed
            func apply_damage(amount):
                pass
            """.trimIndent()
        )
        assertEquals("gd", gdSummary.language)
        assertTrue(gdSummary.symbols.any { it.name == "PlayerBody" && it.kind == "class" })
        assertTrue(gdSummary.symbols.any { it.name == "health_changed" && it.kind == "handler" })
        assertTrue(gdSummary.symbols.any { it.name == "apply_damage" && it.kind == "function" })

        val luaSummary = RepoMapBuilder.extractStructure(
            "src/quests.lua",
            """
            local function startQuest(questId)
                return questId
            end
            """.trimIndent()
        )
        assertEquals("lua", luaSummary.language)
        assertTrue(luaSummary.symbols.any { it.name == "startQuest" && it.kind == "function" })
    }

    @Test
    fun `file cache sync ingests vfs files and active slice injects matched secondary modules`() = runBlocking {
        val projectId = "proj_rpg_longterm"
        val devCombat = DevFileEntity(
            id = "dev_combat_1",
            workspaceId = "ws_aio_dev",
            path = "src/systems/combat.ts",
            language = "ts",
            content = "export function resolveStrike(atk: number, def: number) {\n  return Math.max(1, atk - def);\n}",
            updatedAtMillis = 1_000L,
            projectId = projectId
        )
        val vfsFiles = mapOf(
            "src/index.html" to "<!doctype html><html><body><canvas id=\"game\"></canvas></body></html>",
            "src/systems/inventory.ts" to "export function equipWeapon(slotId: string) {\n  return { equipped: slotId };\n}"
        )

        val focusPath = fileCache.syncProjectSources(
            projectId = projectId,
            activeCreation = null,
            savedDevFiles = listOf(devCombat),
            pastedArtifacts = emptyList(),
            vfsFiles = vfsFiles,
            preferredEntryPath = "src/index.html"
        )
        assertEquals("src/index.html", focusPath)

        val cachedPaths = fileCache.listProjectFiles(projectId).map { it.path }.toSet()
        assertTrue(cachedPaths.contains("src/systems/combat.ts"))
        assertTrue(cachedPaths.contains("src/systems/inventory.ts"))
        assertTrue(cachedPaths.contains("src/index.html"))

        val slice = sliceBuilder.buildSlice(
            projectId = projectId,
            userPrompt = "Update equipWeapon in inventory so two-handed swords clear offhand",
            focusFilePath = focusPath
        )
        val xml = slice.toXmlBlock()
        assertTrue(xml.contains("<repo_map>"))
        assertTrue(xml.contains("src/systems/inventory.ts"))
        assertTrue(xml.contains("role=\"matched_module\""))
        assertTrue(xml.contains("equipWeapon"))
    }

    @Test
    fun `context compactor pins mid-thread game architecture specs across 22 turns`() {
        val turns = mutableListOf<ChatTurn>()
        turns += ChatTurn("user", "Let's start building Ashen Vale, a modular action RPG.")
        turns += ChatTurn("assistant", "Initialized /projects/ashen-vale/ with modular engine loop.")
        for (i in 1..9) {
            if (i == 4) {
                turns += ChatTurn(
                    "user",
                    "Decision: Always use a fixed 60Hz tick rate physics loop and versioned binary save schema v2 for inventory slots."
                )
                turns += ChatTurn(
                    "assistant",
                    "Agreed — physics runs at 60Hz fixed step and save schema v2 preserves inventory slots."
                )
            } else {
                turns += ChatTurn("user", "Tune lantern flicker intensity pass $i on stone pillars.")
                turns += ChatTurn("assistant", "Adjusted ambient flicker pass $i in lighting module.")
            }
        }
        turns += ChatTurn("user", "Now add the blacksmith upgrade modal.")

        val compacted = ConversationContextCompactor.compactForRequest(
            messages = turns,
            systemPrompt = "You are AIO.",
            model = testModel(contextLen = 16_000),
            maxRecentTurns = 6
        )
        assertTrue(compacted.summarizedTurnCount > 0)
        val recapText = compacted.turns.first().content
        assertTrue("Expected pinned specs section in:\n$recapText", recapText.contains("Pinned specs & decisions:"))
        assertTrue("Expected 60Hz physics/save schema spec to survive compaction:\n$recapText", recapText.contains("60Hz"))
        assertTrue(recapText.contains("save schema v2"))
    }

    @Test
    fun `dreaming consolidation writes architecture summary and game system decisions`() = runBlocking {
        val container = AioContainer.getInstance(context)
        val projectId = "proj_dream_rpg_check"
        val convId = "conv_dream_rpg_check"

        try {
            container.projectFileCacheRepository.cacheFile(
                projectId = projectId,
                path = "src/engine/world.ts",
                content = "export class WorldGrid { step(dt: number) {} }"
            )
            container.database.messageDao().upsert(
                MessageEntity(
                    id = "msg_dream_spec_1",
                    conversationId = convId,
                    role = "user",
                    content = "Architecture rule: Never wipe existing save schema slots and keep deterministic combat seed.",
                    providerId = "gemini",
                    modelId = "gemini-4-hydrogen",
                    createdAtMillis = 2_000L
                )
            )

            DreamingConsolidationWorker.consolidateNow(projectId, convId, container)

            val archHits = container.projectMemoryBank.searchMemory(projectId, "WorldGrid")
            assertTrue(archHits.contains("Project Architecture & Modules"))
            assertTrue(archHits.contains("[architecture]"))

            val decHits = container.projectMemoryBank.searchMemory(projectId, "deterministic combat")
            assertTrue(decHits.contains("Game & System Decisions"))
            assertTrue(decHits.contains("[decision]"))
        } finally {
            container.database.fileCacheDao().deleteByProject(projectId)
            container.database.patchJournalDao().deleteByProject(projectId)
            container.database.projectMemoryDao().deleteByProject(projectId)
            container.database.messageDao().deleteByConversation(convId)
        }
    }

    @Test
    fun `vfs zip import unwraps github root directory, detects game category, and blocks zip slip`() = runBlocking {
        val vfs = AioSandboxVfs(context)
        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("my-rpg-main/index.html"))
                zos.write("<!doctype html><html><head><title>My RPG</title></head><body></body></html>".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("my-rpg-main/src/combat/damage.ts"))
                zos.write("export function calcDamage(base: number) { return base * 2; }".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("my-rpg-main/scripts/player.gd"))
                zos.write("extends CharacterBody2D\nfunc _ready(): pass".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("../evil.txt"))
                zos.write("should not extract".toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val res = vfs.importProjectZip(zipBytes, titleHint = "my-rpg-main.zip")
        assertTrue("ZIP import failed: ${res.exceptionOrNull()}", res.isSuccess)
        val manifest = res.getOrThrow()
        try {
            assertEquals("game", manifest.category)
            assertEquals("index.html", manifest.normalizedMainPath())
            val files = vfs.readTextFilesForCompile(manifest.projectId)
            assertTrue(files.containsKey("index.html"))
            assertTrue(files.containsKey("src/combat/damage.ts"))
            assertFalse(files.keys.any { it.contains("evil") })
        } finally {
            vfs.deleteProjectDirectory(manifest.projectId)
        }
    }
}
