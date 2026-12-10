package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FsWorkspace(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val systemInstructions: String? = null,
    val godotProjectName: String? = null,
    val remoteEndpoint: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("name", name.take(120).ifBlank { "Workspace" })
        put("description", description.take(2000))
        if (!systemInstructions.isNullOrBlank()) put("systemInstructions", systemInstructions.take(8000))
        if (!godotProjectName.isNullOrBlank()) put("godotProjectName", godotProjectName.take(160))
        if (!remoteEndpoint.isNullOrBlank()) put("remoteEndpoint", remoteEndpoint.take(300))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        put("name", name.take(120).ifBlank { "Workspace" })
        put("description", description.take(2000))
        put("systemInstructions", (systemInstructions ?: "").take(8000))
        put("godotProjectName", (godotProjectName ?: "").take(160))
        put("remoteEndpoint", (remoteEndpoint ?: "").take(300))
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FsConversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workspaceId: String = "",
    val title: String = "",
    val pinned: Boolean = false,
    val providerId: String = "",
    val modelId: String = "",
    val summary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("workspaceId", workspaceId.take(128))
        put("title", title.take(200).ifBlank { "Conversation" })
        put("pinned", pinned)
        put("providerId", providerId.take(64).ifBlank { "gemini" })
        put("modelId", modelId.take(160).ifBlank { "gemini-4-hydrogen" })
        if (!summary.isNullOrBlank()) put("summary", summary.take(4000))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        put("workspaceId", workspaceId.take(128))
        put("title", title.take(200).ifBlank { "Conversation" })
        put("pinned", pinned)
        put("providerId", providerId.take(64).ifBlank { "gemini" })
        put("modelId", modelId.take(160).ifBlank { "gemini-4-hydrogen" })
        put("summary", (summary ?: "").take(4000))
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FsMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val content: String = "",
    val reasoningTrace: String? = null,
    val providerId: String = "",
    val modelId: String = "",
    val citationsJson: String? = null,
    val tokenCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("conversationId", conversationId.take(128))
        put("role", if (role in listOf("user", "assistant", "system")) role else "user")
        put("content", content.take(64000))
        if (!reasoningTrace.isNullOrBlank()) put("reasoningTrace", reasoningTrace.take(32000))
        put("providerId", providerId.take(64).ifBlank { "gemini" })
        put("modelId", modelId.take(160).ifBlank { "gemini-4-hydrogen" })
        if (!citationsJson.isNullOrBlank()) put("citationsJson", citationsJson.take(16000))
        put("tokenCount", tokenCount.coerceIn(0L, 10_000_000L))
        put("createdAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FsKnowledgeNode(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workspaceId: String = "",
    val kind: String = "FACT",
    val title: String = "",
    val body: String = "",
    val sourceOrigin: String = "",
    val verificationStatus: String = "PROPOSED",
    val tags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "workspaceId" to workspaceId.take(128),
        "kind" to if (kind in listOf("FACT", "CLAIM", "HYPOTHESIS", "EXPERIMENT", "DECISION", "DOCUMENT")) kind else "FACT",
        "title" to title.take(200).ifBlank { "Note" },
        "body" to body.take(32000),
        "sourceOrigin" to sourceOrigin.take(500).ifBlank { "User Entry" },
        "verificationStatus" to if (verificationStatus in listOf("OBSERVED", "PROPOSED", "VERIFIED", "REFUTED")) verificationStatus else "PROPOSED",
        "tags" to tags.take(20),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "workspaceId" to workspaceId.take(128),
        "kind" to if (kind in listOf("FACT", "CLAIM", "HYPOTHESIS", "EXPERIMENT", "DECISION", "DOCUMENT")) kind else "FACT",
        "title" to title.take(200).ifBlank { "Note" },
        "body" to body.take(32000),
        "sourceOrigin" to sourceOrigin.take(500).ifBlank { "User Entry" },
        "verificationStatus" to if (verificationStatus in listOf("OBSERVED", "PROPOSED", "VERIFIED", "REFUTED")) verificationStatus else "PROPOSED",
        "tags" to tags.take(20),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsWorkflow(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workspaceId: String = "",
    val name: String = "",
    val description: String? = null,
    val nodesJson: String = "[]",
    val edgesJson: String = "[]",
    val lastRunStatus: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("workspaceId", workspaceId.take(128))
        put("name", name.take(160).ifBlank { "Workflow" })
        if (!description.isNullOrBlank()) put("description", description.take(2000))
        put("nodesJson", nodesJson.take(64000))
        put("edgesJson", edgesJson.take(32000))
        if (!lastRunStatus.isNullOrBlank()) put("lastRunStatus", lastRunStatus.take(100))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        put("workspaceId", workspaceId.take(128))
        put("name", name.take(160).ifBlank { "Workflow" })
        put("description", (description ?: "").take(2000))
        put("nodesJson", nodesJson.take(64000))
        put("edgesJson", edgesJson.take(32000))
        put("lastRunStatus", (lastRunStatus ?: "IDLE").take(100))
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FsModelCollection(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String? = null,
    val modelIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("name", name.take(120).ifBlank { "Collection" })
        if (!description.isNullOrBlank()) put("description", description.take(1000))
        put("modelIds", modelIds.take(200))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        put("name", name.take(120).ifBlank { "Collection" })
        put("description", (description ?: "").take(1000))
        put("modelIds", modelIds.take(200))
        put("updatedAt", FieldValue.serverTimestamp())
    }
}
