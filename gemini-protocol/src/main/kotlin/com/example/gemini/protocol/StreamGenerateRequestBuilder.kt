package com.example.gemini.protocol

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import java.net.URLEncoder

data class BuiltStreamRequest(
    val url: String,
    val headers: Map<String, String>,
    val formFields: Map<String, String>,
    val encodedBody: String
)

/**
 * Constructs StreamGenerate and batchexecute POST requests preserving 1:1 [cid, rid, rcid]
 * conversation metadata, attachments, branching rid for edit/regenerate, and model header specs.
 */
object StreamGenerateRequestBuilder {
    private val json = Json { encodeDefaults = false }

    fun buildGenerate(
        req: SendRequest,
        tokens: BootstrapTokens,
        modelRegistry: ModelRegistryStore,
        reqIdCounter: Int = 100_000
    ): BuiltStreamRequest {
        val query = buildString {
            append(GeminiProtocolConstants.ENDPOINT_STREAM_GENERATE)
            append("?bl=").append(urlEncode(tokens.buildLabel))
            if (tokens.sessionId.isNotBlank()) {
                append("&f.sid=").append(urlEncode(tokens.sessionId))
            }
            append("&hl=en&_reqid=").append(reqIdCounter)
            append("&rt=c")
        }

        val effectivePrompt = buildString {
            if (!req.systemSeedOnNewChat.isNullOrBlank()) {
                append(req.systemSeedOnNewChat.trim()).append("\n\n")
            }
            if (!req.compactTaskContext.isNullOrBlank()) {
                append(req.compactTaskContext.trim()).append("\n\n")
            }
            append(req.prompt)
        }

        // Attachment array matching Gemini-API: [[[remoteId, 1], fileName], ...] or null
        val fileRefsElement = if (req.attachments.any { it.remoteResourceId.isNotBlank() }) {
            buildJsonArray {
                req.attachments.filter { it.remoteResourceId.isNotBlank() }.forEach { att ->
                    add(
                        buildJsonArray {
                            add(buildJsonArray {
                                add(JsonPrimitive(att.remoteResourceId))
                                add(JsonPrimitive(1))
                            })
                            add(JsonPrimitive(att.fileName))
                        }
                    )
                }
            }
        } else {
            JsonNull
        }

        val messagePayload = buildJsonArray {
            add(JsonPrimitive(effectivePrompt))
            add(JsonPrimitive(0))
            add(JsonNull)
            add(fileRefsElement)
        }

        val handle = req.conversation
        val cid = handle?.conversationId.orEmpty()
        val rid = req.branchFromResponseId?.takeIf { it.isNotBlank() }
            ?: handle?.responseId.orEmpty()
        val rcid = if (req.isRegenerate) "" else handle?.choiceId.orEmpty()

        val metadataPayload = if (cid.isNotBlank()) {
            buildJsonArray {
                add(JsonPrimitive(cid))
                add(JsonPrimitive(rid))
                add(JsonPrimitive(rcid))
            }
        } else {
            buildJsonArray {
                add(JsonNull)
                add(JsonNull)
                add(JsonNull)
            }
        }

        val innerPayload = buildJsonArray {
            add(messagePayload)
            add(JsonNull)
            add(metadataPayload)
        }
        val innerString = json.encodeToString(JsonArray.serializer(), innerPayload)
        val fReqArray = buildJsonArray {
            add(JsonNull)
            add(JsonPrimitive(innerString))
        }
        val fReq = json.encodeToString(JsonArray.serializer(), fReqArray)

        val headers = LinkedHashMap<String, String>()
        headers.putAll(GeminiProtocolConstants.baseBrowserHeaders())
        headers["Content-Type"] = "application/x-www-form-urlencoded;charset=utf-8"
        val modelHeader = modelRegistry.headerForModel(req.modelId)
        if (!modelHeader.isNullOrBlank()) {
            headers[GeminiProtocolConstants.MODEL_HEADER_NAME] = modelHeader
        }

        val formFields = linkedMapOf(
            "f.req" to fReq,
            "at" to tokens.snlm0e
        )
        val body = "f.req=${urlEncode(fReq)}&at=${urlEncode(tokens.snlm0e)}"

        return BuiltStreamRequest(
            url = query,
            headers = headers,
            formFields = formFields,
            encodedBody = body
        )
    }

    fun buildBatchExecute(
        rpcId: String,
        payloadJson: String,
        tokens: BootstrapTokens,
        reqIdCounter: Int = 100_000
    ): BuiltStreamRequest {
        val query = buildString {
            append(GeminiProtocolConstants.ENDPOINT_BATCH_EXECUTE)
            append("?rpcids=").append(urlEncode(rpcId))
            append("&bl=").append(urlEncode(tokens.buildLabel))
            if (tokens.sessionId.isNotBlank()) {
                append("&f.sid=").append(urlEncode(tokens.sessionId))
            }
            append("&hl=en&_reqid=").append(reqIdCounter)
            append("&rt=c")
        }

        val envelope = buildJsonArray {
            add(buildJsonArray {
                add(buildJsonArray {
                    add(JsonPrimitive(rpcId))
                    add(JsonPrimitive(payloadJson))
                    add(JsonNull)
                    add(JsonPrimitive("generic"))
                })
            })
        }
        val fReq = json.encodeToString(JsonArray.serializer(), envelope)
        val headers = LinkedHashMap<String, String>().apply {
            putAll(GeminiProtocolConstants.baseBrowserHeaders())
            put("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
        }
        val formFields = linkedMapOf(
            "f.req" to fReq,
            "at" to tokens.snlm0e
        )
        val body = "f.req=${urlEncode(fReq)}&at=${urlEncode(tokens.snlm0e)}"
        return BuiltStreamRequest(query, headers, formFields, body)
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
