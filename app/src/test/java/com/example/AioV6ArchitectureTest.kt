package com.example

import com.example.engine.AioStaticValidator
import com.example.engine.IntentClassifier
import com.example.engine.UserIntent
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiMediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests covering AIO v6 intent routing, runtime JS line mapping,
 * and Gemini media metadata contracts without requiring Robolectric SDK downloads.
 */
class AioV6ArchitectureTest {

    @Test
    fun intentClassifier_keepsPunctuationOnlyAndCasualChatOutOfBuildMode() {
        val dots = IntentClassifier.classify("..")
        assertEquals(UserIntent.CHAT, dots.intent)
        assertTrue(dots.isPunctuationOnly)

        val casual = IntentClassifier.classify("just chatting about games")
        assertEquals(UserIntent.CHAT, casual.intent)
        assertFalse(casual.isPunctuationOnly)

        val hmm = IntentClassifier.classify("hmm")
        assertEquals(UserIntent.CHAT, hmm.intent)

        val artifact = IntentClassifier.classify("where is the artifact?")
        assertEquals(UserIntent.QUESTION, artifact.intent)
        assertTrue(artifact.asksForArtifact)

        val frustrated = IntentClassifier.classify("wtf it fails again")
        assertTrue(frustrated.isFrustration)

        val build = IntentClassifier.classify("build a clean audio player screen")
        assertEquals(UserIntent.BUILD_REQUEST, build.intent)
    }

    @Test
    fun mapErrorToSymbol_findsScriptLineInsteadOfDoctypeAtL1() {
        val html = """
            <!doctype html>
            <html>
            <head><title>RetroDungeon</title></head>
            <body>
              <canvas id="c"></canvas>
              <script>
                const player = { x: 0 };
                function step() {
                  return floors.length;
                }
                step();
              </script>
            </body>
            </html>
        """.trimIndent()

        val mapping = AioStaticValidator.mapErrorToSymbol(
            filePath = "src/index.html",
            rawContent = html,
            errorText = "ReferenceError: floors is not defined (line 1)"
        )
        assertNotNull(mapping)
        assertTrue("Expected script line (> 6) but got ${mapping!!.lineNumber}", mapping.lineNumber > 6)
        assertTrue("Snippet should contain floors reference", mapping.snippet.contains("floors"))
    }

    @Test
    fun geminiMediaItem_retainsKindAndCoverArtMetadata() {
        val item = GeminiMediaItem(
            id = "m1",
            kind = GeminiMediaKind.MUSIC,
            url = "https://example.com/track.mp3",
            title = "Night Drive",
            mimeType = "audio/mpeg",
            coverArtUrl = "https://example.com/cover.jpg"
        )
        assertEquals(GeminiMediaKind.MUSIC, item.kind)
        assertEquals("Night Drive", item.title)
        assertEquals("https://example.com/cover.jpg", item.coverArtUrl)
    }
}
