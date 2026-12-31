package com.example.engine

import android.content.Context
import com.example.ai.CatalogModel
import com.example.ai.PastedArtifactDescriptor
import com.example.ai.ProviderCatalogCache
import com.example.ai.ProviderId
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Self-contained turn execution payload serialized atomically to disk so the UI process
 * hands work off to [AiWorkerProcessService] in `:workstation_engine` with zero Binder size limits.
 */
data class AiWorkerTurnRequest(
    val taskId: String,
    val conversationId: String,
    val projectId: String,
    val workspaceId: String,
    val userTextSummary: String,
    val model: CatalogModel,
    val attachmentMessageId: String = "",
    val workspaceSystemPrompt: String = "",
    val knowledgeContextSummary: String = "",
    val customInstructions: String = "",
    val includeWorkspaceKnowledge: Boolean = true,
    val routingNote: String? = null,
    val searchGroundingEnabled: Boolean = false,
    val highThinkingEnabled: Boolean = false,
    val allowAutoFallback: Boolean = true,
    val steeringModeName: String = TurnSteeringMode.AUTO.name,
    val rebuildFailureSummary: String = "",
    val pastedArtifacts: List<PastedArtifactDescriptor> = emptyList(),
    val isApprovedPlanOverride: Boolean = false,
    val approvedStepOverridePrompt: String? = null,
    val deferMessageSaveForSequencer: Boolean = false
) {
    fun toJson(): String {
        return JSONObject().apply {
            put("taskId", taskId)
            put("conversationId", conversationId)
            put("projectId", projectId)
            put("workspaceId", workspaceId)
            put("userTextSummary", userTextSummary)
            put("model", ProviderCatalogCache.modelToJson(model))
            put("attachmentMessageId", attachmentMessageId)
            put("workspaceSystemPrompt", workspaceSystemPrompt)
            put("knowledgeContextSummary", knowledgeContextSummary)
            put("customInstructions", customInstructions)
            put("includeWorkspaceKnowledge", includeWorkspaceKnowledge)
            if (routingNote != null) put("routingNote", routingNote)
            put("searchGroundingEnabled", searchGroundingEnabled)
            put("highThinkingEnabled", highThinkingEnabled)
            put("allowAutoFallback", allowAutoFallback)
            put("steeringModeName", steeringModeName)
            put("rebuildFailureSummary", rebuildFailureSummary)
            put("isApprovedPlanOverride", isApprovedPlanOverride)
            if (approvedStepOverridePrompt != null) put("approvedStepOverridePrompt", approvedStepOverridePrompt)
            put("deferMessageSaveForSequencer", deferMessageSaveForSequencer)
            put("pastedArtifacts", JSONArray().apply {
                pastedArtifacts.forEach { pa ->
                    put(JSONObject().apply {
                        put("artifactId", pa.artifactId)
                        put("label", pa.label)
                        put("language", pa.language)
                        put("lineCount", pa.lineCount)
                        put("previewExcerpt", pa.previewExcerpt)
                    })
                }
            })
        }.toString()
    }

    companion object {
        private const val REQUEST_DIR = "aio_worker_requests"

        fun requestFile(context: Context, taskId: String): File {
            val safeId = taskId.replace(Regex("[^A-Za-z0-9_-]"), "_")
            return File(File(context.applicationContext.filesDir, REQUEST_DIR), "$safeId.json")
        }

        fun writeDisk(context: Context, request: AiWorkerTurnRequest) {
            AtomicDiskWriter.writeTextAtomically(requestFile(context, request.taskId), request.toJson())
        }

        fun readDisk(context: Context, taskId: String): AiWorkerTurnRequest? {
            val f = requestFile(context, taskId)
            if (!f.exists()) return null
            return runCatching { fromJson(f.readText(Charsets.UTF_8)) }.getOrNull()
        }

        fun deleteDisk(context: Context, taskId: String) {
            runCatching { requestFile(context, taskId).delete() }
        }

        fun listDisk(context: Context): List<AiWorkerTurnRequest> {
            val dir = File(context.applicationContext.filesDir, REQUEST_DIR)
            if (!dir.exists()) return emptyList()
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.sortedBy { it.lastModified() }
                ?: return emptyList()
            return files.mapNotNull { f ->
                runCatching { fromJson(f.readText(Charsets.UTF_8)) }.getOrNull()
            }
        }

        fun fromJson(raw: String): AiWorkerTurnRequest? = runCatching {
            val obj = JSONObject(raw)
            val modelObj = obj.optJSONObject("model")
            val model = modelObj?.let { ProviderCatalogCache.jsonToModel(it) } ?: CatalogModel(
                id = "gemini-4-hydrogen",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 4 Hydrogen",
                description = "Recovered model",
                contextLength = 1_048_576,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = emptySet()
            )
            val pastedArr = obj.optJSONArray("pastedArtifacts")
            val pasted = buildList {
                if (pastedArr != null) {
                    for (i in 0 until pastedArr.length()) {
                        val p = pastedArr.optJSONObject(i) ?: continue
                        add(
                            PastedArtifactDescriptor(
                                artifactId = p.optString("artifactId", ""),
                                label = p.optString("label", ""),
                                language = p.optString("language", "txt"),
                                lineCount = p.optInt("lineCount", 0),
                                previewExcerpt = p.optString("previewExcerpt", "")
                            )
                        )
                    }
                }
            }
            AiWorkerTurnRequest(
                taskId = obj.getString("taskId"),
                conversationId = obj.optString("conversationId", ""),
                projectId = obj.optString("projectId", ""),
                workspaceId = obj.optString("workspaceId", "ws_aio_dev"),
                userTextSummary = obj.optString("userTextSummary", ""),
                model = model,
                attachmentMessageId = obj.optString("attachmentMessageId", ""),
                workspaceSystemPrompt = obj.optString("workspaceSystemPrompt", ""),
                knowledgeContextSummary = obj.optString("knowledgeContextSummary", ""),
                customInstructions = obj.optString("customInstructions", ""),
                includeWorkspaceKnowledge = obj.optBoolean("includeWorkspaceKnowledge", true),
                routingNote = obj.optString("routingNote", "").takeIf { it.isNotBlank() },
                searchGroundingEnabled = obj.optBoolean("searchGroundingEnabled", false),
                highThinkingEnabled = obj.optBoolean("highThinkingEnabled", false),
                allowAutoFallback = obj.optBoolean("allowAutoFallback", true),
                steeringModeName = obj.optString("steeringModeName", TurnSteeringMode.AUTO.name),
                rebuildFailureSummary = obj.optString("rebuildFailureSummary", ""),
                pastedArtifacts = pasted,
                isApprovedPlanOverride = obj.optBoolean("isApprovedPlanOverride", false),
                approvedStepOverridePrompt = obj.optString("approvedStepOverridePrompt", "").takeIf { it.isNotBlank() },
                deferMessageSaveForSequencer = obj.optBoolean("deferMessageSaveForSequencer", false)
            )
        }.getOrNull()
    }
}

