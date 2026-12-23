package com.example.engine

import com.example.data.local.AgentEventEntity
import com.example.data.local.AgentPersistenceDao
import com.example.data.local.AgentRunEntity
import com.example.data.local.AgentStepCheckpointEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.util.UUID

/**
 * Unified sealed event stream driving Thinking panel, Tool chips, 4-tab Work Summary,
 * and Room-backed checkpoint persistence for crash recovery.
 */
sealed interface AgentEvent {
    val runId: String
    val projectId: String
    val conversationId: String
    val timestampMillis: Long

    data class ThinkingDelta(
        override val runId: String,
        override val projectId: String,
        override val conversationId: String,
        val delta: String,
        override val timestampMillis: Long = System.currentTimeMillis()
    ) : AgentEvent

    data class ToolCall(
        override val runId: String,
        override val projectId: String,
        override val conversationId: String,
        val toolName: String,
        val argsSummary: String,
        override val timestampMillis: Long = System.currentTimeMillis()
    ) : AgentEvent

    data class ToolResult(
        override val runId: String,
        override val projectId: String,
        override val conversationId: String,
        val toolName: String,
        val status: String, // OK | NOT_FOUND | FAILED
        val exitCode: Int,
        val outputSummary: String,
        override val timestampMillis: Long = System.currentTimeMillis()
    ) : AgentEvent

    data class StepProgress(
        override val runId: String,
        override val projectId: String,
        override val conversationId: String,
        val stepIndex: Int,
        val stepId: String,
        val title: String,
        val status: String, // PENDING | RUNNING | COMPLETED | FAILED
        val detail: String = "",
        override val timestampMillis: Long = System.currentTimeMillis()
    ) : AgentEvent

    data class FileChanged(
        override val runId: String,
        override val projectId: String,
        override val conversationId: String,
        val relativePath: String,
        val action: String, // WRITE | PATCH | DELETE
        val byteSize: Long = 0L,
        override val timestampMillis: Long = System.currentTimeMillis()
    ) : AgentEvent

    data class CheckResult(
        override val runId: String,
        override val projectId: String,
        override val conversationId: String,
        val checkName: String,
        val passed: Boolean,
        val exitCode: Int,
        val detail: String = "",
        override val timestampMillis: Long = System.currentTimeMillis()
    ) : AgentEvent
}

