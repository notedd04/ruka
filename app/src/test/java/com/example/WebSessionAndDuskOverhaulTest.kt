package com.example

import com.example.engine.DuskProjectCompiler
import com.example.engine.FindingSeverity
import com.example.engine.IntentClassifier
import com.example.engine.UserIntent
import com.example.gemini.android.GeminiWebAuthUrlPolicy
import com.example.gemini.protocol.BootstrapParseResult
import com.example.gemini.protocol.BootstrapParser
import com.example.gemini.protocol.DeltaDiffer
import com.example.gemini.protocol.FramedStreamParser
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiProtocolConstants
import com.example.gemini.protocol.ParsedStreamItem
import com.example.gemini.protocol.ProtocolRedactor
import com.example.gemini.protocol.UsagePageParser
import com.example.voice.VoiceAudioRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun testDuskCompiler_androidProjectPassesWithoutIndexHtml() {
        val pid = "test_android_${System.nanoTime()}"
        val files = mapOf(
            "app/build.gradle.kts" to "android { compileSdk = 36 }",
            "app/src/main/AndroidManifest.xml" to "<manifest package=\"com.example.demo\" />",
            "app/src/main/java/com/example/demo/MainActivity.kt" to "class MainActivity { fun run() { val x = \"{\" } }",
            "docs/ROADMAP.md" to "# Roadmap\n- [ ] P1 Setup",
            ".aio/activity.json" to ""
        )
        val report = DuskProjectCompiler.compileAndCheck(pid, files, isExplicitUserRetry = true)
        assertTrue(report.passed)
        assertEquals("android", report.projectKind)
        assertEquals(0, report.findings.count { it.severity == FindingSeverity.ERROR })
    }

    @Test
    fun testDuskCompiler_ignoresBracesInCommentsAndTemplateLiteralsAndInlinesModules() {
        val pid = "test_web_${System.nanoTime()}"
        val files = mapOf(
            "src/index.html" to """<html><body><link rel="stylesheet" href="./styles/app.css"><script type="module" src="./app/main.js?v=1"></script></body></html>""",
            "src/styles/app.css" to "/* { comment brace */\nbody { color: white; }",
            "src/app/main.js" to "// {\nconst msg = `hello { world`;\nexport function init() { return msg; }"
        )
        val report = DuskProjectCompiler.compileAndCheck(pid, files, isExplicitUserRetry = true)
        assertTrue(report.passed)
        assertEquals("web", report.projectKind)
        assertTrue(report.bundleHtml.contains("<style>"))
        assertTrue(report.bundleHtml.contains("""<script type="module">"""))
        assertTrue(report.bundleHtml.contains("color: white"))
        assertTrue(report.bundleHtml.contains("export function init"))
    }

    @Test
    fun testDuskCompiler_blocksPlaceholderAndUnchangedRetry() {
        val pid = "test_retry_${System.nanoTime()}"
        val stubFiles = mapOf(
            "src/index.html" to "<html><body><p>Clean Architecture Dusk Workspace ready.</p></body></html>"
        )
        val first = DuskProjectCompiler.compileAndCheck(pid, stubFiles, isExplicitUserRetry = false)
        assertFalse(first.passed)
        assertTrue(first.findings.any { it.message.contains("placeholder", ignoreCase = true) })

        val second = DuskProjectCompiler.compileAndCheck(pid, stubFiles, isExplicitUserRetry = false)
        assertFalse(second.passed)
        assertEquals("unchanged_hash", second.retryBlockedReason)

        DuskProjectCompiler.resetRetryGuard(pid)
    }

    @Test
    fun testDuskCompiler_detectsUnclosedBraceWithLineNumber() {
        val pid = "test_brace_${System.nanoTime()}"
        val files = mapOf(
            "src/index.html" to "<html><body><div id='app'></div></body></html>",
            "src/app.js" to "const a = 1;\nfunction broken() {\n  return a;\n"
        )
        val report = DuskProjectCompiler.compileAndCheck(pid, files, isExplicitUserRetry = true)
        assertFalse(report.passed)
        val finding = report.findings.firstOrNull { it.file == "src/app.js" }
        assertNotNull(finding)
        assertEquals(2, finding?.line)
    }

    @Test
    fun testGeminiWebAuthUrlPolicy_allowsRegionalGoogleAndBlocksExternal() {
        assertTrue(GeminiWebAuthUrlPolicy.isAllowedNavigation("https://accounts.google.co.uk/v3/signin", true))
        assertTrue(GeminiWebAuthUrlPolicy.isAllowedNavigation("https://myaccount.google.com/device-verify", true))
        assertTrue(GeminiWebAuthUrlPolicy.isAllowedNavigation("https://consent.google.com/m", true))
        assertTrue(GeminiWebAuthUrlPolicy.isAllowedNavigation("https://accounts.youtube.com/accounts/CheckCookie", true))
        assertTrue(GeminiWebAuthUrlPolicy.isAllowedNavigation("https://gemini.google.com/app", true))
        assertTrue(GeminiWebAuthUrlPolicy.isAllowedNavigation("https://example-captcha.cdn.net/frame", false))
        assertFalse(GeminiWebAuthUrlPolicy.isAllowedNavigation("https://evil.example.com/phish", true))
    }

    @Test
    fun testGeminiWebAuthUrlPolicy_extractsSafeIntentFallback() {
        val goodIntent =
            "intent://accounts.google.com/v3/signin#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Fgemini.google.com%2Fapp;end"
        assertEquals("https://gemini.google.com/app", GeminiWebAuthUrlPolicy.extractAllowedFallbackUrl(goodIntent))

        val badIntent =
            "intent://foo#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Fevil.example.com%2F;end"
        assertNull(GeminiWebAuthUrlPolicy.extractAllowedFallbackUrl(badIntent))
    }

    @Test
    fun testGeminiWebAuthUrlPolicy_nudgeToGeminiAppSafety() {
        assertFalse(GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp("https://accounts.google.com/CheckCookie", false))
        assertFalse(GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp("https://gemini.google.com/app", true))
        assertFalse(
            GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp(
                "https://accounts.google.com/v3/signin/challenge/pwd?continue=https%3A%2F%2Fgemini.google.com%2Fapp",
                true
            )
        )
        assertFalse(
            GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp(
                "https://accounts.google.com/v3/signin/challenge/dp?TL=abc",
                true
            )
        )
        assertFalse(
            GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp(
                "https://accounts.google.com/AccountChooser?continue=https%3A%2F%2Fgemini.google.com%2Fapp",
                true
            )
        )
        assertTrue(
            GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp(
                "https://accounts.google.com/CheckCookie?continue=https%3A%2F%2Fgemini.google.com%2Fapp",
                true
            )
        )
        assertTrue(
            GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp(
                "https://accounts.google.com/InteractiveLogin",
                true
            )
        )
        assertTrue(
            GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp(
                "https://myaccount.google.com/?pli=1",
                true
            )
        )
    }

    @Test
    fun testVoiceAudioRoute_valuesCoverSpeakerEarpieceBluetooth() {
        val routes = VoiceAudioRoute.entries.toList()
        assertEquals(listOf(VoiceAudioRoute.SPEAKER, VoiceAudioRoute.EARPIECE, VoiceAudioRoute.BLUETOOTH), routes)
    }

    @Test
    fun testToolExecResult_tracksMultiFilePatchedPaths() {
        val single = com.example.engine.ToolExecResult(
            success = true,
            summary = "Patched file",
            patchedFilePath = "src/index.html"
        )
        assertEquals("src/index.html", single.patchedFilePath)
        assertTrue(single.patchedFilePaths.isEmpty())

        val batch = com.example.engine.ToolExecResult(
            success = true,
            summary = "Committed 3 files",
            patchedFilePath = "src/ui/hud.js",
            patchedFilePaths = listOf("index.html", "src/game.js", "src/ui/hud.js")
        )
        val merged = (listOfNotNull(batch.patchedFilePath) + batch.patchedFilePaths).distinct()
        assertEquals(3, merged.size)
        assertTrue("index.html" in merged)
        assertTrue("src/game.js" in merged)
        assertTrue("src/ui/hud.js" in merged)
    }
}
