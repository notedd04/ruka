package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AnthropicAdapter
import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.ConversationContextCompactor
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelCapability
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import com.example.ai.OpenAiCompatibleAdapter
import com.example.ai.OpenRouterAdapter
import com.example.ai.ProviderErrorKind
import com.example.ai.ProviderId
import com.example.ai.ReasoningBlock
import com.example.ai.StructuredToolCall
import com.example.ai.ToolResultPart
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import com.example.gemini.protocol.FramedStreamParser
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.ParsedStreamItem
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProviderWireContractTest {

    private fun readRequestBody(request: Request): String {
        val body = request.body ?: return ""
        val buf = Buffer()
        body.writeTo(buf)
        return buf.readUtf8()
    }

    private fun mockHttpClient(
        handler: (callIndex: Int, request: Request, bodyText: String) -> Response
    ): OkHttpClient {
        var idx = 0
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val current = idx++
                handler(current, req, readRequestBody(req))
            })
            .build()
    }

    private fun sseResponse(request: Request, sseBody: String, code: Int = 200): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "ERR")
            .header("Content-Type", "text/event-stream")
            .body(sseBody.toResponseBody("text/event-stream".toMediaType()))
            .build()

    private fun jsonResponse(request: Request, jsonBody: String, code: Int, extraHeader: Pair<String, String>? = null): Response {
        val b = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("HTTP $code")
            .header("Content-Type", "application/json")
            .body(jsonBody.toResponseBody("application/json".toMediaType()))
        if (extraHeader != null) b.header(extraHeader.first, extraHeader.second)
        return b.build()
    }

    private val openAiToolsSchema = JSONArray().apply {
        put(JSONObject().apply {
            put("type", "function")
            put("function", JSONObject().apply {
                put("name", "read_file")
                put("description", "Read file")
                put("parameters", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().put("path", JSONObject().put("type", "string")))
                    put("required", JSONArray().put("path"))
                })
            })
        })
    }.toString()

    @Test
    fun `openrouter sends stream_options, preserves tool turns and reasoning_details, and never silently strips tools`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = EncryptedKeyVault(context)
        vault.saveVaultKey(SecretProviderKey.OPENROUTER, "or-test-key-123")

        val capturedBodies = mutableListOf<JSONObject>()
        val ssePayload = buildString {
            append("data: {\"choices\":[{\"delta\":{\"reasoning_details\":[{\"type\":\"reasoning.text\",\"text\":\"Inspecting\"}]},\"finish_reason\":null}]}\n\n")
            append("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_abc\",\"type\":\"function\",\"function\":{\"name\":\"read_file\",\"arguments\":\"{\\\"path\\\":\\\"src/\"}}]},\"finish_reason\":null}]}\n\n")
            append("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"app.js\\\"}\"}}]},\"finish_reason\":\"tool_calls\"}]}\n\n")
            append("data: {\"choices\":[],\"usage\":{\"prompt_tokens\":120,\"completion_tokens\":18,\"prompt_tokens_details\":{\"cached_tokens\":40}}}\n\n")
            append("data: [DONE]\n\n")
        }
        val client = mockHttpClient { _, req, body ->
            capturedBodies += JSONObject(body)
            sseResponse(req, ssePayload)
        }
        val adapter = OpenRouterAdapter(vault, client) { "or-test-key-123" }
        val model = CatalogModel(
            id = "qwen/qwen3-coder:free",
            providerId = ProviderId.OPENROUTER,
            displayName = "Qwen 3 Coder",
            description = "Coder",
            contextLength = 32_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            supportsTools = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING, ModelCapability.REASONING)
        )
        val req = NormalizedChatRequest(
            model = model,
            messages = listOf(
                ChatTurn("user", "Inspect app.js"),
                ChatTurn(
                    role = "assistant",
                    content = "",
                    toolCalls = listOf(StructuredToolCall(id = "call_prev", name = "list_files", argumentsJson = "{}")),
                    reasoningBlocks = listOf(ReasoningBlock(type = "reasoning.text", rawJson = """{"type":"reasoning.text","text":"First"}"""))
                ),
                ChatTurn(
                    role = "tool",
                    content = "Continue after listing files.",
                    toolResults = listOf(ToolResultPart(toolCallId = "call_prev", name = "list_files", content = "[\"src/app.js\"]"))
                )
            ),
            systemPrompt = "You are concise.",
            enableHighThinking = false,
            toolsSchemaJson = openAiToolsSchema
        )

        val events = adapter.streamChat(req).toList()
        val done = events.filterIsInstance<NormalizedStreamEvent.Completed>().firstOrNull()
        assertNotNull(done)
        assertTrue(capturedBodies.first().optJSONObject("stream_options")?.optBoolean("include_usage") == true)
        assertFalse("Causal turn with enableHighThinking=false must omit reasoning param", capturedBodies.first().has("reasoning"))

        val msgs = capturedBodies.first().getJSONArray("messages")
        val roles = (0 until msgs.length()).map { msgs.getJSONObject(it).getString("role") }
        assertTrue("Expected tool role serialized natively: $roles", "tool" in roles)
        assertTrue("Expected assistant reasoning_details replayed", (0 until msgs.length()).any {
            msgs.getJSONObject(it).optJSONArray("reasoning_details") != null
        })
        assertEquals(1, done!!.toolCalls.size)
        assertEquals("call_abc", done.toolCalls.first().id)
        assertEquals("read_file", done.toolCalls.first().name)
        assertEquals("{\"path\":\"src/app.js\"}", done.toolCalls.first().argumentsJson)
        assertEquals(120, done.promptTokens)
        assertEquals(40, done.cachedTokens)
        assertEquals(18, done.outputTokens)
        assertEquals("tool_calls", done.stopReason)

        // Verify 400 rejecting tools returns BAD_REQUEST without silently stripping tools
        var callCount = 0
        val rejectClient = mockHttpClient { _, r, _ ->
            callCount++
            jsonResponse(r, """{"error":{"message":"Provider does not support tools parameter"}}""", 400)
        }
        val errEvents = OpenRouterAdapter(vault, rejectClient) { "or-test-key-123" }.streamChat(req).toList()
        val err = errEvents.filterIsInstance<NormalizedStreamEvent.Error>().firstOrNull()
        assertNotNull(err)
        assertEquals(1, callCount)
        assertEquals(ProviderErrorKind.BAD_REQUEST, err!!.errorKind)
    }

    @Test
    fun `anthropic adapter accumulates blocks by index, preserves thinking signature and tool_result, and retries 429`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = EncryptedKeyVault(context)
        vault.saveVaultKey(SecretProviderKey.ANTHROPIC, "sk-ant-test-123")

        val sentPayloads = mutableListOf<JSONObject>()
        val anthropicSse = buildString {
            append("event: message_start\ndata: {\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":210,\"cache_read_input_tokens\":80}}}\n\n")
            append("event: content_block_start\ndata: {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"thinking\",\"thinking\":\"\"}}\n\n")
            append("event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"Checking invariants\"}}\n\n")
            append("event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"signature_delta\",\"signature\":\"sig_xyz_999\"}}\n\n")
            append("event: content_block_stop\ndata: {\"type\":\"content_block_stop\",\"index\":0}\n\n")
            append("event: content_block_start\ndata: {\"type\":\"content_block_start\",\"index\":1,\"content_block\":{\"type\":\"tool_use\",\"id\":\"toolu_1\",\"name\":\"read_file\",\"input\":{}}}\n\n")
            append("event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":1,\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{\\\"path\\\":\\\"README.md\\\"}\"}}\n\n")
            append("event: content_block_stop\ndata: {\"type\":\"content_block_stop\",\"index\":1}\n\n")
            append("event: message_delta\ndata: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"tool_use\"},\"usage\":{\"output_tokens\":45}}\n\n")
            append("event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n")
        }
        val client = mockHttpClient { callIdx, req, body ->
            sentPayloads += JSONObject(body)
            if (callIdx == 0) {
                jsonResponse(req, """{"error":{"message":"Rate limited"}}""", 429, "Retry-After" to "0")
            } else {
                sseResponse(req, anthropicSse)
            }
        }
        val adapter = AnthropicAdapter(vault, client) { "sk-ant-test-123" }
        val model = CatalogModel(
            id = "claude-sonnet-4-20250514",
            providerId = ProviderId.ANTHROPIC,
            displayName = "Claude Sonnet 4",
            description = "Claude",
            contextLength = 200_000,
            promptPricePerMillion = 3.0,
            completionPricePerMillion = 15.0,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING, ModelCapability.REASONING)
        )
        val events = adapter.streamChat(
            NormalizedChatRequest(
                model = model,
                messages = listOf(
                    ChatTurn("user", "Fix build"),
                    ChatTurn(
                        role = "assistant",
                        content = "",
                        toolCalls = listOf(StructuredToolCall(id = "toolu_0", name = "list_files", argumentsJson = "{}")),
                        reasoningBlocks = listOf(ReasoningBlock(type = "thinking", text = "Prior thought", signature = "sig_prior_001"))
                    ),
                    ChatTurn(
                        role = "tool",
                        content = "Now read README.md",
                        toolResults = listOf(ToolResultPart(toolCallId = "toolu_0", name = "list_files", content = "Missing", isError = true))
                    )
                ),
                systemPrompt = "S".repeat(1200),
                enableHighThinking = true,
                temperature = 0.5f,
                toolsSchemaJson = openAiToolsSchema
            )
        ).toList()

        assertEquals("Expected 1 transient 429 retry then success", 2, sentPayloads.size)
        val wirePayload = sentPayloads.last()
        assertFalse("Extended thinking must omit temperature", wirePayload.has("temperature"))
        val thinkingObj = wirePayload.getJSONObject("thinking")
        assertTrue(wirePayload.getInt("max_tokens") > thinkingObj.getInt("budget_tokens"))
        val msgs = wirePayload.getJSONArray("messages")
        val asstContent = msgs.getJSONObject(1).getJSONArray("content")
        assertEquals("thinking", asstContent.getJSONObject(0).getString("type"))
        assertEquals("sig_prior_001", asstContent.getJSONObject(0).getString("signature"))
        val userToolResultTurn = msgs.getJSONObject(2)
        assertEquals("user", userToolResultTurn.getString("role"))
        assertEquals("tool_result", userToolResultTurn.getJSONArray("content").getJSONObject(0).getString("type"))
        assertTrue(userToolResultTurn.getJSONArray("content").getJSONObject(0).getBoolean("is_error"))

        val done = events.filterIsInstance<NormalizedStreamEvent.Completed>().firstOrNull()
        assertNotNull(done)
        assertEquals("tool_use", done!!.stopReason)
        assertEquals("toolu_1", done.toolCalls.first().id)
        assertEquals("sig_xyz_999", done.reasoningBlocks.first().signature)
    }

    @Test
    fun `gemini rest adapter replays thoughtSignature and combines search with functionDeclarations`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = EncryptedKeyVault(context)
        vault.saveVaultKey(SecretProviderKey.GEMINI, "AIzaSyTestKeyForUnitWireContract")

        val sentPayloads = mutableListOf<JSONObject>()
        val geminiSse = buildString {
            append("data: {\"candidates\":[{\"content\":{\"parts\":[{\"functionCall\":{\"name\":\"read_file\",\"id\":\"fc_1\",\"args\":{\"path\":\"a.kt\"}},\"thoughtSignature\":\"tsig_gemini_99\"}]},\"finishReason\":\"STOP\"}],\"usageMetadata\":{\"promptTokenCount\":90,\"cachedContentTokenCount\":10,\"candidatesTokenCount\":22}}\n\n")
        }
        val client = mockHttpClient { _, req, body ->
            sentPayloads += JSONObject(body)
            sseResponse(req, geminiSse)
        }
        val adapter = GeminiFirebaseAdapter(vault, client) { "AIzaSyTestKeyForUnitWireContract" }
        val model = CatalogModel(
            id = "gemini-2.5-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 2.5 Flash",
            description = "Gemini",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING, ModelCapability.SEARCH_GROUNDING)
        )
        val events = adapter.streamChat(
            NormalizedChatRequest(
                model = model,
                messages = listOf(
                    ChatTurn("user", "Inspect a.kt and check docs"),
                    ChatTurn(
                        role = "assistant",
                        content = "",
                        toolCalls = listOf(StructuredToolCall(id = "fc_0", name = "list_files", argumentsJson = "{}", thoughtSignature = "tsig_prev_123"))
                    ),
                    ChatTurn(
                        role = "tool",
                        content = "Proceed",
                        toolResults = listOf(ToolResultPart(toolCallId = "fc_0", name = "list_files", content = "a.kt"))
                    )
                ),
                enableSearchGrounding = true,
                enableHighThinking = true,
                toolsSchemaJson = openAiToolsSchema
            )
        ).toList()

        val payload = sentPayloads.single()
        val toolsArr = payload.getJSONArray("tools")
        assertTrue("Expected BOTH functionDeclarations and googleSearch in tools", toolsArr.length() == 2)
        val modelPart = payload.getJSONArray("contents").getJSONObject(1).getJSONArray("parts").getJSONObject(0)
        assertEquals("tsig_prev_123", modelPart.getString("thoughtSignature"))

        val done = events.filterIsInstance<NormalizedStreamEvent.Completed>().single()
        assertEquals("STOP", done.stopReason)
        assertEquals("fc_1", done.toolCalls.single().id)
        assertEquals("tsig_gemini_99", done.toolCalls.single().thoughtSignature)
    }

    @Test
    fun `framed stream parser rejects truncated trailing frame and compactor handles recent eviction without subList crash`() {
        val parser = FramedStreamParser()
        val normalEvents = parser.feedChunk(")]}'\n\n[[\"wrb.fr\",null,\"[null,[\\\"c_1\\\",\\\"r_1\\\"]]\"]]\n[{\"unterminated")
        assertTrue(normalEvents.none { it is ParsedStreamItem.ProtocolError })
        val eofError = parser.finish().filterIsInstance<ParsedStreamItem.ProtocolError>().firstOrNull()
        assertNotNull("Truncated frameAccumulator at EOF must emit Error", eofError)
        assertEquals(GeminiErrorCode.PROTOCOL_CHANGED, eofError!!.code)

        val bigModel = CatalogModel(
            id = "openrouter/free",
            providerId = ProviderId.OPENROUTER,
            displayName = "Small Context",
            description = "Small",
            contextLength = 8_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT)
        )
        val longTurns = (1..10).map { i ->
            ChatTurn(if (i % 2 == 1) "user" else "assistant", "Turn $i " + "x".repeat(2500))
        }
        val compacted = ConversationContextCompactor.compactForRequest(
            messages = longTurns,
            systemPrompt = "System",
            model = bigModel,
            maxRecentTurns = 6
        )
        assertTrue(compacted.turns.isNotEmpty())
        assertTrue(compacted.summarizedTurnCount >= 4)

        val oaClient = mockHttpClient { _, req, _ ->
            sseResponse(req, "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"length\"}]}\n\ndata: [DONE]\n\n")
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = EncryptedKeyVault(context).apply { saveVaultKey(SecretProviderKey.GROQ, "gsk_test_123") }
        val oaAdapter = OpenAiCompatibleAdapter(
            providerId = ProviderId.GROQ,
            baseUrl = "https://mock.local/v1",
            secretKey = SecretProviderKey.GROQ,
            keyVault = vault,
            seedModels = emptyList(),
            customBearerOverride = { "gsk_test_123" },
            client = oaClient
        )
        val err = runBlocking {
            oaAdapter.streamChat(
                NormalizedChatRequest(
                    model = bigModel.copy(providerId = ProviderId.GROQ, id = "llama-3.1-8b-instant"),
                    messages = listOf(ChatTurn("user", "Hi"))
                )
            ).toList().filterIsInstance<NormalizedStreamEvent.Error>().firstOrNull()
        }
        assertNotNull(err)
        assertEquals(ProviderErrorKind.CONTEXT_OVERFLOW, err!!.errorKind)
    }
}
