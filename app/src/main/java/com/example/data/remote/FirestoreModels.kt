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
    val boundProjectId: String? = null,
    val autoFallbackEnabled: Boolean = false,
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
        if (!boundProjectId.isNullOrBlank()) put("boundProjectId", boundProjectId.take(128))
        put("autoFallbackEnabled", autoFallbackEnabled)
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
        put("boundProjectId", (boundProjectId ?: "").take(128))
        put("autoFallbackEnabled", autoFallbackEnabled)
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
    val actualModelUsed: String? = null,
    val switchNotice: String? = null,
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
        if (!actualModelUsed.isNullOrBlank()) put("actualModelUsed", actualModelUsed.take(160))
        if (!switchNotice.isNullOrBlank()) put("switchNotice", switchNotice.take(300))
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

@Keep
@IgnoreExtraProperties
data class FsCloudProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val lastEventSeq: Long = 0L,
    val activeBuildJobId: String? = null,
    val activeVersionHash: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("name", name.take(160).ifBlank { "AIO Project" })
        put("lastEventSeq", lastEventSeq.coerceAtLeast(0L))
        if (!activeBuildJobId.isNullOrBlank()) put("activeBuildJobId", activeBuildJobId.take(128))
        if (!activeVersionHash.isNullOrBlank()) put("activeVersionHash", activeVersionHash.take(128))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FsSessionEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val seq: Long = 1L,
    val type: String = "",
    val payloadJson: String = "{}",
    val idempotencyKey: String = "",
    val actor: String = "cloud",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "projectId" to projectId.take(128),
        "seq" to seq.coerceAtLeast(1L),
        "type" to type.take(64).ifBlank { "BUILD_PHASE" },
        "payloadJson" to payloadJson.take(64000),
        "idempotencyKey" to idempotencyKey.take(128).ifBlank { "ev_${seq}" },
        "actor" to if (actor in listOf("cloud", "device", "runner")) actor else "cloud",
        "createdAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsClientCommand(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val clientCommandId: String = "",
    val commandType: String = "",
    val payloadJson: String = "{}",
    val baseVersionHash: String? = null,
    val status: String = "QUEUED",
    val assignedSeq: Long = 0L,
    val errorCode: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("projectId", projectId.take(128))
        put("clientCommandId", clientCommandId.take(128))
        put("commandType", commandType.take(64))
        put("payloadJson", payloadJson.take(64000))
        if (!baseVersionHash.isNullOrBlank()) put("baseVersionHash", baseVersionHash.take(128))
        put("status", if (status in listOf("QUEUED", "RUNNING", "APPLIED", "CONFLICT_STALE", "FAILED", "CANCELLED")) status else "QUEUED")
        put("assignedSeq", assignedSeq.coerceAtLeast(0L))
        if (!errorCode.isNullOrBlank()) put("errorCode", errorCode.take(128))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FsBuildJob(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val status: String = "BUILD",
    val currentPhase: String = "BUILD",
    val roadmapStep: String? = null,
    val focusingOn: String = "Preparing build",
    val progressPercent: Long = 0L,
    val checkpointSeq: Long = 0L,
    val issueCount: Long = 0L,
    val activeVersionHash: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("projectId", projectId.take(128))
        put("status", status)
        put("currentPhase", currentPhase.take(64).ifBlank { "BUILD" })
        if (!roadmapStep.isNullOrBlank()) put("roadmapStep", roadmapStep.take(200))
        put("focusingOn", focusingOn.take(240).ifBlank { "Active step" })
        put("progressPercent", progressPercent.coerceIn(0L, 100L))
        put("checkpointSeq", checkpointSeq.coerceAtLeast(0L))
        put("issueCount", issueCount.coerceIn(0L, 10000L))
        if (!activeVersionHash.isNullOrBlank()) put("activeVersionHash", activeVersionHash.take(128))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FsBuildCheckpoint(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val jobId: String = "",
    val seq: Long = 0L,
    val phase: String = "",
    val focusingOn: String = "",
    val snapshotJson: String = "{}",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsCodeIndexDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val filePath: String = "",
    val fileHash: String = "",
    val indexVersion: Long = 2L,
    val coveragePercent: Long = 100L,
    val indexJson: String = "{}",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsArtifactVersion(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val versionHash: String = "",
    val parentHash: String? = null,
    val entryPath: String = "",
    val summary: String = "",
    val isApproved: Boolean = false,
    val verificationPassed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsProjectMemoryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val constitutionMd: String = "",
    val memoryMd: String = "",
    val featureContractJson: String = "{}",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsIdentityAssetDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val appName: String = "",
    val tagline: String? = null,
    val packageName: String? = null,
    val iconSvg: String = "",
    val paletteJson: String = "{}",
    val identityHash: String = "",
    val locked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsProviderCooldownDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val cooldownKey: String = "",
    val providerId: String = "",
    val modelId: String = "",
    val accountKeyHash: String = "",
    val reason: String = "",
    val statusCode: Long = 429L,
    val sourceHeader: String = "",
    val retryAfterMillis: Long = 0L,
    val resetAtMillis: Long = 0L,
    val fallbackProviderId: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

