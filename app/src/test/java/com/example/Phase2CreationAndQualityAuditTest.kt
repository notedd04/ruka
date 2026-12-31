package com.example

import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.ConversationContextCompactor
import com.example.ai.ModelCapability
import com.example.ai.ProviderId
import com.example.core.security.SecretProviderKey
import com.example.data.local.AppPreferences
import com.example.data.remote.CloudDeletionTombstoneStore
import com.example.engine.AioAutonomousQualityEngine
import com.example.engine.DuskProjectCompiler
import com.example.engine.LegacyHtmlNormalizer
import com.example.engine.ProjectAssetPackager
import com.example.engine.WebResearchClient
import com.example.engine.WorkModeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2CreationAndQualityAuditTest {

    @Test
    fun webResearchClient_blocksPrivateSsrfAndIgnoresCodeFilenames() {
        assertFalse(WebResearchClient.isSafePublicUrl("http://127.0.0.1:8080/secret"))
        assertFalse(WebResearchClient.isSafePublicUrl("http://localhost/admin"))
        assertFalse(WebResearchClient.isSafePublicUrl("http://169.254.169.254/latest/meta-data/"))
        assertFalse(WebResearchClient.isSafePublicUrl("http://10.0.0.5/api"))
        assertFalse(WebResearchClient.isSafePublicUrl("http://printer.local/status"))
        assertTrue(WebResearchClient.isSafePublicUrl("https://developer.android.com/guide"))

        val urls = WebResearchClient.extractUrlsFromPrompt(
            "Check index.html and MainActivity.kt then read github.com/google/guava and https://kotlinlang.org/docs/home.html)"
        )
        assertTrue(urls.any { it.contains("github.com/google/guava") })
        assertTrue(urls.any { it == "https://kotlinlang.org/docs/home.html" })
        assertFalse(urls.any { it.contains("index.html") || it.contains("MainActivity.kt") })
        assertNull(WebResearchClient.normalizeCandidateUrl("http://192.168.1.1/login"))
    }

    @Test
    fun cloudDeletionTombstoneStore_persistsTombstonesAndManifestsAtomically() {
        val tempDir = createTempDirectory("aio_tombstone_test").toFile()
        try {
            val stateFile = File(tempDir, "tombstones.json")
            val store = CloudDeletionTombstoneStore(stateFile)

            store.recordDeletion(CloudDeletionTombstoneStore.COL_CONVERSATIONS, "conv_123", 1000L)
            store.recordDeletion(CloudDeletionTombstoneStore.COL_CONVERSATIONS, "conv_123", 900L) // older ignored
            assertEquals(1000L, store.getTombstones(CloudDeletionTombstoneStore.COL_CONVERSATIONS)["conv_123"])

            store.saveSyncedManifest("user_a", CloudDeletionTombstoneStore.COL_WORKSPACES, mapOf("ws_1" to 2500L))
            val reloaded = CloudDeletionTombstoneStore(stateFile)
            assertEquals(2500L, reloaded.loadSyncedManifest("user_a", CloudDeletionTombstoneStore.COL_WORKSPACES)["ws_1"])

            reloaded.clearTombstone(CloudDeletionTombstoneStore.COL_CONVERSATIONS, "conv_123")
            assertTrue(reloaded.getTombstones(CloudDeletionTombstoneStore.COL_CONVERSATIONS).isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun projectAssetPackager_rewritesCdnAndBareThreeAndMuseImportsToOfflineVendor() {
        val rawHtml = """
            <!doctype html><html><head><title>3D Studio</title>
            <script src="https://cdn.jsdelivr.net/npm/muse-motion@3.0.0/muse-motion.global.js"></script>
            </head><body>
            <script type="module">
              import * as THREE from 'https://cdn.jsdelivr.net/npm/three@0.170.0/build/three.module.min.js';
              import { OrbitControls } from 'https://unpkg.com/three@0.170.0/examples/jsm/controls/OrbitControls.js';
              import { EffectComposer } from 'three/examples/jsm/postprocessing/EffectComposer.js';
            </script></body></html>
        """.trimIndent()

        val rewritten = ProjectAssetPackager.rewriteBareModuleImportsToLocalVendor(rawHtml)
        assertFalse("CDN muse script should be replaced", rewritten.contains("cdn.jsdelivr.net/npm/muse-motion"))
        assertFalse("CDN three module should be replaced", rewritten.contains("cdn.jsdelivr.net/npm/three"))
        assertFalse("CDN examples/jsm should be replaced", rewritten.contains("unpkg.com/three"))
        assertTrue(rewritten.contains("https://aio.ark.local/vendor/muse-motion.global.js"))
        assertTrue(rewritten.contains("""type="importmap""""))
        assertTrue(rewritten.contains("https://aio.ark.local/vendor/three/three.module.min.js"))
        assertTrue(rewritten.contains("three/addons/controls/OrbitControls.js"))
        assertTrue(rewritten.contains("three/examples/jsm/"))
    }

    @Test
    fun legacyHtmlNormalizer_rewritesGeneratedMediaAndExamplesJsmImports() {
        val html = """
            <!doctype html><html><head></head><body>
            <img src="aio-media://hero_banner.png" />
            <audio src="aio-audio://aio_song_01.wav"></audio>
            <script type="module">
              import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
            </script>
            </body></html>
        """.trimIndent()

        val mediaRewritten = LegacyHtmlNormalizer.rewriteGeneratedMediaUrlsForWebView(html)
        assertTrue(mediaRewritten.contains("https://aio.ark.local/aio-media/hero_banner.png"))
        assertTrue(mediaRewritten.contains("https://aio.ark.local/aio-media/aio_song_01.wav"))
        assertFalse(mediaRewritten.contains("aio-media://"))
        assertFalse(mediaRewritten.contains("aio-audio://"))

        val playable = LegacyHtmlNormalizer.ensurePlayableHtml(mediaRewritten)
        assertTrue(playable.contains("https://aio.ark.local/vendor/three/three.module.min.js"))
        assertTrue(playable.contains("three/examples/jsm/"))
    }

    @Test
    fun duskProjectCompiler_readOnlyPreventsRetryGuardPoisoning() {
        val brokenFiles = mapOf("src/index.html" to "<!doctype html><html><body>Clean architecture Dusk workspace ready.</body></html>")
        val projId = "proj_readonly_audit_test"
        val r1 = DuskProjectCompiler.compileAndCheck(projId, brokenFiles, readOnly = true)
        val r2 = DuskProjectCompiler.compileAndCheck(projId, brokenFiles, readOnly = true)
        val r3 = DuskProjectCompiler.compileAndCheck(projId, brokenFiles, readOnly = true)
        val r4 = DuskProjectCompiler.compileAndCheck(projId, brokenFiles, readOnly = true)

        assertFalse(r1.passed)
        assertNull(r4.retryBlockedReason)
        assertFalse(r2.retryBlockedReason?.isNotBlank() == true)
        assertFalse(r3.retryBlockedReason?.isNotBlank() == true)
    }

    @Test
    fun conversationContextCompactor_highOutputCapsAndWorkspaceHintGating() {
        val geminiPro = CatalogModel(
            id = "gemini-4-hydrogen",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Hydrogen",
            description = "Reasoning",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING, ModelCapability.REASONING)
        )
        assertEquals(65_536, ConversationContextCompactor.recommendedMaxOutputTokens(geminiPro, estimatedInputTokens = 1_500))

        val smallOpenRouter = CatalogModel(
            id = "meta/llama-free:free",
            providerId = ProviderId.OPENROUTER,
            displayName = "Llama Free",
            description = "Free",
            contextLength = 16_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
        )
        val smallCap = ConversationContextCompactor.recommendedMaxOutputTokens(smallOpenRouter, estimatedInputTokens = 8_500)
        assertTrue("Expected cap <= 8000 for 16k model, got $smallCap", smallCap <= 8_000)

        val longHtml = "<html><body>" + ("<div class='row'>Item</div>\n".repeat(40)) + "</body></html>"
        val turns = listOf(
            ChatTurn("user", "Build a dashboard"),
            ChatTurn("assistant", "```html\n$longHtml\n```"),
            ChatTurn("user", "Turn 2"),
            ChatTurn("assistant", "Sure"),
            ChatTurn("user", "Turn 3")
        )
        val singleShotCompacted = ConversationContextCompactor.compactForRequest(
            messages = turns,
            systemPrompt = "System",
            model = smallOpenRouter,
            maxRecentTurns = 2,
            ultraCompact = true,
            allowWorkspaceHints = false
        )
        val combinedSingleShot = singleShotCompacted.turns.joinToString("\n") { it.content }
        assertFalse(combinedSingleShot.contains("read_file"))
        assertFalse(combinedSingleShot.contains("apply_patch"))
    }

    @Test
    fun workModeResolver_routesSaasUtilitiesToSingleShot() {
        assertTrue(WorkModeResolver.prefersSingleShotCreation("Build a SaaS invoice tracker dashboard with KPI charts and CSV export"))
        assertTrue(WorkModeResolver.prefersSingleShotCreation("Create a Kanban analytics CRM portal"))
        assertFalse(WorkModeResolver.prefersSingleShotCreation("Build a multi-file Kotlin Android Gradle app with Room database"))
    }

    @Test
    fun qualityEngine_exemptsSvgAndNotationSymbolsWhileFlaggingUiEmojis() {
        val cleanHtml = """
            <!doctype html><html><head><title>Chess & Cards</title></head><body>
            <button><svg viewBox="0 0 24 24"><path d="M5 12h14"/><text x="4" y="4">🚀</text></svg> Start Game</button>
            <div>♠ ♥ ♦ ♣ · ♔ ♕ ♖ · ♩ ♪ · ★ ✓</div>
            </body></html>
        """.trimIndent()
        assertTrue(AioAutonomousQualityEngine.detectUiEmojis(cleanHtml).isEmpty())
        assertEquals(1, AioAutonomousQualityEngine.countInlineSvgIcons(cleanHtml))

        val emojiHtml = """
            <!doctype html><html><body>
            <button>🚀 Launch &#x1f525;</button>
            </body></html>
        """.trimIndent()
        val hits = AioAutonomousQualityEngine.detectUiEmojis(emojiHtml)
        assertTrue("Expected rocket and fire entity emoji hits, got $hits", hits.size >= 2)
    }

    @Test
    fun securityAndPreferences_keepSecretsOutOfAppPreferences() {
        assertEquals("JAMENDO_CLIENT_ID", SecretProviderKey.JAMENDO.envVarName)
        val prefs = AppPreferences()
        assertFalse(prefs.developerMode)
        assertFalse(prefs.systemOverlayEnabled)
    }
}