class AgentEventCoordinator(
    private val dao: AgentPersistenceDao? = null
) {
    private val _events = MutableSharedFlow<AgentEvent>(extraBufferCapacity = 128)
    val events: Flow<AgentEvent> = _events.asSharedFlow()

    suspend fun startRun(
        runId: String = "run_${UUID.randomUUID().toString().take(10)}",
        conversationId: String,
        projectId: String,
        geminiSessionId: String = "",
        prompt: String = ""
    ): AgentRunEntity {
        val now = System.currentTimeMillis()
        val entity = AgentRunEntity(
            runId = runId,
            conversationId = conversationId,
            projectId = projectId,
            geminiSessionId = geminiSessionId,
            prompt = prompt.take(2_000),
            status = "RUNNING",
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao?.upsertRun(entity)
        return entity
    }

    suspend fun emit(event: AgentEvent) {
        _events.tryEmit(event)
        if (dao != null) {
            val (type, payload) = serialize(event)
            dao.insertEvent(
                AgentEventEntity(
                    id = "evt_${UUID.randomUUID().toString().take(12)}",
                    runId = event.runId,
                    conversationId = event.conversationId,
                    projectId = event.projectId,
                    eventType = type,
                    payloadJson = payload,
                    createdAtMillis = event.timestampMillis
                )
            )
            if (event is AgentEvent.StepProgress) {
                dao.upsertCheckpoint(
                    AgentStepCheckpointEntity(
                        id = "${event.runId}:${event.stepId}",
                        runId = event.runId,
                        stepIndex = event.stepIndex,
                        stepId = event.stepId,
                        title = event.title,
                        status = event.status,
                        detail = event.detail.take(800),
                        updatedAtMillis = event.timestampMillis
                    )
                )
            }
        }
    }

    suspend fun completeRun(runId: String, status: String, mediaManifestJson: String = "[]") {
        val existing = dao?.getRunById(runId) ?: return
        dao.upsertRun(
            existing.copy(
                status = status,
                mediaManifestJson = mediaManifestJson,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    fun observeEventsForConversation(conversationId: String): Flow<List<AgentEvent>> {
        val persistenceDao = dao ?: return kotlinx.coroutines.flow.flowOf(emptyList())
        return persistenceDao.observeEventsForConversation(conversationId)
            .map { rows -> rows.mapNotNull(::deserialize) }
    }

    fun deserialize(entity: AgentEventEntity): AgentEvent? {
        val obj = runCatching { JSONObject(entity.payloadJson) }.getOrNull() ?: return null
        return when (entity.eventType) {
            "THINKING_DELTA" -> AgentEvent.ThinkingDelta(
                runId = entity.runId,
                projectId = entity.projectId,
                conversationId = entity.conversationId,
                delta = obj.optString("delta", ""),
                timestampMillis = entity.createdAtMillis
            )
            "TOOL_CALL" -> AgentEvent.ToolCall(
                runId = entity.runId,
                projectId = entity.projectId,
                conversationId = entity.conversationId,
                toolName = obj.optString("toolName", ""),
                argsSummary = obj.optString("argsSummary", ""),
                timestampMillis = entity.createdAtMillis
            )
            "TOOL_RESULT" -> AgentEvent.ToolResult(
                runId = entity.runId,
                projectId = entity.projectId,
                conversationId = entity.conversationId,
                toolName = obj.optString("toolName", ""),
                status = obj.optString("status", "OK"),
                exitCode = obj.optInt("exitCode", 0),
                outputSummary = obj.optString("outputSummary", ""),
                timestampMillis = entity.createdAtMillis
            )
            "STEP_PROGRESS" -> AgentEvent.StepProgress(
                runId = entity.runId,
                projectId = entity.projectId,
                conversationId = entity.conversationId,
                stepIndex = obj.optInt("stepIndex", 0),
                stepId = obj.optString("stepId", ""),
                title = obj.optString("title", ""),
                status = obj.optString("status", "RUNNING"),
                detail = obj.optString("detail", ""),
                timestampMillis = entity.createdAtMillis
            )
            "FILE_CHANGED" -> AgentEvent.FileChanged(
                runId = entity.runId,
                projectId = entity.projectId,
                conversationId = entity.conversationId,
                relativePath = obj.optString("relativePath", ""),
                action = obj.optString("action", "WRITE"),
                byteSize = obj.optLong("byteSize", 0L),
                timestampMillis = entity.createdAtMillis
            )
            "CHECK_RESULT" -> AgentEvent.CheckResult(
                runId = entity.runId,
                projectId = entity.projectId,
                conversationId = entity.conversationId,
                checkName = obj.optString("checkName", ""),
                passed = obj.optBoolean("passed", false),
                exitCode = obj.optInt("exitCode", 1),
                detail = obj.optString("detail", ""),
                timestampMillis = entity.createdAtMillis
            )
            else -> null
        }
    }

    private fun serialize(event: AgentEvent): Pair<String, String> = when (event) {
        is AgentEvent.ThinkingDelta -> "THINKING_DELTA" to JSONObject()
            .put("delta", event.delta).toString()
        is AgentEvent.ToolCall -> "TOOL_CALL" to JSONObject()
            .put("toolName", event.toolName)
            .put("argsSummary", event.argsSummary).toString()
        is AgentEvent.ToolResult -> "TOOL_RESULT" to JSONObject()
            .put("toolName", event.toolName)
            .put("status", event.status)
            .put("exitCode", event.exitCode)
            .put("outputSummary", event.outputSummary).toString()
        is AgentEvent.StepProgress -> "STEP_PROGRESS" to JSONObject()
            .put("stepIndex", event.stepIndex)
            .put("stepId", event.stepId)
            .put("title", event.title)
            .put("status", event.status)
            .put("detail", event.detail).toString()
        is AgentEvent.FileChanged -> "FILE_CHANGED" to JSONObject()
            .put("relativePath", event.relativePath)
            .put("action", event.action)
            .put("byteSize", event.byteSize).toString()
        is AgentEvent.CheckResult -> "CHECK_RESULT" to JSONObject()
            .put("checkName", event.checkName)
            .put("passed", event.passed)
            .put("exitCode", event.exitCode)
            .put("detail", event.detail).toString()
    }
}
