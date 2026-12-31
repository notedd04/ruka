package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.GroundingCitation
import com.example.core.stability.BreadcrumbLog
import com.example.engine.TurnActivityVerb
import com.example.engine.TurnSegment
import com.example.engine.TurnTimelineBuilder
import com.example.engine.TurnTimelineCodec
import com.example.gemini.android.DiagnosticsLogger
import com.example.gemini.android.LocalMediaStreamingProxy
import com.example.gemini.android.RequestJournalStore
import com.example.gemini.android.VaultCipher
import com.example.gemini.android.WebSessionGeminiClient
import com.example.gemini.android.WebSessionVault
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiMediaKind
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.parseMarkdownBlocks
import com.example.ui.components.parseMediaItemsJson
import com.example.ui.components.serializeMessageExtrasJson
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step4MediaPipelineTest {

    @Test
    fun `inline aio-audio link embedded in prose parses as AudioBlock instead of plain text`() {
        val md = "Here is your track: [Generated Audio](aio-audio:///data/user/0/com.aistudio.aiomobile.vxqrtn/files/creative_assets/song_37403834.wav) ready to play right here in the chat."
        val blocks = parseMarkdownBlocks(md)
        val audioBlocks = blocks.filterIsInstance<MarkdownBlock.AudioBlock>()
        assertEquals("Expected inline AudioBlock to be extracted from prose", 1, audioBlocks.size)
        assertTrue(audioBlocks.first().source.startsWith("aio-audio:///data/user/0/"))
        assertEquals("Generated Audio", audioBlocks.first().title)
    }

    @Test
    fun `raw aio-audio URI embedded in prose parses as AudioBlock`() {
        val md = "Saved at aio-audio:///data/user/0/app/files/creative_assets/clip.mp3 for playback."
        val blocks = parseMarkdownBlocks(md)
        val audioBlocks = blocks.filterIsInstance<MarkdownBlock.AudioBlock>()
        assertEquals(1, audioBlocks.size)
        assertTrue(audioBlocks.first().source.endsWith("clip.mp3"))
    }

    @Test
    fun `inline aio-media image embedded in prose parses as ImageBlock`() {
        val md = "Generated preview ![Hero Art](aio-media:///data/user/0/app/files/creative_assets/art.png) looks sharp."
        val blocks = parseMarkdownBlocks(md)
        val imageBlocks = blocks.filterIsInstance<MarkdownBlock.ImageBlock>()
        assertEquals(1, imageBlocks.size)
        assertEquals("Hero Art", imageBlocks.first().alt)
    }

    @Test
    fun `inline aio-media-ref image and music links parse cleanly`() {
        val md = "Poster: ![Nebula](aio-media-ref://acct_1/img_99) and track [Music: Synth](aio-media-ref://acct_1/aud_77) done."
        val blocks = parseMarkdownBlocks(md)
        val images = blocks.filterIsInstance<MarkdownBlock.ImageBlock>()
        val audios = blocks.filterIsInstance<MarkdownBlock.AudioBlock>()
        assertEquals(1, images.size)
        assertEquals("aio-media-ref://acct_1/img_99", images.first().source)
        assertEquals(1, audios.size)
        assertEquals("aio-media-ref://acct_1/aud_77", audios.first().source)
    }

    @Test
    fun `serializeMessageExtrasJson and parseMediaItemsJson round trip Gemini media items`() {
        val citations = listOf(GroundingCitation("Ref", "https://example.com"))
        val media = listOf(
            GeminiMediaItem(
                id = "track_1",
                kind = GeminiMediaKind.MUSIC,
                url = "https://lh3.googleusercontent.com/audio/track1",
                title = "Midnight Synth",
                mimeType = "audio/mpeg"
            ),
            GeminiMediaItem(
                id = "img_1",
                kind = GeminiMediaKind.IMAGE,
                url = "https://lh3.googleusercontent.com/img/art1",
                title = "Cover Art",
                mimeType = "image/png"
            )
        )
        val json = serializeMessageExtrasJson(citations, media)
        val parsed = parseMediaItemsJson(json)
        assertEquals(2, parsed.size)
        assertEquals("track_1", parsed[0].id)
        assertEquals(GeminiMediaKind.MUSIC, parsed[0].kind)
        assertEquals("img_1", parsed[1].id)
        assertEquals(GeminiMediaKind.IMAGE, parsed[1].kind)
    }

    @Test
    fun `localMediaStreamingProxy rebinds cross-process loopback and durable refs to live port`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val testCipher = object : VaultCipher {
            override fun encrypt(plaintext: String): String = "ks1:iv:$plaintext"
            override fun decrypt(encoded: String): String? =
                if (encoded.startsWith("ks1:iv:")) encoded.removePrefix("ks1:iv:") else null
        }
        val vault = WebSessionVault(ctx, cipher = testCipher)
        val diagnostics = DiagnosticsLogger(ctx, BreadcrumbLog(ctx))
        val client = WebSessionGeminiClient(
            baseHttpClient = OkHttpClient(),
            vault = vault,
            diagnostics = diagnostics,
            journalStore = RequestJournalStore(ctx)
        )
        val workerProxy = LocalMediaStreamingProxy(ctx, client, diagnostics)
        val uiProxy = LocalMediaStreamingProxy(ctx, client, diagnostics)
        try {
            val remoteItem = GeminiMediaItem(
                id = "img_xproc_1",
                kind = GeminiMediaKind.IMAGE,
                url = "https://lh3.googleusercontent.com/gg/sample_cross_proc.png",
                title = "Cross Process Art",
                mimeType = "image/png"
            )
            val workerUrl = workerProxy.registerPlayableUrl("acct_worker_1", remoteItem)
            assertTrue(workerUrl.startsWith("http://127.0.0.1:"))

            // Repeated registration of the same account/item must be idempotent (no random UUID churn)
            val workerUrlAgain = workerProxy.registerPlayableUrl("acct_worker_1", remoteItem)
            assertEquals("Expected stable idempotent proxy URL", workerUrl, workerUrlAgain)

            // Re-registering an already-live loopback URL must return the same URL without double-wrapping
            val selfLoop = workerProxy.registerPlayableUrl("acct_worker_1", remoteItem.copy(url = workerUrl))
            assertEquals("Expected live loopback URL to pass through unchanged", workerUrl, selfLoop)

            // UI process receives either dead worker loopback URL or durable aio-media-ref
            val reboundFromDeadLoopback = uiProxy.resolvePlayableUrlFromMarkdown(workerUrl)
            assertNotEquals(workerUrl, reboundFromDeadLoopback)
            assertTrue(reboundFromDeadLoopback.startsWith("http://127.0.0.1:"))

            val reboundFromCard = uiProxy.registerPlayableUrl("", remoteItem.copy(url = workerUrl))
            assertNotEquals(workerUrl, reboundFromCard)
            assertTrue(reboundFromCard.startsWith("http://127.0.0.1:"))

            val durableRef = workerProxy.buildDurableRef("acct_worker_1", remoteItem.id)
            val reboundFromRef = uiProxy.resolvePlayableUrlFromMarkdown(durableRef)
            assertTrue(reboundFromRef.startsWith("http://127.0.0.1:"))
        } finally {
            workerProxy.shutdown()
            uiProxy.shutdown()
        }
    }

    @Test
    fun `webSessionVault synchronizes saved accounts across instances via atomic vault file`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val workingCipher = object : VaultCipher {
            override fun encrypt(plaintext: String): String = "ks1:iv:$plaintext"
            override fun decrypt(encoded: String): String? =
                if (encoded.startsWith("ks1:iv:")) encoded.removePrefix("ks1:iv:") else null
        }
        val workerVault = WebSessionVault(ctx, cipher = workingCipher)
        val saved = workerVault.saveAccountWithCookies(
            label = "Cross-Proc User",
            cookieHeader = "__Secure-1PSID=val_sync_1; __Secure-1PSIDTS=val_sync_2"
        )

        val uiVault = WebSessionVault(ctx, cipher = workingCipher)
        val listed = uiVault.listAccounts()
        assertTrue(listed.any { it.id == saved.id && it.label == "Cross-Proc User" })
        val decrypted = uiVault.getDecryptedCookieHeader(saved.id)
        assertTrue(decrypted?.contains("__Secure-1PSID=val_sync_1") == true)
    }

    @Test
    fun `turnTimelineCodec preserves large creations above 12k and replaceFinalProse updates trailing prose`() {
        val builder = TurnTimelineBuilder()
        builder.recordThinking("Planning single-file creation")
        builder.updateStreamingProse("Initial draft text")
        val largeHtml = "```html\n<!doctype html><html><body>" + "A".repeat(25_000) + "</body></html>\n```"
        val replaced = builder.replaceFinalProse(largeHtml)
        assertEquals(2, replaced.size)
        assertFalse((replaced.first() as TurnSegment.Activity).isActive)
        assertEquals(TurnActivityVerb.THINKING, (replaced.first() as TurnSegment.Activity).verb)

        val marker = TurnTimelineCodec.encodeTraceMarker(replaced)
        val decoded = TurnTimelineCodec.extractFromTrace(marker)
        val prose = decoded.filterIsInstance<TurnSegment.Prose>().lastOrNull()
        assertTrue("Expected >25KB prose preserved, actual=${prose?.text?.length}", (prose?.text?.length ?: 0) > 25_000)
    }
}
