package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val systemInstructions: String = "",
    val projectTarget: String = "",
    val remoteEndpoint: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val title: String,
    val pinned: Boolean = false,
    val providerId: String,
    val modelId: String,
    val summary: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(defaultValue = "''")
    val boundProjectId: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val autoFallbackEnabled: Boolean = false
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String, // "user", "assistant", "system"
    val content: String,
    val reasoningTrace: String = "",
    val providerId: String,
    val modelId: String,
    val citationsJson: String = "[]",
    val attachmentsSummary: String = "",
    val tokenCount: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(defaultValue = "0")
    val isPastedText: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "")
    val pastedArtifactId: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0")
    val pastedLineCount: Int = 0,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val actualModelUsed: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val switchNotice: String = ""
)

@Entity(tableName = "knowledge_nodes")
data class KnowledgeNodeEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val kind: String, // FACT, CLAIM, HYPOTHESIS, EXPERIMENT, DECISION, DOCUMENT
    val title: String,
    val body: String,
    val sourceOrigin: String,
    val verificationStatus: String, // OBSERVED, PROPOSED, VERIFIED, REFUTED
    val tagsCsv: String = "",
    val revisionNote: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "knowledge_edges")
data class KnowledgeEdgeEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val fromNodeId: String,
    val toNodeId: String,
    val relationLabel: String
)

@Entity(tableName = "workflows")
data class WorkflowEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val name: String,
    val description: String = "",
    val nodesJson: String,
    val edgesJson: String,
    val lastRunStatus: String = "IDLE",
    val lastRunLog: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "model_collections")
data class ModelCollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val modelIdsCsv: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "recent_models",
    primaryKeys = ["providerId", "modelId"]
)
data class RecentModelEntity(
    val modelId: String,
    val providerId: String,
    val displayName: String,
    val lastUsedMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "dev_files")
data class DevFileEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val path: String,
    val language: String,
    val content: String,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(defaultValue = "0")
    val isStarred: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0")
    val isPinned: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "'APPROVED'")
    val approvalState: String = "APPROVED",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val thumbnailPath: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val identityHash: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''")
    val projectId: String = "",
    @androidx.room.ColumnInfo(defaultValue = "1")
    val versionNumber: Int = 1,
    @androidx.room.ColumnInfo(defaultValue = "'[]'")
    val fileTreeJson: String = "[]"
)

@Entity(
    tableName = "creation_checkpoints",
    indices = [androidx.room.Index(value = ["creationId", "versionNumber"])]
)
data class CreationCheckpointEntity(
    @PrimaryKey val id: String,
    val creationId: String,
    val versionNumber: Int,
    val title: String,
    val language: String,
    val rawSource: String,
    val note: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "creative_assets")
data class CreativeAssetEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val mediaType: String, // IMAGE, VIDEO, AUDIO, MUSIC
    val title: String,
    val prompt: String,
    val modelId: String,
    val filePath: String,
    val metadataJson: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(defaultValue = "0")
    val isStarred: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0")
    val isPinned: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "''")
    val thumbnailPath: String = ""
)

@Entity(tableName = "extensions")
data class ExtensionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String,
    val category: String, // TOOL, PROVIDER, RESEARCH, DEV, CREATIVE, WORKFLOW_NODE
    val permissionsCsv: String,
    val operationsCsv: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = true,
    val configJson: String = "{}"
)

@Entity(tableName = "proactive_jobs")
data class ProactiveJobEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val name: String,
    val jobType: String, // REPO_MONITOR, EXPERIMENT_WATCH, RESEARCH_FEED, REMINDER
    val target: String,
    val intervalMinutes: Int = 60,
    val active: Boolean = false,
    val lastRunMillis: Long = 0L,
    val lastSummary: String = "Not executed yet"
)