object AioToolInvocationJsonCodec {
    fun encodeList(items: List<AioToolInvocation>): String {
        if (items.isEmpty()) return ""
        return JSONArray().apply {
            items.forEach { inv ->
                put(JSONObject().apply {
                    put("id", inv.id)
                    put("toolName", inv.toolName)
                    put("category", inv.category.name)
                    put("title", inv.title)
                    put("subtitle", inv.subtitle)
                    put("rawJson", inv.rawJson)
                    put("requiresNetwork", inv.requiresNetwork)
                    put("status", inv.status.name)
                    put("resultDetail", inv.resultDetail)
                    if (inv.parseError != null) put("parseError", inv.parseError)
                })
            }
        }.toString()
    }

    fun decodeList(raw: String): List<AioToolInvocation> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val cat = runCatching { ToolCategory.valueOf(obj.optString("category", "WRITE_OR_EXTERNAL")) }
                        .getOrDefault(ToolCategory.WRITE_OR_EXTERNAL)
                    val st = runCatching { ToolConfirmationStatus.valueOf(obj.optString("status", "PENDING")) }
                        .getOrDefault(ToolConfirmationStatus.PENDING)
                    add(
                        AioToolInvocation(
                            id = obj.optString("id", "tool_$i"),
                            toolName = obj.optString("toolName", ""),
                            category = cat,
                            title = obj.optString("title", ""),
                            subtitle = obj.optString("subtitle", ""),
                            rawJson = obj.optString("rawJson", "{}"),
                            requiresNetwork = obj.optBoolean("requiresNetwork", false),
                            status = st,
                            resultDetail = obj.optString("resultDetail", ""),
                            parseError = obj.optString("parseError", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
