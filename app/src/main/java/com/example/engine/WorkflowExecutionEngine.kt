package com.example.engine

import com.example.ai.CatalogModel
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import com.example.ai.ProviderRegistry
import com.example.ai.ChatTurn
import com.example.data.local.AioDatabase
import com.example.data.local.KnowledgeNodeEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.toList
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class WorkflowNodeType(val label: String) {
    MODEL_CALL("Model Inference"),
    SEARCH_RESEARCH("Search-Grounded Query"),
    PARALLEL_COMPARE("Parallel Dual-Model"),
    CONDITIONAL("Condition Branch"),
    APPROVAL_GATE("User Approval Gate"),
    KNOWLEDGE_SAVE("Save to Knowledge")
}

data class WorkflowNode(
    val id: String,
    val type: WorkflowNodeType,
    val title: String,
    val config: String
)

data class WorkflowEdge(
    val from: String,
    val to: String
)

data class WorkflowStepResult(
    val nodeId: String,
    val title: String,
    val status: String,
    val output: String
)

object WorkflowCodec {
    fun decodeNodes(json: String): List<WorkflowNode> = try {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val type = WorkflowNodeType.entries.firstOrNull { it.name == o.optString("type") }
                ?: WorkflowNodeType.MODEL_CALL
            WorkflowNode(
                id = o.optString("id", "n$i"),
                type = type,
                title = o.optString("title", type.label),
                config = o.optString("config", "")
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun encodeNodes(nodes: List<WorkflowNode>): String = JSONArray().apply {
        nodes.forEach { n ->
            put(JSONObject().apply {
                put("id", n.id)
                put("type", n.type.name)
                put("title", n.title)
                put("config", n.config)
            })
        }
    }.toString()

    fun decodeEdges(json: String): List<WorkflowEdge> = try {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            WorkflowEdge(o.getString("from"), o.getString("to"))
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun encodeEdges(edges: List<WorkflowEdge>): String = JSONArray().apply {
        edges.forEach { e ->
            put(JSONObject().apply {
                put("from", e.from)
                put("to", e.to)
            })
        }
    }.toString()
}

class WorkflowExecutionEngine(
    private val registry: ProviderRegistry,
    private val database: AioDatabase
) {
    fun validate(nodes: List<WorkflowNode>, edges: List<WorkflowEdge>): String? {
        if (nodes.isEmpty()) return "Workflow has no nodes."
        val ids = nodes.map { it.id }.toSet()
        edges.forEach { e ->
            if (e.from !in ids || e.to !in ids) return "Invalid edge ${e.from} -> ${e.to}"
            if (e.from == e.to) return "Self-loop detected on ${e.from}"
        }
        return null
    }

    suspend fun execute(
        workspaceId: String,
        nodes: List<WorkflowNode>,
        catalog: List<CatalogModel>,
        initialInput: String,
        onStepUpdate: (WorkflowStepResult) -> Unit,
        requestApproval: suspend (WorkflowNode, String) -> Boolean
    ): Result<String> {
        var contextBuffer = initialInput.ifBlank { "Analyze workspace context and synthesize key next steps." }
        return try {
            for (node in nodes) {
                when (node.type) {
                    WorkflowNodeType.SEARCH_RESEARCH -> {
                        val model = catalog.firstOrNull { it.id == "gemini-3.8-flash" }
                            ?: catalog.firstOrNull()
                            ?: return Result.failure(IllegalStateException("No search-capable model available."))
                        val query = node.config.ifBlank { contextBuffer }
                        val output = runModelOnce(model, "Research thoroughly with sources:\n$query", search = true, highThinking = false)
                        contextBuffer = output
                        onStepUpdate(WorkflowStepResult(node.id, node.title, "COMPLETED", output))
                    }
                    WorkflowNodeType.MODEL_CALL -> {
                        val targetId = node.config.trim()
                        val model = catalog.firstOrNull { it.id == targetId }
                            ?: catalog.firstOrNull { it.id == "gemini-3.8-flash" }
                            ?: catalog.firstOrNull()
                            ?: return Result.failure(IllegalStateException("No model available."))
                        if (!model.isFree) {
                            val approved = requestApproval(node, "Paid model step: ${model.displayName} (${model.pricingSummary})")
                            if (!approved) {
                                onStepUpdate(WorkflowStepResult(node.id, node.title, "CANCELLED", "User declined paid model execution."))
                                return Result.failure(IllegalStateException("Cancelled at paid model gate."))
                            }
                        }
                        val output = runModelOnce(
                            model,
                            "Previous step output:\n$contextBuffer\n\nTask: ${node.title}",
                            search = false,
                            highThinking = model.id == "gemini-4-argon"
                        )
                        contextBuffer = output
                        onStepUpdate(WorkflowStepResult(node.id, node.title, "COMPLETED", output))
                    }
                    WorkflowNodeType.PARALLEL_COMPARE -> coroutineScope {
                        val models = catalog.filter { it.isFree }.take(2)
                        if (models.isEmpty()) {
                            return@coroutineScope
                        }
                        val results = models.map { m ->
                            async {
                                val out = runModelOnce(m, contextBuffer, search = false, highThinking = false)
                                "**${m.displayName}**:\n$out"
                            }
                        }.awaitAll()
                        contextBuffer = results.joinToString("\n\n---\n\n")
                        onStepUpdate(WorkflowStepResult(node.id, node.title, "COMPLETED", contextBuffer))
                    }
                    WorkflowNodeType.CONDITIONAL -> {
                        val keyword = node.config.trim().lowercase()
                        val matched = keyword.isEmpty() || contextBuffer.lowercase().contains(keyword)
                        val msg = if (matched) "Condition '$keyword' matched." else "Condition '$keyword' not matched; continuing with fallback annotation."
                        onStepUpdate(WorkflowStepResult(node.id, node.title, "COMPLETED", msg))
                    }
                    WorkflowNodeType.APPROVAL_GATE -> {
                        val ok = requestApproval(node, "${node.config.ifBlank { "Approve continuing workflow with current output?" }}\n\nPreview:\n${contextBuffer.take(280)}")
                        if (!ok) {
                            onStepUpdate(WorkflowStepResult(node.id, node.title, "CANCELLED", "Rejected by user at approval gate."))
                            return Result.failure(IllegalStateException("Workflow stopped at user approval gate."))
                        }
                        onStepUpdate(WorkflowStepResult(node.id, node.title, "APPROVED", "Approved by user."))
                    }
                    WorkflowNodeType.KNOWLEDGE_SAVE -> {
                        val kind = node.config.trim().uppercase().takeIf {
                            it in listOf("FACT", "CLAIM", "HYPOTHESIS", "EXPERIMENT", "DECISION", "DOCUMENT")
                        } ?: "CLAIM"
                        val now = System.currentTimeMillis()
                        database.knowledgeDao().upsertNode(
                            KnowledgeNodeEntity(
                                id = "kn_wf_${UUID.randomUUID().toString().take(8)}",
                                workspaceId = workspaceId,
                                kind = kind,
                                title = "Workflow Output: ${node.title}",
                                body = contextBuffer,
                                sourceOrigin = "Workflow Studio Run",
                                verificationStatus = "PROPOSED",
                                tagsCsv = "workflow,automated",
                                createdAtMillis = now,
                                updatedAtMillis = now
                            )
                        )
                        onStepUpdate(WorkflowStepResult(node.id, node.title, "SAVED", "Saved as $kind node in Knowledge base."))
                    }
                }
            }
            Result.success(contextBuffer)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun runModelOnce(
        model: CatalogModel,
        prompt: String,
        search: Boolean,
        highThinking: Boolean
    ): String {
        val adapter = registry.get(model.providerId)
            ?: throw IllegalStateException("Provider ${model.providerId.displayName} is not registered.")
        val events = adapter.streamChat(
            NormalizedChatRequest(
                model = model,
                messages = listOf(ChatTurn("user", prompt)),
                enableSearchGrounding = search,
                enableHighThinking = highThinking
            )
        ).toList()
        val error = events.filterIsInstance<NormalizedStreamEvent.Error>().firstOrNull()
        if (error != null) throw IllegalStateException(error.message)
        return events.filterIsInstance<NormalizedStreamEvent.Completed>().firstOrNull()?.fullText
            ?: events.filterIsInstance<NormalizedStreamEvent.Delta>().joinToString("") { it.textDelta }
    }
}