@Entity(
    tableName = "offloaded_tasks",
    indices = [androidx.room.Index(value = ["conversationId", "updatedAtMillis"])]
)
data class OffloadedTaskEntity(
    @PrimaryKey val taskId: String,
    val conversationId: String,
    val messageId: String,
    val title: String,
    val prompt: String,
    val targetType: String,
    val repoFullName: String,
    val runnerMode: String,
    val phase: String,
    val seq: Long = 1L,
    val lastEtag: String = "",
    val reasoningSummary: String = "",
    val stepsJson: String = "[]",
    val activityJson: String = "[]",
    val screenshotPathsJson: String = "[]",
    val localScreenshotPathsJson: String = "[]",
    val verificationJson: String = "{}",
    val artifactRepoPath: String = "",
    val localArtifactPath: String = "",
    val localCreationId: String = "",
    val workflowRunUrl: String = "",
    val codespaceName: String = "",
    val errorMessage: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "local_source_artifacts",
    indices = [androidx.room.Index(value = ["conversationId", "createdAtMillis"])]
)
data class LocalSourceArtifactEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val label: String,
    val language: String,
    val content: String,
    val lineCount: Int,
    val charCount: Int,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "file_cache",
    primaryKeys = ["projectId", "path"],
    indices = [androidx.room.Index(value = ["projectId", "lastModifiedAt"])]
)
data class FileCacheEntity(
    val path: String,
    val projectId: String,
    val content: String,
    val contentHash: String,
    val lineCount: Int,
    val structureSummary: String,
    val lastReadAt: Long,
    val lastModifiedAt: Long
)

@Entity(
    tableName = "patch_journal",
    indices = [
        androidx.room.Index(value = ["projectId", "createdAt"]),
        androidx.room.Index(value = ["filePath", "createdAt"])
    ]
)
data class PatchRecordEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val projectId: String,
    val filePath: String,
    val oldHash: String,
    val newHash: String,
    val oldString: String,
    val newString: String,
    val unifiedDiff: String,
    val reason: String?,
    val syntaxOk: Boolean,
    val createdAt: Long
)

@Entity(
    tableName = "project_memory",
    indices = [androidx.room.Index(value = ["projectId", "type", "updatedAt"])]
)
data class ProjectMemoryEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val projectId: String,
    val title: String,
    val content: String,
    val type: String, // fact | research | architecture | draft | file_tree | decision
    val tags: String,
    val updatedAt: Long,
    val stale: Boolean = false
)

@Entity(
    tableName = "event_cache",
    indices = [androidx.room.Index(value = ["projectId", "seq"], unique = true)]
)
data class EventCacheEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val seq: Long,
    val type: String,
    val payloadJson: String,
    val idempotencyKey: String,
    val actor: String,
    val applied: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "outbox_commands",
    indices = [androidx.room.Index(value = ["projectId", "status", "createdAtMillis"])]
)
data class OutboxCommandEntity(
    @PrimaryKey val clientCommandId: String,
    val projectId: String,
    val commandType: String,
    val payloadJson: String,
    val baseVersionHash: String = "",
    val status: String = "PENDING", // PENDING | IN_FLIGHT | APPLIED | CONFLICT_STALE | FAILED
    val retryCount: Int = 0,
    val errorCode: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "code_index_cache",
    indices = [androidx.room.Index(value = ["projectId", "filePath"])]
)
data class CodeIndexCacheEntity(
    @PrimaryKey val cacheKey: String,
    val projectId: String,
    val filePath: String,
    val fileHash: String,
    val indexVersion: Int,
    val coveragePercent: Int,
    val indexJson: String,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "pending_voice_actions")
