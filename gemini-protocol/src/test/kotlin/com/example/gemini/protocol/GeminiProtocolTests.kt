package com.example.gemini.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiProtocolTests {

    @Test
    fun bootstrapParser_extractsTokensAndDiscoveredModels() {
        val html = """
            <!doctype html><html><script>
            window.WIZ_global_data = {"SNlM0e":"AJv1234567890_secret_token","cfb2h":"boq_assistant-bard-web-server_20250601.02_p0","FdrFJe":"-9876543210"};
            </script><body><div>Gemini 4</div><div>Gemini 2.5 Pro</div></body></html>
        """.trimIndent()

        val result = BootstrapParser.parse(html, GeminiProtocolConstants.ENDPOINT_APP, nowMillis = 1000L)
        assertTrue(result is BootstrapParseResult.Success)
        val ok = result as BootstrapParseResult.Success
        assertEquals("AJv1234567890_secret_token", ok.tokens.snlm0e)
        assertEquals("boq_assistant-bard-web-server_20250601.02_p0", ok.tokens.buildLabel)
        assertEquals("-9876543210", ok.tokens.sessionId)
        assertTrue(ok.discoveredModels.any { it.id == "gemini-4-hydrogen" })
    }

    @Test
    fun bootstrapParser_detectsSignedOutAndConsentPages() {
        val loginRes = BootstrapParser.parse(
            html = "<html><title>Sign in - Google Accounts</title></html>",
            finalUrl = "https://accounts.google.com/v3/signin/identifier"
        )
        assertEquals(GeminiErrorCode.AUTH_EXPIRED, (loginRes as BootstrapParseResult.Failure).code)

        val consentRes = BootstrapParser.parse(
            html = "<html><body>Before you continue to Google</body></html>",
            finalUrl = "https://consent.google.com/m?continue=https://gemini.google.com"
        )
        assertEquals(GeminiErrorCode.CONSENT_OR_REGION, (consentRes as BootstrapParseResult.Failure).code)
    }

    @Test
    fun requestBuilder_preservesConversationTupleAndRegenerate() {
        val registry = ModelRegistryStore()
        val tokens = BootstrapTokens("snlm_tok", "bl_1", "fsid_1", 100L)
        val req = SendRequest(
            requestId = "r1",
            prompt = "Add enemies",
            conversation = ConversationHandle("c_123", "r_456", "rc_789"),
            modelId = "gemini-4-hydrogen",
            isRegenerate = false
        )
        val built = StreamGenerateRequestBuilder.buildGenerate(req, tokens, registry, reqIdCounter = 100001)
        assertTrue(built.url.contains("bl=bl_1"))
        assertTrue(built.url.contains("f.sid=fsid_1"))
        assertTrue(built.formFields["f.req"]?.contains("c_123") == true)
        assertTrue(built.formFields["f.req"]?.contains("r_456") == true)
        assertTrue(built.formFields["f.req"]?.contains("rc_789") == true)
        assertNotNull(built.headers[GeminiProtocolConstants.MODEL_HEADER_NAME])

        val regen = StreamGenerateRequestBuilder.buildGenerate(req.copy(isRegenerate = true), tokens, registry)
        assertTrue(regen.formFields["f.req"]?.contains("r_456") == true)
        assertFalse(regen.formFields["f.req"]?.contains("rc_789") == true)
    }

    @Test
    fun framedStreamParser_handlesChunkedCumulativeFramesMediaAndThought() {
        val parser = FramedStreamParser()
        val frame1Inner = """[null,["c_chat1","r_resp1"],null,null,[["rc_01",["Hello "],null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,[["Planning step 1"]]]]]"""
        val frame2Inner = """[null,["c_chat1","r_resp1"],null,null,[["rc_01",["Hello world!"],null,null,null,null,null,null,null,null,null,null,[null,null,null,null,null,null,null,[["https://lh3.googleusercontent.com/gg-dl/sample_img.png"]]],null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,[["Planning step 1 complete"]]]]]"""

        val wire1 = ")]}'\n120\n" + wrapWrb(frame1Inner) + "\n"
        val wire2 = "140\n" + wrapWrb(frame2Inner) + "\n"

        // Split deliberately across arbitrary byte boundaries
        val splitPoint = wire1.length / 2
        val itemsA = parser.feedChunk(wire1.substring(0, splitPoint))
        val itemsB = parser.feedChunk(wire1.substring(splitPoint))
        val itemsC = parser.feedChunk(wire2)
        val itemsEnd = parser.finish()

        val combinedText = (itemsA + itemsB + itemsC + itemsEnd)
            .filterIsInstance<ParsedStreamItem.TextUpdate>()
            .joinToString("") { it.delta }

        assertEquals("Hello world!", combinedText)
        assertEquals("Hello world!", parser.currentText())
        assertEquals("Planning step 1 complete", parser.currentThought())
        assertEquals("c_chat1", parser.currentHandle().conversationId)
        assertEquals("r_resp1", parser.currentHandle().responseId)
        assertEquals("rc_01", parser.currentHandle().choiceId)
        assertEquals(1, parser.currentMedia().size)
        assertEquals(GeminiMediaKind.IMAGE, parser.currentMedia().first().kind)
    }

    @Test
    fun framedStreamParser_classifiesRateLimitAndHttpErrors() {
        val parser = FramedStreamParser()
        val rateLimitWire = ")]}'\n[[\"wrb.fr\",null,null,null,null,[1037]]]\n"
        val items = parser.feedChunk(rateLimitWire) + parser.finish()
        val err = items.filterIsInstance<ParsedStreamItem.ProtocolError>().firstOrNull()
        assertNotNull(err)
        assertEquals(GeminiErrorCode.RATE_LIMITED, err?.code)

        val http429 = FramedStreamParser.classifyHttpFailure(429, "limit", retryAfterHeader = "300")
        assertEquals(GeminiErrorCode.RATE_LIMITED, http429.code)
        assertEquals(300, http429.retryAfterSeconds)

        val http503 = FramedStreamParser.classifyHttpFailure(503, "busy")
        assertEquals(GeminiErrorCode.BUSY, http503.code)
    }

    @Test
    fun redactor_removesAllCookiesTokensAndSecrets() {
        val dirty = "Cookie: __Secure-1PSID=SECRET_PSID_VAL; __Secure-1PSIDTS=SECRET_TS_VAL\n" +
            "{\"SNlM0e\":\"AJv99999_TOK\",\"f.sid\":\"123456789\"}\n" +
            "at=AJv99999_FORM&f.req=1\n" +
            "Authorization: Bearer ya29.supersecret"
        val clean = ProtocolRedactor.redact(dirty)
        assertFalse(clean.contains("SECRET_PSID_VAL"))
        assertFalse(clean.contains("SECRET_TS_VAL"))
        assertFalse(clean.contains("AJv99999_TOK"))
        assertFalse(clean.contains("AJv99999_FORM"))
        assertFalse(clean.contains("ya29.supersecret"))
        assertTrue(clean.contains("[REDACTED]"))
    }

    @Test
    fun usageParser_extractsRealFiguresAndReturnsNullWhenAbsent() {
        val body = "Current usage: 11% used · Resets at 1:42 AM · Weekly usage: 1% · Resets Dec 24"
        val snap = UsagePageParser.parseUsageHtmlOrJson(body, nowMillis = 5000L)
        assertNotNull(snap)
        assertEquals(11, snap?.currentPercent)
        assertEquals("1:42 AM", snap?.currentResetAt)
        assertEquals(1, snap?.weeklyPercent)
        assertEquals("Dec 24", snap?.weeklyResetAt)
        assertFalse(snap?.isEstimated ?: true)

        assertNull(UsagePageParser.parseUsageHtmlOrJson("<html>no usage metrics here</html>"))
    }

    @Test
    fun usageParser_ignoresCssAndHtmlNoise_extractsStructuredUsage() {
        val cssNoiseHtml = """
            <html><head><style>.bar{width:100%;height:100%;} .pill{opacity:99%;}</style></head>
            <body><div style="width:100%">Welcome to Gemini</div></body></html>
        """.trimIndent()
        assertNull(UsagePageParser.parseUsageHtmlOrJson(cssNoiseHtml))

        val validHtml = """
            <html><head><style>.bar{width:100%}</style></head>
            <body><div>Current usage: 27% used</div><div>Resets in 2 hr</div><div>Weekly usage: 8% used · Resets Dec 24</div></body></html>
        """.trimIndent()
        val snap = UsagePageParser.parseUsageHtmlOrJson(validHtml, nowMillis = 10_000L)
        assertNotNull(snap)
        assertEquals(27, snap?.currentPercent)
        assertEquals(8, snap?.weeklyPercent)
        assertEquals("2 hr", snap?.currentResetAt)
        assertNotNull(snap?.currentResetAtMillis)
    }

    @Test
    fun framedStreamParser_extractsGgImagesAndLyriaMusicWithTitle() {
        val parser = FramedStreamParser()
        val frameInner = """[null,["c_m1","r_m1"],null,null,[["rc_01",["Here is your track."],null,null,null,null,null,null,null,null,null,null,[null,[[["https://lh3.googleusercontent.com/gg/cover_art_item","Sunrise Synthwave"]]]],[["https://example.google.com/lyria/music_track_1.mp3","Midnight Drive"]]]]]"""
        val items = parser.feedChunk(")]}'\n" + wrapWrb(frameInner) + "\n") + parser.finish()
        val media = items.filterIsInstance<ParsedStreamItem.MediaFound>().map { it.item }
        assertTrue(media.any { it.kind == GeminiMediaKind.IMAGE && it.url.contains("/gg/cover_art_item") })
        val music = media.firstOrNull { it.kind == GeminiMediaKind.MUSIC }
        assertNotNull(music)
        assertEquals("Midnight Drive", music?.title)
    }

    @Test
    fun modelRegistryStore_preservesAlwaysAvailableAndLimitedFlagsOnMerge() {
        val registry = ModelRegistryStore()
        val discovered = listOf(
            ModelInfo(id = "gemini-4-hydrogen", displayName = "Gemini 4"),
            ModelInfo(id = "gemini-3.0-pro", displayName = "Gemini 3.0 Pro")
        )
        registry.mergeDiscovered(discovered)
        assertTrue(registry.find("gemini-4-hydrogen")?.isAlwaysAvailable == true)
        assertFalse(registry.find("gemini-4-hydrogen")?.isLimitedTier == true)
        assertTrue(registry.find("gemini-3.0-pro")?.isLimitedTier == true)
        assertFalse(registry.find("gemini-4-hydrogen")?.headerSpecJson == registry.find("gemini-3.0-pro")?.headerSpecJson)
    }

    @Test
    fun textSanitizer_stripsInternalPlaceholdersCitationsAndUnwrapsRedirects() {
        val raw = "Here is an image ![gen](http://googleusercontent.com/image_generation_content/0) " +
            "and link https://www.google.com/url?q=https%3A%2F%2Fkotlinlang.org%2Fdocs&sa=D [cite: 1, 2]\n" +
            "http://googleusercontent.com/immersive_entry_chip/abc123\n" +
            "  - Indented bullet preserved"
        val clean = GeminiTextSanitizer.sanitizeFinalText(raw)
        assertFalse(clean.contains("googleusercontent.com"))
        assertFalse(clean.contains("[cite:"))
        assertFalse(clean.contains("google.com/url?"))
        assertTrue(clean.contains("https://kotlinlang.org/docs"))
        assertTrue(clean.contains("  - Indented bullet preserved"))

        val partial = "Building now http://googleuser"
        assertEquals("Building now", GeminiTextSanitizer.sanitizeStreamingText(partial))
        assertEquals("Real text https://example.com", GeminiTextSanitizer.sanitizeStreamingText("Real text https://example.com"))
    }

    @Test
    fun deltaDiffer_handlesNonMonotonicRewriteWithoutSplicing() {
        val differ = DeltaDiffer()
        assertEquals("Draft with http://googleusercontent.com/x", differ.pushText("Draft with http://googleusercontent.com/x"))
        // Non-monotonic rewrite removes placeholder mid-sentence: delta must be empty while snapshot updates cleanly
        assertEquals("", differ.pushText("Draft with clean answer"))
        assertEquals("Draft with clean answer", differ.currentText())
    }

    @Test
    fun framedStreamParser_ignoresInternalPlaceholderUrlsAndBenignNullTrailers() {
        val parser = FramedStreamParser()
        val inner = """[null,["c_p1","r_p1"],null,null,[["rc_01",["Check this http://googleusercontent.com/image_generation_content/0 done [cite: 1]."],null,null,null,null,null,null,null,null,null,null,[["https://www.google.com/search?q=audio_test"]],null]]]"""
        val benignTrailer = """[["wrb.fr",null,null,null,null,null]]"""
        val wire = ")]}'\n" + wrapWrb(inner) + "\n" + benignTrailer + "\n"
        val items = parser.feedChunk(wire) + parser.finish()
        assertTrue(items.none { it is ParsedStreamItem.ProtocolError })
        assertTrue(parser.currentMedia().isEmpty())
        assertEquals("Check this done.", parser.currentText())
    }

    @Test
    fun textSanitizer_stripsGoogleSearchVertexGstaticAndStreamingPartialLinksPreservingLocalProxy() {
        val noisy = """
            Check [Google Search](https://www.google.com/search?q=android+compose) and [Android Docs](https://www.google.com/url?q=https%3A%2F%2Fdeveloper.android.com%2Fcompose&sa=D).
            Also strip https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQE123 and https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcAbc
            Play local track: [Ocean Breeze](http://127.0.0.1:4123/stream/track_1.mp3)
        """.trimIndent()
        val finalClean = GeminiTextSanitizer.sanitizeFinalText(noisy)
        assertFalse(finalClean.contains("google.com/search"))
        assertFalse(finalClean.contains("vertexaisearch.cloud.google.com"))
        assertFalse(finalClean.contains("gstatic.com"))
        assertFalse(finalClean.contains("google.com/url?"))
        assertTrue(finalClean.contains("https://developer.android.com/compose"))
        assertTrue(finalClean.contains("http://127.0.0.1:4123/stream/track_1.mp3"))

        val midStream = "Reviewing docs [Search Result](https://www.google.com/se"
        val streamSafe = GeminiTextSanitizer.sanitizeStreamingText(midStream)
        assertEquals("Reviewing docs", streamSafe)
    }

    @Test
    fun usageParserAndModelRegistry_handleModernFormatsAndDeepResearch() {
        val snap = UsagePageParser.parseUsageHtmlOrJson(
            "You've used 42% of your allowance · Resets tomorrow at 9:00 AM",
            nowMillis = 20_000L
        )
        assertNotNull(snap)
        assertEquals(42, snap?.currentPercent)
        assertTrue(snap?.currentResetAt?.contains("9:00 AM") == true)

        val jsonSnap = UsagePageParser.parseUsageHtmlOrJson("""{"usagePercent":64,"resetAt":"in 2 hr 15 min"}""", nowMillis = 20_000L)
        assertNotNull(jsonSnap)
        assertEquals(64, jsonSnap?.currentPercent)

        val registry = ModelRegistryStore()
        val deep = registry.find("gemini-deep-research")
        assertNotNull(deep)
        assertTrue(deep?.isLimitedTier == true)
    }

    @Test
    fun framedStreamParser_extractsJsonObjectRdGgMediaAndMarkdownUrlsBeforeSanitization() {
        val parser = FramedStreamParser()
        val frameInner = """[null,["c_obj1","r_obj1"],null,null,[["rc_01",["Here is your creation ![Sunset](https://lh3.googleusercontent.com/rd-gg-dl/poster_123.png) ready."],null,null,null,null,null,null,null,null,null,null,[null,{"url":"https://lh3.googleusercontent.com/rd-gg-dl/audio_track.mp3","title":"Neon Dawn","mimeType":"audio/mpeg"}]]]]"""
        val wire = ")]}'\n" + wrapWrb(frameInner) + "\n"
        val items = parser.feedChunk(wire) + parser.finish()
        val media = (items.filterIsInstance<ParsedStreamItem.MediaFound>().map { it.item } + parser.currentMedia())
            .distinctBy { it.url }

        assertTrue(
            "Expected rd-gg-dl image URL from cumulative text before sanitization, got $media",
            media.any { it.url.contains("/rd-gg-dl/poster_123.png") && it.kind == GeminiMediaKind.IMAGE }
        )
        assertTrue(
            "Expected JsonObject rd-gg-dl audio media item, got $media",
            media.any { it.url.contains("/rd-gg-dl/audio_track.mp3") && it.title == "Neon Dawn" }
        )
        assertFalse(
            "Sanitized display text must strip rd-gg-dl image placeholder",
            parser.currentText().contains("rd-gg-dl/poster_123.png")
        )
    }

    @Test
    fun usagePageParser_chatHistoryPreservesRemoteMediaItems() {
        val historyBatchInner = """[[[["c_hist1","r_h1"],null,[["Make me a poster"]],[[["rc_h1",["Generated your poster."],null,null,null,null,null,null,null,null,null,null,[null,[[["https://lh3.googleusercontent.com/gg/poster_hist.png","Space Poster"]]]]]]]]]]"""
        val wire = ")]}'\n" + "[[\"wrb.fr\",\"hNvQHb\",\"" + historyBatchInner.replace("\\", "\\\\").replace("\"", "\\\"") + "\"]]\n"
        val turns = UsagePageParser.parseChatHistoryBatchResponse(wire)
        assertTrue(turns.any { it.isUser && it.text.contains("Make me a poster") })
        val assistantTurn = turns.firstOrNull { !it.isUser }
        assertNotNull(assistantTurn)
        assertTrue(assistantTurn!!.text.contains("Generated your poster."))
        assertEquals(1, assistantTurn.mediaItems.size)
        assertTrue(assistantTurn.mediaItems.first().url.contains("/gg/poster_hist.png"))
    }

    private fun wrapWrb(innerJson: String): String {
        val escaped = innerJson.replace("\\", "\\\\").replace("\"", "\\\"")
        return "[[\"wrb.fr\",null,\"$escaped\"]]"
    }
}
