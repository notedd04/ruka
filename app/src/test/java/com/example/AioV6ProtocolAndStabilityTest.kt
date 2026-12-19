package com.example

import com.example.ai.PollinationsRequestCoordinator
import com.example.core.stability.StabilityRedactor
import com.example.engine.DuskProjectCompiler
import com.example.engine.FindingSeverity
import com.example.engine.IntentAndSpeechRouter
import com.example.engine.UserIntent
import com.example.gemini.protocol.BootstrapParseResult
import com.example.gemini.protocol.BootstrapParser
import com.example.gemini.protocol.FramedStreamParser
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiProtocolConstants
import com.example.gemini.protocol.ParsedStreamItem
import com.example.gemini.protocol.ProtocolRedactor
import com.example.gemini.protocol.UsagePageParser
import com.example.ui.components.CmBlock
import com.example.ui.components.parseCommonMarkBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AioV6ProtocolAndStabilityTest {

    @Test
    fun `redacts cookies auth headers and api keys in diagnostics`() {
        val raw = "Cookie: __Secure-1PSID=supersecret123; __Secure-1PSIDTS=ts999; " +
            "Authorization: Bearer abcdefghijkl123456; key=AIzaSyABCDEFGHIJKLMNOPQRSTUVWXYZ12345"
        val cleanStability = StabilityRedactor.redact(raw)
        assertFalse(cleanStability.contains("supersecret123"))
        assertFalse(cleanStability.contains("ts999"))
        assertFalse(cleanStability.contains("abcdefghijkl123456"))
        assertFalse(cleanStability.contains("AIzaSyABCDEFGHIJKLMNOPQRSTUVWXYZ12345"))
        assertTrue(cleanStability.contains("[REDACTED]"))

        val cleanProtocol = ProtocolRedactor.redact(raw)
        assertFalse(cleanProtocol.contains("supersecret123"))
        assertFalse(cleanProtocol.contains("ts999"))
        assertFalse(cleanProtocol.contains("abcdefghijkl123456"))
        assertTrue(cleanProtocol.contains("[REDACTED]"))
    }

    @Test
    fun `extracts bootstrap tokens from gemini app html fixture`() {
        val html = """
            <html><script>
            window.WIZ_global_data = {"SNlM0e":"AOvVaw_TEST_TOKEN_42","cfb2h":"boq_assistant-bard-web-server_20261217.09_p0","FdrFJe":"-9876543210"};
            </script></html>
        """.trimIndent()
        val result = BootstrapParser.parse(html, GeminiProtocolConstants.ENDPOINT_APP, nowMillis = 1000L)
        assertTrue(result is BootstrapParseResult.Success)
        val ok = result as BootstrapParseResult.Success
        assertEquals("AOvVaw_TEST_TOKEN_42", ok.tokens.snlm0e)
        assertEquals("boq_assistant-bard-web-server_20261217.09_p0", ok.tokens.buildLabel)
        assertEquals("-9876543210", ok.tokens.sessionId)
    }

    @Test
    fun `detects sign-in and consent pages`() {
        val login = BootstrapParser.parse(
            html = "<html><title>Sign in</title></html>",
            finalUrl = "https://accounts.google.com/ServiceLogin"
        )
        assertEquals(GeminiErrorCode.AUTH_EXPIRED, (login as BootstrapParseResult.Failure).code)

        val consent = BootstrapParser.parse(
            html = "<html>Before you continue to Google</html>",
            finalUrl = "https://consent.google.com/m?continue=https://gemini.google.com"
        )
        assertEquals(GeminiErrorCode.CONSENT_OR_REGION, (consent as BootstrapParseResult.Failure).code)
    }

    @Test
    fun `stream frame parser diffs cumulative text deltas and extracts remote ids`() {
        val parser = FramedStreamParser()
        val inner1 = """[null,["c_1234567890","r_1234567890"],null,null,[["rc_1234567890",["Hello world"]]]]"""
        val inner2 = """[null,["c_1234567890","r_1234567890"],null,null,[["rc_1234567890",["Hello world, welcome to AIO!"]]]]"""
        val frame1 = ")]}'\n120\n" + wrapWrb(inner1) + "\n"
        val frame2 = "140\n" + wrapWrb(inner2) + "\n"

        val items1 = parser.feedChunk(frame1)
        val delta1 = items1.filterIsInstance<ParsedStreamItem.TextUpdate>().joinToString("") { it.delta }
        assertEquals("Hello world", delta1)
        assertEquals("c_1234567890", parser.currentHandle().conversationId)
        assertEquals("r_1234567890", parser.currentHandle().responseId)
        assertEquals("rc_1234567890", parser.currentHandle().choiceId)

        val items2 = parser.feedChunk(frame2) + parser.finish()
        val delta2 = items2.filterIsInstance<ParsedStreamItem.TextUpdate>().joinToString("") { it.delta }
        assertEquals(", welcome to AIO!", delta2)
    }

    @Test
    fun `classifies http errors into unified error taxonomy`() {
        assertEquals(GeminiErrorCode.AUTH_EXPIRED, FramedStreamParser.classifyHttpFailure(401, "").code)
        assertEquals(GeminiErrorCode.RATE_LIMITED, FramedStreamParser.classifyHttpFailure(429, "").code)
        assertEquals(GeminiErrorCode.BUSY, FramedStreamParser.classifyHttpFailure(503, "overloaded").code)
        assertEquals(GeminiErrorCode.CONSENT_OR_REGION, FramedStreamParser.classifyHttpFailure(403, "consent required").code)
    }

    @Test
    fun `parses usage snapshot without inventing numbers`() {
        assertNull(UsagePageParser.parseUsageHtmlOrJson("no figures here"))
        val snap = UsagePageParser.parseUsageHtmlOrJson(
            "Current usage 11% resets at 1:42 AM · Weekly 4% resets Dec 24",
            nowMillis = 1_700_000_000_000L
        )
        assertNotNull(snap)
        assertEquals(11, snap!!.currentPercent)
        assertEquals("1:42 AM", snap.currentResetAt)
        assertEquals(4, snap.weeklyPercent)
        assertEquals("Dec 24", snap.weeklyResetAt)
        assertFalse(snap.isEstimated)
    }

    @Test
    fun `pollinations 402 payment block suppresses retries until cleared`() {
        PollinationsRequestCoordinator.clearPaymentBlock()
        assertFalse(PollinationsRequestCoordinator.isPaymentBlocked(1000L))
        PollinationsRequestCoordinator.recordPaymentRequired(1000L)
        assertTrue(PollinationsRequestCoordinator.isPaymentBlocked(2000L))
        PollinationsRequestCoordinator.clearPaymentBlock()
        assertFalse(PollinationsRequestCoordinator.isPaymentBlocked(2000L))
    }

    @Test
    fun `intent router keeps casual chat punctuation and artifact questions out of build mode`() {
        assertEquals(UserIntent.CHAT, IntentAndSpeechRouter.classifyIntent(".."))
        assertEquals(UserIntent.CHAT, IntentAndSpeechRouter.classifyIntent("hmm"))
        assertEquals(UserIntent.CHAT, IntentAndSpeechRouter.classifyIntent("just chatting about games"))
        assertEquals(UserIntent.QUESTION, IntentAndSpeechRouter.classifyIntent("the artifact?", hasActiveProject = true))
        assertTrue(IntentAndSpeechRouter.isArtifactInquiry("the artifact?"))
        assertEquals(UserIntent.BUILD_REQUEST, IntentAndSpeechRouter.classifyIntent("build a Spotify player app"))
        assertTrue(IntentAndSpeechRouter.isFrustrationSignal("wtf"))
        assertTrue(IntentAndSpeechRouter.isFrustrationSignal("retry now", "retry now"))
    }

    @Test
    fun `rejects empty backticks and cleans markdown for speech`() {
        assertTrue(IntentAndSpeechRouter.isEffectivelyEmptyResponse("``"))
        assertTrue(IntentAndSpeechRouter.isEffectivelyEmptyResponse("   ...  "))
        assertFalse(IntentAndSpeechRouter.isEffectivelyEmptyResponse("Done!"))

        assertEquals(
            "Player ready.",
            IntentAndSpeechRouter.stripMachineTags("[GITHUB_REPO_TREE notedd04/ruka@main]: Player ready.")
        )

        val spoken = IntentAndSpeechRouter.cleanTextForSpeech(
            "## Summary\nHere is the fix:\n```js\nconsole.log(1)\n```\nSee [docs](https://example.com)."
        )
        assertTrue(spoken.contains("I put the code in the chat."))
        assertFalse(spoken.contains("console.log"))
        assertFalse(spoken.contains("https://"))
        assertFalse(spoken.contains("##"))
    }

    @Test
    fun `commonmark parser handles dividers tables and unclosed streaming fences`() {
        val md = """
            # Title

            ---

            | File | Lines |
            | --- | --- |
            | app.js | 42 |

            ```kotlin
            val x = 1
        """.trimIndent()
        val streamingBlocks = parseCommonMarkBlocks(md, isStreaming = true)
        assertTrue(streamingBlocks.any { it is CmBlock.Heading && it.level == 1 })
        assertTrue(streamingBlocks.any { it is CmBlock.Divider })
        assertTrue(streamingBlocks.any { it is CmBlock.TableBlock && it.headers == listOf("File", "Lines") })
        assertTrue(streamingBlocks.filterIsInstance<CmBlock.CodeBlock>().isEmpty())
        assertTrue(streamingBlocks.any { it is CmBlock.Paragraph && it.text.contains("val x = 1") })

        val closedBlocks = parseCommonMarkBlocks("$md\n```", isStreaming = false)
        val code = closedBlocks.filterIsInstance<CmBlock.CodeBlock>().single()
        assertTrue(code.isClosed)
        assertEquals("kotlin", code.language)
    }

    @Test
    fun `dusk compiler rejects placeholder previews reports brace lines and blocks unchanged retries`() {
        val projId = "test_proj_v6_${System.nanoTime()}"
        DuskProjectCompiler.resetRetryGuard(projId)

        val placeholderFiles = mapOf(
            "src/index.html" to "<html><body><h1>Spotify</h1><p>Clean Architecture Dusk Workspace ready.</p></body></html>",
            "src/app.js" to "function play() {\n  console.log('hi');\n",
            "ROADMAP.md" to "# Ignored bookkeeping"
        )
        val first = DuskProjectCompiler.compileAndCheck(projId, placeholderFiles)
        assertFalse(first.passed)
        assertTrue(first.findings.any { it.file == "src/index.html" && it.severity == FindingSeverity.ERROR })
        assertTrue(first.findings.any { it.file == "src/app.js" && it.line == 1 && it.message.contains("Unclosed") })

        val second = DuskProjectCompiler.compileAndCheck(projId, placeholderFiles)
        assertFalse(second.passed)
        assertEquals("unchanged_hash", second.retryBlockedReason)

        val fixedFiles = mapOf(
            "src/index.html" to "<html><body><h1>Player</h1><button>Play</button><link rel=\"stylesheet\" href=\"./app.css\"><script src=\"./app.js\"></script></body></html>",
            "src/app.css" to "body { color: #18181B; }",
            "src/app.js" to "function play() { return true; }"
        )
        val third = DuskProjectCompiler.compileAndCheck(projId, fixedFiles)
        assertTrue(third.passed)
        assertEquals(0, third.exitCode)
        assertTrue(third.bundleHtml.contains("<style>"))
        assertTrue(third.bundleHtml.contains("<script>"))
    }

    private fun wrapWrb(innerJson: String): String {
        val escaped = innerJson.replace("\\", "\\\\").replace("\"", "\\\"")
        return "[[\"wrb.fr\",null,\"$escaped\"]]"
    }
}