data class PendingVoiceActionEntity(
    @PrimaryKey val id: String,
    val rawTranscript: String,
    val normalizedIntent: String,
    val targetAction: String,
    val confidence: Float,
    val classification: String, // SAFE_IMMEDIATE | SAFE_AMBIGUOUS | SENSITIVE | BLOCKED
    val spokenPrompt: String,
    val status: String = "AWAITING_CONFIRM", // AWAITING_CONFIRM | CONFIRMED | CANCELLED | EXPIRED
    val expiresAtMillis: Long,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_cursors")
data class SyncCursorEntity(
    @PrimaryKey val projectId: String,
    val lastAppliedSeq: Long = 0L,
    val lastSnapshotHash: String = "",
    val activeBuildJobId: String = "",
    val activeBuildPhase: String = "IDLE",
    val focusingOn: String = "",
    val issueCount: Int = 0,
    val progressPercent: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

fun buildCooldownKey(
    providerId: String,
    modelId: String = "",
    accountKeyHash: String = ""
): String {
    fun seg(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_.\\-]"), "_").take(96)
    return "${seg(providerId)}__${seg(modelId)}__${seg(accountKeyHash)}"
}

@Entity(
    tableName = "provider_cooldowns",
    indices = [
        androidx.room.Index(value = ["providerId", "modelId"]),
        androidx.room.Index(value = ["resetAtMillis"])
    ]
)
data class ProviderCooldownEntity(
    @PrimaryKey val cooldownKey: String,
    val providerId: String,
    val modelId: String = "",
    val accountKeyHash: String = "",
    val reason: String,
    val statusCode: Int = 429,
    val sourceHeader: String = "",
    val retryAfterMillis: Long,
    val resetAtMillis: Long,
    val fallbackProviderId: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "draft_builds",
    indices = [androidx.room.Index(value = ["workspaceId", "updatedAtMillis"])]
)
data class DraftBuildEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val projectId: String,
    val title: String,
    val creationType: String,
    val status: String, // DRAFT | VERIFY_FAILED | READY_UNAPPROVED | APPROVED
    val entryPath: String,
    val rawSource: String,
    val versionHash: String,
    val issueCount: Int = 0,
    val linkedCreationId: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_attachments",
    indices = [androidx.room.Index(value = ["conversationId", "messageId"])]
)
data class ChatAttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val conversationId: String,
    val mimeType: String,
    val displayName: String,
    val localFilePath: String,
    val thumbnailPath: String = "",
    val byteSize: Long = 0L,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val sha256: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "deleted_creation_tombstones",
    indices = [
        androidx.room.Index(value = ["expiresAtMillis"]),
        androidx.room.Index(value = ["conversationId"])
    ]
)
data class DeletedCreationTombstoneEntity(
    @PrimaryKey val creationId: String,
    val projectId: String = "",
    val conversationId: String = "",
    val title: String = "",
    val entryPath: String = "",
    val sourceHash: String = "",
    val backupJson: String = "{}",
    val deletedAtMillis: Long = System.currentTimeMillis(),
    val expiresAtMillis: Long = System.currentTimeMillis() + 30L * 24L * 3600_000L
)

@Entity(
    tableName = "model_call_diagnostics",
    indices = [
        androidx.room.Index(value = ["createdAtMillis"]),
        androidx.room.Index(value = ["conversationId", "createdAtMillis"])
    ]
)
data class ModelCallDiagnosticEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val conversationId: String,
    val requestedProviderId: String,
    val requestedModelId: String,
    val actualProviderId: String,
    val actualModelId: String,
    val routePath: String,
    val thinkingLevel: String = "",
    val statusCode: Int = 200,
    val latencyMs: Long = 0L,
    val promptTokens: Int = 0,
    val cachedTokens: Int = 0,
    val outputTokens: Int = 0,
    val success: Boolean = true,
    val errorSummary: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "external_sync_state",
    indices = [androidx.room.Index(value = ["projectId", "targetType"])]
)
data class ExternalSyncStateEntity(
    @PrimaryKey val syncKey: String,
    val projectId: String,
    val targetType: String, // DEVICE_SAF | CODESPACE
    val relativePath: String,
    val localHash: String,
    val remoteHash: String,
    val lastSyncedAtMillis: Long = System.currentTimeMillis(),
    val conflictState: String = "CLEAN" // CLEAN | CONFLICT | PENDING_PUSH | PENDING_PULL
)

