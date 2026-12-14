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
    val updatedAtMillis: Long = System.currentTimeMillis()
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
    val pastedLineCount: Int = 0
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

@Entity(tableName = "recent_models")
data class RecentModelEntity(
    @PrimaryKey val modelId: String,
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
    val isStarred: Boolean = false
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
    val isStarred: Boolean = false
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
    indices = [androidx.room.Index(value = ["projectId", "lastModifiedAt"])]
)
data class FileCacheEntity(
    @PrimaryKey val path: String,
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


