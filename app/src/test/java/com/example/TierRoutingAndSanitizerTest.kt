package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.ModelRouter
import com.example.ai.ProviderId
import com.example.data.local.AioTier
import com.example.data.local.AppPreferences
import com.example.data.local.VoiceNaturalnessMode
import com.example.engine.AioSongSynthesizer
import com.example.engine.AioStagedCreationEngine
import com.example.engine.AioToolRegistry
import com.example.engine.ToolCategory
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.WallpaperThemeExtractor
import com.example.voice.VoiceCallUiState
import com.example.voice.VoicePipelineMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TierRoutingAndSanitizerTest {

    @Test
    fun `model router candidatesForTier orders high medium low tiers and respects cooldowns`() {
        val router = ModelRouter()
        assertTrue(
            router.candidatesForTier(
                tier = AioTier.HIGH,
                catalog = emptyList(),
                connectedProviderIds = setOf(ProviderId.GEMINI)
            ).isEmpty()
        )
        val liveCatalog = listOf(
            CatalogModel(
                id = "gemini-4-carbon",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 4 Carbon",
                description = "Carbon",
                contextLength = 1_048_576,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
            ),
            CatalogModel(
                id = "gemini-4-hydrogen",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 4 Hydrogen",
                description = "Hydrogen",
                contextLength = 1_048_576,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
            ),
            CatalogModel(
                id = "gemini-4-helium",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 4 Helium",
                description = "Helium",
                contextLength = 1_048_576,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
            ),
            CatalogModel(
                id = "gemini-3.5-flash-lite",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 3.5 Flash Lite",
                description = "Lite",
                contextLength = 1_000_000,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.FAST)
            )
        )

        val highOrder = router.candidatesForTier(
            tier = AioTier.HIGH,
            catalog = liveCatalog,
            connectedProviderIds = setOf(ProviderId.GEMINI)
        )
        assertTrue(highOrder.isNotEmpty())
        assertTrue(
            highOrder.first().id in setOf("gemini-4-helium", "gemini-4-carbon", "gemini-4-argon", "gemini-4-hydrogen")
        )

        val lowOrder = router.candidatesForTier(
            tier = AioTier.LOW,
            catalog = liveCatalog,
            connectedProviderIds = setOf(ProviderId.GEMINI)
        )
        assertTrue(lowOrder.isNotEmpty())
        assertTrue(lowOrder.first().id == "gemini-3.5-flash-lite" || lowOrder.first().id == "gemini-4-neon")

        val cooledDown = router.candidatesForTier(
            tier = AioTier.HIGH,
            catalog = liveCatalog,
            connectedProviderIds = setOf(ProviderId.GEMINI),
            isCooldownActive = { it.id == "gemini-4-carbon" }
        )
        assertFalse(cooledDown.any { it.id == "gemini-4-carbon" })
    }

    @Test
    fun `stream sanitizer strips partial STAGE_DRAFT, headings, and workflow leaks while keeping code fences`() {
        val mixed = """
            STAGED CREATION WORKFLOW:
            Laying out
            [[STAGE_DRAFT: Laying out]]
            header + hero + footer
            [[/STAGE_DRAFT]]
            Setting type

            Here is your finished experience:

            ```html
            <!doctype html>
            <html><body><main>Ready</main></body></html>
            ```
        """.trimIndent()

        val cleaned = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(mixed)
        assertFalse(cleaned.contains("STAGED CREATION WORKFLOW"))
        assertFalse(cleaned.contains("STAGE_DRAFT"))
        assertFalse(cleaned.contains("header + hero + footer"))
        assertFalse(cleaned.lines().any { it.trim() == "Laying out" || it.trim() == "Setting type" })
        assertTrue(cleaned.contains("Here is your finished experience:"))
        assertTrue(cleaned.contains("<!doctype html>"))

        val streamingPartial = """
            [[STAGE_DRAFT: Setting type]]
            unclosed draft leak that should disappear
        """.trimIndent()
        val cleanedPartial = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(streamingPartial)
        assertFalse(cleanedPartial.contains("STAGE_DRAFT"))
        assertFalse(cleanedPartial.contains("unclosed draft leak"))

        val strippedStages = AioStagedCreationEngine.stripStageDraftMarkers(mixed)
        assertFalse(strippedStages.contains("STAGE_DRAFT"))
        assertFalse(strippedStages.contains("header + hero + footer"))
        assertTrue(strippedStages.contains("<!doctype html>"))
    }

    @Test
    fun `extractAllToolInvocations parses voice audio, music track, and full github lifecycle tools`() {
        val raw = """
            <tool_call name="generate_voice_audio">{"text":"Welcome back to your workspace."}</tool_call>
            <tool_call name="generate_music_track">{"title":"Cobalt Pulse","style":"synthwave","bpm":116,"bars":4,"key":"Am"}</tool_call>
            <tool_call name="github_create_repo">{"name":"demo-orbit","description":"Test repo","private":true}</tool_call>
            <tool_call name="github_delete_repo">{"repo":"octo/old-repo"}</tool_call>
            <tool_call name="github_list_releases">{"repo":"octo/demo-orbit"}</tool_call>
            <tool_call name="github_create_release">{"repo":"octo/demo-orbit","tag_name":"v1.0.0","name":"Launch","repo_asset_path":"tasks/t1/dist/index.html"}</tool_call>
            <tool_call name="github_list_repos">{"limit":10}</tool_call>
            <tool_call name="github_write_file">{"repo":"octo/demo-orbit","path":"README.md","content":"Hello"}</tool_call>
            <tool_call name="github_create_branch">{"repo":"octo/demo-orbit","branch":"release/v1","from":"main"}</tool_call>
            <tool_call name="github_create_pr">{"repo":"octo/demo-orbit","title":"Release v1","head":"release/v1","base":"main"}</tool_call>
            <tool_call name="github_trigger_workflow">{"repo":"octo/demo-orbit","workflow":"release.yml","ref":"main"}</tool_call>
        """.trimIndent()

        val calls = AioToolRegistry.extractAllToolInvocations(raw, emptyList())
        assertEquals(11, calls.size)
        assertEquals("generate_voice_audio", calls[0].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[0].category)
        assertTrue(AioToolRegistry.isAutonomousSandboxWrite(calls[0]))

        assertEquals("generate_music_track", calls[1].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[1].category)
        assertTrue(AioToolRegistry.isAutonomousSandboxWrite(calls[1]))

        assertEquals("github_create_repo", calls[2].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[2].category)

        assertEquals("github_delete_repo", calls[3].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[3].category)

        assertEquals("github_list_releases", calls[4].toolName)
        assertEquals(ToolCategory.READ, calls[4].category)

        assertEquals("github_create_release", calls[5].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[5].category)

        assertEquals("github_list_repos", calls[6].toolName)
        assertEquals(ToolCategory.READ, calls[6].category)

        assertEquals("github_write_file", calls[7].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[7].category)

        assertEquals("github_create_branch", calls[8].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[8].category)

        assertEquals("github_create_pr", calls[9].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[9].category)

        assertEquals("github_trigger_workflow", calls[10].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, calls[10].category)
    }

    @Test
    fun `aio song synthesizer creates valid 44100Hz 16-bit PCM RIFF WAVE file`() {
        val spec = AioSongSynthesizer.SongSpec(
            title = "Midnight Telemetry",
            style = "synthwave",
            bpm = 120,
            bars = 4,
            key = "Am"
        )
        val bytes = AioSongSynthesizer.synthesizeTrackWav(spec)
        assertTrue(bytes.size > 10_000)
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(bytes, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(bytes, 36, 4, Charsets.US_ASCII))

        val sampleRate = ByteBuffer.wrap(bytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val bitsPerSample = ByteBuffer.wrap(bytes, 34, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
        assertEquals(44_100, sampleRate)
        assertEquals(16, bitsPerSample)

        val tempFile = File.createTempFile("aio_song_test_", ".wav")
        try {
            AioSongSynthesizer.synthesizeTrackToFile(spec, tempFile)
            assertTrue(tempFile.exists())
            assertEquals(bytes.size.toLong(), tempFile.length())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `casual voice badges hide internal vendor names while developer mode exposes them`() {
        val state = VoiceCallUiState(
            isOpen = true,
            pipelineMode = VoicePipelineMode.GEMINI_LIVE_VERIFIED,
            voiceNaturalnessMode = VoiceNaturalnessMode.GEMINI_NATURAL
        )
        val casualBadge = state.displayBadge(developerMode = false)
        assertFalse(casualBadge.contains("Gemini", ignoreCase = true))
        assertFalse(casualBadge.contains("LIVE_VERIFIED", ignoreCase = true))

        val devBadge = state.displayBadge(developerMode = true)
        assertTrue(devBadge.contains("Gemini", ignoreCase = true))

        val openaiCasualLabel = VoiceCallUiState.displayModeLabel(VoiceNaturalnessMode.OPENAI_TTS, developerMode = false)
        assertFalse(openaiCasualLabel.contains("OpenAI", ignoreCase = true))
    }

    @Test
    fun `api 27 android 8_1 defaults to system theme and extracts wallpaper seed safely`() {
        val defaults = AppPreferences()
        assertEquals(ThemePreference.SYSTEM, defaults.themePreference)
        assertFalse(defaults.developerMode)

        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFF1D4ED8.toInt())
        }
        val seed = WallpaperThemeExtractor.extractSeedColorsFromBitmap(bitmap)
        bitmap.recycle()
        assertTrue(seed.first != 0L)
        assertTrue(seed.second != 0L)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val res = WallpaperThemeExtractor.readSystemWallpaperSeeds(context)
        assertTrue(res.first == null || res.first != 0)
    }
}
