package com.example

import com.example.ai.GroundingCitation
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiMediaKind
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.parseMarkdownBlocks
import com.example.ui.components.parseMediaItemsJson
import com.example.ui.components.serializeMessageExtrasJson
import org.junit.Assert.assertEquals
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
}