@Entity(
    tableName = "remote_chat_bindings",
    indices = [
        androidx.room.Index(value = ["localConversationId", "accountId"], unique = true),
        androidx.room.Index(value = ["remoteConversationId"])
    ]
)
data class RemoteChatBindingEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val localConversationId: String,
    val accountId: String,
    val remoteConversationId: String,
    val lastResponseId: String = "",
    val lastChoiceId: String = "",
    val remoteTitle: String = "",
    val lastSyncedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_task_records",
    indices = [
        androidx.room.Index(value = ["conversationId"], unique = true),
        androidx.room.Index(value = ["updatedAtMillis"])
    ]
)
data class ChatTaskRecordEntity(
    @PrimaryKey val conversationId: String,
    val currentRequest: String = "",
    val planJson: String = "",
    val currentStepIndex: Int = 0,
    val currentStepTitle: String = "",
    val pendingToolCallJson: String = "",
    val lastGoodSnapshotHash: String = "",
    val remoteChatIdsJson: String = "{}",
    val status: String = "IDLE", // IDLE | RUNNING | WAITING_APPROVAL | BLOCKED | COMPLETED
    val activeCreationId: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "work_logs",
    indices = [
        androidx.room.Index(value = ["messageId"]),
        androidx.room.Index(value = ["conversationId", "stepIndex"]),
        androidx.room.Index(value = ["createdAtMillis"])
    ]
)
data class WorkLogEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val conversationId: String,
    val messageId: String,
    val stepIndex: Int,
    val stepTitle: String,
    val toolName: String,
    val inputSummary: String = "",
    val outputSummary: String = "",
    val exitCode: Int = 0,
    val durationMs: Long = 0L,
    val findingsJson: String = "[]",
    val status: String = "SUCCESS", // RUNNING | SUCCESS | FAILED | STOPPED
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "creation_registry",
    indices = [
        androidx.room.Index(value = ["creationId"], unique = true),
        androidx.room.Index(value = ["projectId"]),
        androidx.room.Index(value = ["relativeFilePath"])
    ]
)
data class CreationRegistryEntity(
    @PrimaryKey val creationId: String,
    val projectId: String,
    val title: String,
    val relativeFilePath: String, // e.g. "src/index.html"
    val entryPath: String = "src/index.html",
    val sourceHash: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "user_preferences",
    indices = [
        androidx.room.Index(value = ["category"]),
        androidx.room.Index(value = ["updatedAtMillis"])
    ]
)
data class UserPreferenceEntity(
    @PrimaryKey val key: String,
    val category: String = "style", // style | planning | build | media | aesthetic
    val value: String,
    val sourcePrompt: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "conversation_drafts",
    indices = [
        androidx.room.Index(value = ["updatedAtMillis"])
    ]
)
data class ConversationDraftEntity(
    @PrimaryKey val conversationId: String,
    val draftText: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "agent_runs",
    indices = [
        androidx.room.Index(value = ["conversationId"]),
        androidx.room.Index(value = ["projectId"]),
        androidx.room.Index(value = ["status"]),
        androidx.room.Index(value = ["updatedAtMillis"])
    ]
)
data class AgentRunEntity(
    @PrimaryKey val runId: String,
    val conversationId: String,
    val projectId: String,
    val geminiSessionId: String = "",
    val prompt: String = "",
    val status: String = "RUNNING", // RUNNING | PAUSED | COMPLETED | FAILED | CANCELLED
    val mediaManifestJson: String = "[]",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "agent_step_checkpoints",
    indices = [
        androidx.room.Index(value = ["runId", "stepIndex"]),
        androidx.room.Index(value = ["updatedAtMillis"])
    ]
)
data class AgentStepCheckpointEntity(
    @PrimaryKey val id: String,
    val runId: String,
    val stepIndex: Int,
    val stepId: String,
    val title: String,
    val status: String = "PENDING", // PENDING | RUNNING | COMPLETED | FAILED
    val detail: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "agent_events",
    indices = [
        androidx.room.Index(value = ["runId", "createdAtMillis"]),
        androidx.room.Index(value = ["conversationId"]),
        androidx.room.Index(value = ["eventType"])
    ]
)
data class AgentEventEntity(
    @PrimaryKey val id: String,
    val runId: String,
    val conversationId: String,
    val projectId: String,
    val eventType: String,
    val payloadJson: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)


