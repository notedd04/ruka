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
    val providerId: String = "gemini",
    val modelId: String = "gemini-4-hydrogen",
    val summary: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String, // user, assistant, system
    val content: String,
    val reasoningTrace: String = "",
    val providerId: String = "gemini",
    val modelId: String = "gemini-4-hydrogen",
    val citationsJson: String = "[]",
    val tokenCount: Int = 0,
    val attachmentsSummary: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "knowledge_nodes")
data class KnowledgeNodeEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val kind: String, // FACT, CLAIM, HYPOTHESIS, EXPERIMENT, DECISION, DOCUMENT
    val title: String,
    val body: String,
    val sourceOrigin: String,
    val verificationStatus: String = "PROPOSED", // OBSERVED, PROPOSED, VERIFIED, REFUTED
    val tagsCsv: String = "",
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
    val nodesJson: String = "[]",
    val edgesJson: String = "[]",
    val lastRunStatus: String = "READY",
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
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "creative_assets")
data class CreativeAssetEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val mediaType: String = "IMAGE", // IMAGE, AUDIO, TRANSCRIPT
    val title: String,
    val prompt: String,
    val modelId: String = "gemini-4-hydrogen",
    val filePath: String = "",
    val metadataJson: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val kind: String get() = mediaType
    val assetUri: String get() = filePath
    val name: String get() = title
}

@Entity(tableName = "extensions")
data class ExtensionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String,
    val category: String, // PROVIDER, WORKFLOW_NODE, DEV, TOOL
    val permissionsCsv: String,
    val operationsCsv: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val configJson: String = "{}"
)

@Entity(tableName = "proactive_jobs")
data class ProactiveJobEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val name: String,
    val jobType: String, // RESEARCH_FEED, CODE_MONITOR, HEARTBEAT
    val target: String,
    val intervalMinutes: Int = 60,
    val active: Boolean = false,
    val lastRunMillis: Long = 0L,
    val lastSummary: String = ""
)
