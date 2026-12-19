package com.example

import com.example.engine.IntentClassifier
import com.example.engine.UserIntent
import com.example.gemini.protocol.BootstrapParseResult
import com.example.gemini.protocol.BootstrapParser
import com.example.gemini.protocol.DeltaDiffer
import com.example.gemini.protocol.FramedStreamParser
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiProtocolConstants
import com.example.gemini.protocol.ParsedStreamItem
import com.example.gemini.protocol.ProtocolRedactor
import com.example.gemini.protocol.UsagePageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test suite verifying the unified :gemini-protocol module, IntentClassifier,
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

        val result = BootstrapParser.parse(html, GeminiProtocolConstants.ENDPOINT_APP)
        assertTrue(result is BootstrapParseResult.Success)
        val ok = result as BootstrapParseResult.Success
        assertEquals("AIzaSyFakeToken12345", ok.tokens.snlm0e)
        assertEquals("boq_assistant-bard-web-server_20261217.01_p0", ok.tokens.buildLabel)
        assertEquals("9876543210", ok.tokens.sessionId)
    }

    @Test
    fun testBootstrapParser_missingTokenFailsWithAuthExpired() {
        val html = "<html><body>Sign in with Google</body></html>"
        val result = BootstrapParser.parse(html, "https://accounts.google.com/v3/signin")
        assertTrue(result is BootstrapParseResult.Failure)
        assertEquals(GeminiErrorCode.AUTH_EXPIRED, (result as BootstrapParseResult.Failure).code)
    }

    @Test
    fun testDeltaDiffer_incrementalText() {
        val differ = DeltaDiffer()
        assertEquals("Hello", differ.pushText("Hello"))
        assertEquals(" world", differ.pushText("Hello world"))
        assertEquals("!", differ.pushText("Hello world!"))
        assertEquals("", differ.pushText("Hello world!"))
    }

    @Test
    fun testFramedStreamParser_wrbfrFrames() {
        val inner = """[null,["c_123","r_456"],null,null,[["rc_1",["Hello from Gemini"]]]]"""
        val escaped = inner.replace("\\", "\\\\").replace("\"", "\\\"")
        val chunk = ")]}'\n99\n[[\"wrb.fr\",null,\"$escaped\"]]\n"

        val parser = FramedStreamParser()
        val items = parser.feedChunk(chunk) + parser.finish()
        val text = items.filterIsInstance<ParsedStreamItem.TextUpdate>().joinToString("") { it.delta }
        assertEquals("Hello from Gemini", text)
        assertEquals("c_123", parser.currentHandle().conversationId)
    }

    @Test
    fun testUsagePageParser_htmlAndChatList() {
        val body = "Current usage 14% · Resets at 1:42 AM · Weekly 2% · Resets Dec 24"
        val snapshot = UsagePageParser.parseUsageHtmlOrJson(body)
        assertNotNull(snapshot)
        assertEquals(14, snapshot?.currentPercent)
        assertEquals("1:42 AM", snapshot?.currentResetAt)
        assertEquals(2, snapshot?.weeklyPercent)
        assertEquals("Dec 24", snapshot?.weeklyResetAt)

        val chatListRaw = ")]}'\n99\n[[\"wrb.fr\",\"MaZiqc\",\"[[[\\\"c_abc123\\\",\\\"Spotify Player\\\"]]]\"]]\n"
        val chats = UsagePageParser.parseChatListBatchResponse(chatListRaw)
        assertEquals(1, chats.size)
        assertEquals("c_abc123", chats.first().conversationId)
        assertEquals("Spotify Player", chats.first().title)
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
