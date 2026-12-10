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
        edges: List<WorkflowEdge> = emptyList(),
        onStepUpdate: (WorkflowStepResult) -> Unit,
        requestApproval: suspend (WorkflowNode, String) -> Boolean
    ): Result<String> {
        if (nodes.isEmpty()) return Result.failure(IllegalStateException("Workflow has no nodes."))
        var contextBuffer = initialInput.ifBlank { "Analyze workspace context and synthesize key next steps." }
        val nodeById = nodes.associateBy { it.id }

        return try {
            var currentNode: WorkflowNode? = resolveEntryNode(nodes, edges)
            val visited = mutableSetOf<String>()
            val maxSteps = (nodes.size * 2).coerceAtLeast(1)
            var stepCount = 0

            while (currentNode != null && stepCount < maxSteps) {
                if (!visited.add(currentNode.id)) {
                    onStepUpdate(
                        WorkflowStepResult(
                            currentNode.id,
                            currentNode.title,
                            "ERROR",
                            "Cycle detected at node ${currentNode.id}; halting pipeline."
                        )
                    )
                    return Result.failure(IllegalStateException("Cycle detected at node ${currentNode.id}"))
                }
                stepCount++
                val node = currentNode
                var nextNodeOverride: WorkflowNode? = null
                var haltDownstream = false

                when (node.type) {
                    WorkflowNodeType.SEARCH_RESEARCH -> {
                        val model = catalog.firstOrNull { it.id == "gemini-3.8-flash" }
                            ?: catalog.firstOrNull()
                            ?: return Result.failure(IllegalStateException("No search-capable model available."))
                        val query = node.config.ifBlank { contextBuffer }.take(280)
                        val explicitUrls = WebResearchClient.extractUrlsFromPrompt(query)
                        val searchResults = runCatching { WebResearchClient.searchWeb(query, maxResults = 4) }
                            .getOrDefault(emptyList())
                        val urlsToRead = (explicitUrls + searchResults.take(1).map { it.url }).distinct().take(2)
                        val pages = urlsToRead.mapNotNull { u ->
                            runCatching { WebResearchClient.fetchAndReadUrl(u, maxChars = 2_400) }.getOrNull()
                        }
                        val (webContext, webCites) = WebResearchClient.formatResearchContext(searchResults, pages)
                        val prompt = buildString {
                            append("Research thoroughly and cite concrete sources.\n")
                            append("Query:\n$query\n")
                            if (webContext.isNotBlank()) {
                                append("\nRetrieved Live Web Evidence:\n$webContext\n")
                            }
                        }
                        val output = runModelOnce(model, prompt, search = true, highThinking = false)
                        val formattedOut = if (webCites.isNotEmpty()) {
                            buildString {
                                append(output)
                                append("\n\nSources:\n")
                                webCites.forEach { c -> append("- ${c.title}: ${c.url}\n") }
                            }.trim()
                        } else {
                            output
                        }
                        contextBuffer = formattedOut
                        onStepUpdate(WorkflowStepResult(node.id, node.title, "COMPLETED", formattedOut))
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
                            highThinking = model.id == "gemini-4-argon" || com.example.ai.ModelCapability.REASONING in model.capabilities
                        )
                        contextBuffer = output
                        onStepUpdate(WorkflowStepResult(node.id, node.title, "COMPLETED", output))
                    }
                    WorkflowNodeType.PARALLEL_COMPARE -> coroutineScope {
                        val models = catalog.filter { it.isFree }.take(2)
                        if (models.isEmpty()) {
                            onStepUpdate(WorkflowStepResult(node.id, node.title, "SKIPPED", "No free models available for parallel comparison."))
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
                        val decision = resolveConditionalTransition(
                            node = node,
                            contextBuffer = contextBuffer,
                            nodes = nodes,
                            edges = edges
                        )
                        onStepUpdate(
                            WorkflowStepResult(
                                nodeId = node.id,
                                title = node.title,
                                status = if (decision.matched) "COMPLETED" else "SKIPPED_BRANCH",
                                output = decision.summary
                            )
                        )
                        decision.bypassedNode?.let { bypassed ->
                            onStepUpdate(
                                WorkflowStepResult(
                                    nodeId = bypassed.id,
                                    title = bypassed.title,
                                    status = "SKIPPED",
                                    output = "Bypassed automatically because condition \"${node.config.ifBlank { "branch" }}\" was not triggered."
                                )
                            )
                        }
                        nextNodeOverride = decision.nextNodeId?.let { nodeById[it] }
                        haltDownstream = decision.haltDownstream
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

                currentNode = if (haltDownstream) {
                    null
                } else if (node.type == WorkflowNodeType.CONDITIONAL) {
                    nextNodeOverride
                } else {
                    resolveSequentialNextNode(node, nodes, edges, nodeById)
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

    data class ConditionRoutingDecision(
        val matched: Boolean,
        val summary: String,
        val nextNodeId: String?,
        val haltDownstream: Boolean = false,
        val bypassedNode: WorkflowNode? = null
    )

    companion object {
        internal fun resolveEntryNode(
            nodes: List<WorkflowNode>,
            edges: List<WorkflowEdge>
        ): WorkflowNode? {
            if (nodes.isEmpty()) return null
            if (edges.isEmpty()) return nodes.first()
            val incomingTargets = edges.map { it.to }.toSet()
            return nodes.firstOrNull { it.id !in incomingTargets } ?: nodes.first()
        }

        internal fun resolveSequentialNextNode(
            current: WorkflowNode,
            nodes: List<WorkflowNode>,
            edges: List<WorkflowEdge>,
            nodeById: Map<String, WorkflowNode> = nodes.associateBy { it.id }
        ): WorkflowNode? {
            if (edges.isNotEmpty()) {
                val outgoing = edges.firstOrNull { it.from == current.id }?.to
                return outgoing?.let { nodeById[it] }
            }
            val idx = nodes.indexOfFirst { it.id == current.id }
            return if (idx in 0 until nodes.lastIndex) nodes[idx + 1] else null
        }

        /**
         * Pure deterministic condition & branch evaluator:
         * - Expression supports `!negated` or comma-separated OR terms (before optional `|` directives).
         * - Supports `then:<nodeId>` / `else:<nodeId>` / `else:skip` in config.
         * - If 2+ outgoing edges exist from [node], routes `matched -> edges[0].to`, `!matched -> edges[1].to`.
         * - On linear chains when unmatched: if immediate next node is an APPROVAL_GATE followed by another step,
         *   bypasses the approval gate and continues cleanly; otherwise halts downstream gated execution.
         */
        fun resolveConditionalTransition(
            node: WorkflowNode,
            contextBuffer: String,
            nodes: List<WorkflowNode>,
            edges: List<WorkflowEdge>
        ): ConditionRoutingDecision {
            val parts = node.config.split("|").map { it.trim() }.filter { it.isNotEmpty() }
            val expr = parts.firstOrNull().orEmpty()
            var explicitThenId: String? = null
            var explicitElseId: String? = null
            var explicitElseSkip = false
            parts.drop(1).forEach { directive ->
                when {
                    directive.startsWith("then:", ignoreCase = true) ->
                        explicitThenId = directive.substringAfter(":").trim().takeIf { it.isNotBlank() }
                    directive.equals("else:skip", ignoreCase = true) ->
                        explicitElseSkip = true
                    directive.startsWith("else:", ignoreCase = true) ->
                        explicitElseId = directive.substringAfter(":").trim().takeIf { it.isNotBlank() }
                }
            }

            val lowerContext = contextBuffer.lowercase()
            val negated = expr.startsWith("!")
            val cleanExpr = expr.removePrefix("!").trim()
            val terms = cleanExpr.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            val rawHit = if (terms.isEmpty()) true else terms.any { lowerContext.contains(it) }
            val matched = if (negated) !rawHit else rawHit

            val nodeById = nodes.associateBy { it.id }
            val outgoing = edges.filter { it.from == node.id }
            val linearDefaultNext = resolveSequentialNextNode(node, nodes, edges, nodeById)

            if (matched) {
                val targetId = explicitThenId?.takeIf { it in nodeById }
                    ?: outgoing.firstOrNull()?.to
                    ?: linearDefaultNext?.id
                return ConditionRoutingDecision(
                    matched = true,
                    summary = "Condition \"${expr.ifBlank { "always" }}\" matched -> proceeding to ${nodeById[targetId]?.title ?: "end"}.",
                    nextNodeId = targetId
                )
            }

            if (explicitElseSkip) {
                return ConditionRoutingDecision(
                    matched = false,
                    summary = "Condition \"$expr\" not matched -> skipping downstream steps (else:skip).",
                    nextNodeId = null,
                    haltDownstream = true
                )
            }

            if (explicitElseId != null && explicitElseId in nodeById) {
                return ConditionRoutingDecision(
                    matched = false,
                    summary = "Condition \"$expr\" not matched -> branching to ${nodeById[explicitElseId]?.title}.",
                    nextNodeId = explicitElseId
                )
            }

            if (outgoing.size >= 2) {
                val falseTargetId = outgoing[1].to
                return ConditionRoutingDecision(
                    matched = false,
                    summary = "Condition \"$expr\" not matched -> taking alternate branch to ${nodeById[falseTargetId]?.title ?: falseTargetId}.",
                    nextNodeId = falseTargetId
                )
            }

            if (linearDefaultNext != null && linearDefaultNext.type == WorkflowNodeType.APPROVAL_GATE) {
                val postGate = resolveSequentialNextNode(linearDefaultNext, nodes, edges, nodeById)
                if (postGate != null) {
                    return ConditionRoutingDecision(
                        matched = false,
                        summary = "Condition \"$expr\" not matched -> bypassing \"${linearDefaultNext.title}\" and advancing to \"${postGate.title}\".",
                        nextNodeId = postGate.id,
                        bypassedNode = linearDefaultNext
                    )
                }
            }

            return ConditionRoutingDecision(
                matched = false,
                summary = "Condition \"$expr\" not matched -> halting remaining gated steps.",
                nextNodeId = null,
                haltDownstream = true
            )
        }
    }
}
