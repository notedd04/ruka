package com.example

import com.example.engine.IntentClassifier
import com.example.engine.UserIntent
import com.example.gemini.protocol.BootstrapParser
import com.example.gemini.protocol.DeltaDiffer
import com.example.gemini.protocol.FramedStreamParser
import com.example.gemini.protocol.GeminiProtocolConstants
import com.example.gemini.protocol.ProtocolRedactor
import com.example.gemini.protocol.UsagePageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test suite verifying the Gemini Web Session protocol, IntentClassifier,
 * and Dusk overhaul components per Spec §13, §14, §15.
 */
class WebSessionAndDuskOverhaulTest {

    @Test
    fun testIntentClassifier_casualChat() {
        val intent1 = IntentClassifier.classify("just chatting about games")
        assertEquals(UserIntent.CHAT, intent1.intent)
        assertFalse(intent1.isPunctuationOnly)

        val intent2 = IntentClassifier.classify("hmm..")
        assertEquals(UserIntent.CHAT, intent2.intent)

        val intent3 = IntentClassifier.classify("hello there!")
        assertEquals(UserIntent.CHAT, intent3.intent)
    }

    @Test
    fun testIntentClassifier_punctuationOnly() {
        val intent1 = IntentClassifier.classify("..")
        assertEquals(UserIntent.CHAT, intent1.intent)
        assertTrue(intent1.isPunctuationOnly)

        val intent2 = IntentClassifier.classify("???")
        assertEquals(UserIntent.CHAT, intent2.intent)
        assertTrue(intent2.isPunctuationOnly)
    }

    @Test
    fun testIntentClassifier_buildRequest() {
        val intent = IntentClassifier.classify("build a local music player with audio equalizer")
        assertEquals(UserIntent.BUILD_REQUEST, intent.intent)
        assertFalse(intent.isPunctuationOnly)
    }

    @Test
    fun testIntentClassifier_sharedVocabulary() {
        val intent1 = IntentClassifier.classify("where is the artifact?")
        assertTrue(intent1.asksForArtifact)

        val intent2 = IntentClassifier.classify("download the zip")
        assertTrue(intent2.asksForExportZip)

        val intent3 = IntentClassifier.classify("push to the repo")
        assertTrue(intent3.asksForRepo)
    }

    @Test
    fun testBootstrapParser_success() {
        val html = """
            <html>
            <script>
            var WIZ_global_data = {
                "SNlM0e": "AIzaSyFakeToken12345",
                "cfb2h": "boq_assistant-bard-web-server_20261217.01_p0",
                "FdrFJe": "9876543210"
            };
            </script>
            </html>
        """.trimIndent()

        val tokens = BootstrapParser.parse(html)
        assertNotNull(tokens)
        assertEquals("AIzaSyFakeToken12345", tokens?.snlm0e)
        assertEquals("boq_assistant-bard-web-server_20261217.01_p0", tokens?.bl)
        assertEquals("9876543210", tokens?.fsid)
    }

    @Test
    fun testBootstrapParser_missingTokenReturnsNull() {
        val html = "<html><body>Sign in with Google</body></html>"
        val tokens = BootstrapParser.parse(html)
        assertEquals(null, tokens)
    }

    @Test
    fun testDeltaDiffer_incrementalText() {
        val delta1 = DeltaDiffer.computeDelta("", "Hello")
        assertEquals("Hello", delta1)

        val delta2 = DeltaDiffer.computeDelta("Hello", "Hello world")
        assertEquals(" world", delta2)

        val delta3 = DeltaDiffer.computeDelta("Hello world", "Hello world!")
        assertEquals("!", delta3)
    }

    @Test
    fun testFramedStreamParser_wrbfrFrames() {
        val chunk = """
            )]}'
            [["wrb.fr",null,"[[\"c_123\",[\"r_456\"]],[\"Hello from Gemini\"]]"]]
        """.trimIndent()

        val frames = FramedStreamParser.extractFrames(chunk)
        assertTrue(frames.isNotEmpty())
    }

    @Test
    fun testUsagePageParser_json() {
        val json = """
            {
                "current_tier": "hydrogen",
                "current_usage_percent": 14.5,
                "current_reset_time": "1:42 AM",
                "weekly_usage_percent": 2.0,
                "weekly_reset_time": "Dec 24"
            }
        """.trimIndent()

        val snapshot = UsagePageParser.parse(json)
        assertNotNull(snapshot)
        assertEquals(14.5f, snapshot?.currentPercent)
        assertEquals("1:42 AM", snapshot?.currentResetTime)
        assertEquals(2.0f, snapshot?.weeklyPercent)
    }

    @Test
    fun testProtocolRedactor_redactsSecrets() {
        val raw = "Cookie: __Secure-1PSID=secret_cookie_val_123; __Secure-1PSIDTS=ts_val_456; other=ok"
        val redacted = ProtocolRedactor.redact(raw)
        assertFalse(redacted.contains("secret_cookie_val_123"))
        assertFalse(redacted.contains("ts_val_456"))
        assertTrue(redacted.contains("[REDACTED"))
    }
}
