package com.example

import com.example.ai.PollinationsRequestCoordinator
import com.example.core.stability.AioDiagnosticsLogger
import com.example.engine.DuskProjectCompiler
import com.example.engine.FindingSeverity
import com.example.engine.IntentAndSpeechRouter
import com.example.engine.UserIntent
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiWebProtocol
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
        val clean = AioDiagnosticsLogger.redactSecrets(raw)
        assertFalse(clean.contains("supersecret123"))
        assertFalse(clean.contains("ts999"))
        assertFalse(clean.contains("abcdefghijkl123456"))
        assertFalse(clean.contains("AIzaSyABCDEFGHIJKLMNOPQRSTUVWXYZ12345"))
        assertTrue(clean.contains("[REDACTED]"))
    }

    @Test
    fun `extracts bootstrap tokens from gemini app html fixture`() {
        val html = """
            <html><script>
            window.WIZ_global_data = {"SNlM0e":"AOvVaw_TEST_TOKEN_42","cfb2h":"boq_assistant-bard-web-server_20261217.09_p0","FdrFJe":"-9876543210"};
            </script></html>
        """.trimIndent()
        val tokens = GeminiWebProtocol.extractBootstrapTokens(html)
        assertNotNull(tokens)
        assertEquals("AOvVaw_TEST_TOKEN_42", tokens!!.snlm0e)
        assertEquals("boq_assistant-bard-web-server_20261217.09_p0", tokens.buildLabel)
        assertEquals("-9876543210", tokens.fSid)
    }

    @Test
    fun `detects sign-in and consent pages`() {
        assertEquals(
            GeminiErrorCode.AUTH_EXPIRED,
            GeminiWebProtocol.isSignInOrConsentPage("https://accounts.google.com/ServiceLogin")
        )
        assertEquals(
            GeminiErrorCode.CONSENT_OR_REGION,
            GeminiWebProtocol.isSignInOrConsentPage("<html>Before you continue to Google</html>")
        )
        assertNull(
            GeminiWebProtocol.isSignInOrConsentPage("""{"SNlM0e":"valid"}""")
        )
    }

    @Test
    fun `stream frame parser diffs cumulative text deltas and extracts remote ids`() {
        val parser = GeminiWebProtocol.StreamFrameParser()
        val frame1 = """
            )]}'
            120
            [["wrb.fr",null,"[\"c_1234567890\",\"r_1234567890\",\"rc_1234567890\",[\"Hello world\"]]"]]
        """.trimIndent()
        val (delta1, parsed1) = parser.parseChunk(frame1)
        assertEquals("Hello world", delta1?.delta)
        assertEquals("c_1234567890", parsed1.remoteIds.conversationId)
        assertEquals("r_1234567890", parsed1.remoteIds.responseId)
        assertEquals("rc_1234567890", parsed1.remoteIds.candidateId)

        val frame2 = """
            )]}'
            135
            [["wrb.fr",null,"[\"c_1234567890\",\"r_1234567890\",\"rc_1234567890\",[\"Hello world, welcome to AIO!\"]]"]]
        """.trimIndent()
        val (delta2, _) = parser.parseChunk(frame2)
        assertEquals(", welcome to AIO!", delta2?.delta)
    }

    @Test
    fun `classifies http and frame errors into 9-code taxonomy`() {
        assertEquals(GeminiErrorCode.AUTH_EXPIRED, GeminiWebProtocol.classifyHttpOrFrameError(401, ""))
        assertEquals(GeminiErrorCode.RATE_LIMITED, GeminiWebProtocol.classifyHttpOrFrameError(429, ""))
        assertEquals(GeminiErrorCode.TOKEN_STALE, GeminiWebProtocol.classifyHttpOrFrameError(403, "invalid token"))
        assertEquals(GeminiErrorCode.CONSENT_OR_REGION, GeminiWebProtocol.classifyHttpOrFrameError(403, "consent required"))
        assertEquals(GeminiErrorCode.BUSY, GeminiWebProtocol.classifyHttpOrFrameError(503, "overloaded"))
        assertEquals(GeminiErrorCode.CAPABILITY_UNAVAILABLE, GeminiWebProtocol.classifyHttpOrFrameError(200, "video generation requires a paid plan"))
        assertEquals(GeminiErrorCode.PROTOCOL_CHANGED, GeminiWebProtocol.classifyHttpOrFrameError(200, "unexpected format"))
    }

    @Test
    fun `parses usage snapshot without inventing numbers`() {
        assertNull(GeminiWebProtocol.UsageSnapshotParser.parse("no figures here"))
        val snap = GeminiWebProtocol.UsageSnapshotParser.parse(
            "Current usage 11% resets at 1:42 AM · Weekly 4% resets Dec 24",
            nowEpochMs = 1_700_000_000_000L
        )
        assertNotNull(snap)
        assertEquals(11, snap!!.currentPercent)
        assertEquals(4, snap.weeklyPercent)
        assertFalse(snap.isEstimated)
        assertNotNull(snap.currentResetsAt)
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

        // Unchanged hash retry must be blocked
        val second = DuskProjectCompiler.compileAndCheck(projId, placeholderFiles)
        assertFalse(second.passed)
        assertEquals("unchanged_hash", second.retryBlockedReason)

        // Changing content allows re-check and passes when valid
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
}
