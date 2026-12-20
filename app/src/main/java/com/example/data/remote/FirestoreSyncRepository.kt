package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.core.security.isFirebaseAvailable
import com.example.data.local.AioDatabase
import com.example.data.local.ConversationEntity
import com.example.data.local.KnowledgeNodeEntity
import com.example.data.local.MessageEntity
import com.example.data.local.ModelCollectionEntity
import com.example.data.local.WorkspaceEntity
import com.example.data.local.WorkflowEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

data class SyncCategoryBreakdown(
    val category: String,
    val pushed: Int = 0,
    val pulled: Int = 0,
    val updated: Int = 0
)

data class SyncReport(
    val uploadedCount: Int,
    val downloadedCount: Int,
    val updatedCount: Int = 0,
    val breakdown: List<SyncCategoryBreakdown> = emptyList(),
    val timestampMillis: Long = System.currentTimeMillis()
)

class FirestoreSyncRepository(
    private val context: Context?,
    private val localDb: AioDatabase,
    private val dbOverride: FirebaseFirestore? = null,
    private val authOverride: FirebaseAuth? = null
) {
    constructor(db: FirebaseFirestore, localDb: AioDatabase, auth: FirebaseAuth) : this(
        context = null,
        localDb = localDb,
        dbOverride = db,
        authOverride = auth
    )

    constructor(context: Context, localDb: AioDatabase) : this(
        context = context.applicationContext,
        localDb = localDb,
        dbOverride = null,
        authOverride = null
    )

    private fun resolveDb(): FirebaseFirestore? = dbOverride ?: context?.let { ctx ->
        if (!isFirebaseAvailable(ctx)) null
        else runCatching {
            val dbId = ctx.getString(R.string.firestore_database_id)
            require(dbId.isNotBlank()) { "Missing firestore_database_id resource" }
            FirebaseFirestore.getInstance(dbId)
        }.getOrNull()
    }

    private fun resolveAuth(): FirebaseAuth? = authOverride ?: context?.let { ctx ->
        if (!isFirebaseAvailable(ctx)) null
        else runCatching { Firebase.auth }.getOrNull()
    }

    private fun requireUserId(auth: FirebaseAuth): String {
        val uid = auth.currentUser?.uid
        require(!uid.isNullOrBlank()) { "Sign in with Google to synchronize with Firestore." }
        return uid
    }

    private val syncMutex = Mutex()

    suspend fun syncAll(): Result<SyncReport> = syncMutex.withLock {
        var currentPath = "users"
        try {
            val db = resolveDb() ?: return@withLock Result.failure(
                IllegalStateException("Cloud Sync is unavailable because Firebase is not configured in this build. Local workspace storage stays saved.")
            )
            val auth = resolveAuth() ?: return@withLock Result.failure(
                IllegalStateException("Cloud Sync authentication is unavailable because Firebase is not configured in this build.")
            )
            val uid = requireUserId(auth)
            val displayName = auth.currentUser?.displayName?.take(120)?.ifBlank { "AIO User" } ?: "AIO User"
            val email = auth.currentUser?.email?.trim()?.take(256).orEmpty()

            withTimeout(45_000L) {
                val userRef = db.collection("users").document(uid)
                currentPath = userRef.path
                val existingUser = withTimeout(10_000L) { userRef.get().await() }
                if (!existingUser.exists()) {
                    withTimeout(10_000L) {
                        userRef.set(
                            buildMap {
                                put("userId", uid)
                                put("displayName", displayName)
                                if (email.isNotBlank()) put("email", email)
                                put("createdAt", FieldValue.serverTimestamp())
                                put("updatedAt", FieldValue.serverTimestamp())
                            }
                        ).await()
                    }
                } else {
                    withTimeout(10_000L) {
                        userRef.update(
                            buildMap {
                                put("displayName", displayName)
                                if (email.isNotBlank()) put("email", email)
                                put("updatedAt", FieldValue.serverTimestamp())
                            }
                        ).await()
                    }
                }

            var uploaded = 0
            var downloaded = 0
            var updated = 0
            val skewToleranceMs = 2500L
            val breakdowns = mutableListOf<SyncCategoryBreakdown>()

            // 1. Workspaces (Bidirectional LWW)
            run {
                var pushed = 0
                var pulled = 0
                var merged = 0
                val localList = localDb.workspaceDao().observeAll().first()
                val localById = localList.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/workspaces"
                val remoteList = userRef.collection("workspaces").get().await()
                    .toObjects(FsWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val remoteById = remoteList.filter { it.id.isNotBlank() }.associateBy { it.id }

                localList.forEach { ws ->
                    val docId = sanitizeId(ws.id)
                    val ref = userRef.collection("workspaces").document(docId)
                    currentPath = ref.path
                    val remote = remoteById[docId]
                    val fsModel = FsWorkspace(
                        userId = uid,
                        name = ws.name,
                        description = ws.description,
                        systemInstructions = ws.systemInstructions,
                        godotProjectName = ws.projectTarget,
                        remoteEndpoint = ws.remoteEndpoint
                    )
                    if (remote == null) {
                        ref.set(fsModel.toCreateMap(uid)).await()
                        pushed++
                    } else {
                        val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                        if (ws.updatedAtMillis > remoteMs + skewToleranceMs) {
                            ref.update(fsModel.toUpdateMap()).await()
                            merged++
                        } else if (remoteMs > ws.updatedAtMillis + skewToleranceMs) {
                            localDb.workspaceDao().upsert(
                                ws.copy(
                                    name = remote.name.ifBlank { ws.name },
                                    description = remote.description,
                                    systemInstructions = remote.systemInstructions.orEmpty(),
                                    projectTarget = remote.godotProjectName.orEmpty(),
                                    remoteEndpoint = remote.remoteEndpoint.orEmpty(),
                                    updatedAtMillis = remoteMs
                                )
                            )
                            merged++
                        }
                    }
                }

                remoteList.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById) {
                        localDb.workspaceDao().upsert(
                            WorkspaceEntity(
                                id = fs.id,
                                name = fs.name,
                                description = fs.description,
                                systemInstructions = fs.systemInstructions.orEmpty(),
                                projectTarget = fs.godotProjectName.orEmpty(),
                                remoteEndpoint = fs.remoteEndpoint.orEmpty(),
                                createdAtMillis = fs.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                updatedAtMillis = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        )
                        pulled++
                    }
                }
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Workspaces", pushed, pulled, merged)
            }

            // 2. Conversations & Messages (Bidirectional LWW + incremental message merge)
            run {
                val pushedAtomic = java.util.concurrent.atomic.AtomicInteger(0)
                var pulled = 0
                val mergedAtomic = java.util.concurrent.atomic.AtomicInteger(0)
                val localConvos = localDb.conversationDao().observeAll().first()
                val localById = localConvos.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/conversations"
                val remoteConvos = userRef.collection("conversations").get().await()
                    .toObjects(FsConversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val remoteById = remoteConvos.filter { it.id.isNotBlank() }.associateBy { it.id }

                val msgCounts = java.util.concurrent.atomic.AtomicIntegerArray(2) // [pushed, pulled]
                localConvos.chunked(4).forEach { chunk ->
                    coroutineScope {
                        chunk.map { conv ->
                            async {
                                val convId = sanitizeId(conv.id)
                                val convRef = userRef.collection("conversations").document(convId)
                                val remote = remoteById[convId]
                                val fsModel = FsConversation(
                                    userId = uid,
                                    workspaceId = sanitizeId(conv.workspaceId),
                                    title = conv.title,
                                    pinned = conv.pinned,
                                    providerId = conv.providerId,
                                    modelId = conv.modelId,
                                    summary = conv.summary,
                                    boundProjectId = conv.boundProjectId,
                                    autoFallbackEnabled = conv.autoFallbackEnabled
                                )
                                if (remote == null) {
                                    convRef.set(fsModel.toCreateMap(uid)).await()
                                    pushedAtomic.incrementAndGet()
                                } else {
                                    val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                                    if (conv.updatedAtMillis > remoteMs + skewToleranceMs) {
                                        convRef.update(fsModel.toUpdateMap()).await()
                                        mergedAtomic.incrementAndGet()
                                    } else if (remoteMs > conv.updatedAtMillis + skewToleranceMs) {
                                        localDb.conversationDao().upsert(
                                            conv.copy(
                                                workspaceId = remote.workspaceId.ifBlank { conv.workspaceId },
                                                title = remote.title.ifBlank { conv.title },
                                                pinned = remote.pinned,
                                                providerId = remote.providerId.ifBlank { conv.providerId },
                                                modelId = remote.modelId.ifBlank { conv.modelId },
                                                summary = remote.summary.orEmpty(),
                                                boundProjectId = remote.boundProjectId.orEmpty(),
                                                autoFallbackEnabled = remote.autoFallbackEnabled,
                                                updatedAtMillis = remoteMs
                                            )
                                        )
                                        mergedAtomic.incrementAndGet()
                                    }
                                }

                                // Merge messages bidirectionally for this conversation
                                val localMsgs = localDb.messageDao().listByConversation(conv.id)
                                val localMsgIds = localMsgs.map { sanitizeId(it.id) }.toSet()
                                val remoteMsgs = withTimeout(10_000L) {
                                    convRef.collection("messages").get().await()
                                }
                                    .toObjects(FsMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                                val remoteMsgIds = remoteMsgs.map { it.id }.toSet()

                                localMsgs.forEach { msg ->
                                    val msgId = sanitizeId(msg.id)
                                    if (msgId !in remoteMsgIds) {
                                        val msgRef = convRef.collection("messages").document(msgId)
                                        msgRef.set(
                                            FsMessage(
                                                userId = uid,
                                                conversationId = convId,
                                                role = msg.role,
                                                content = msg.content,
                                                reasoningTrace = msg.reasoningTrace,
                                                providerId = msg.providerId,
                                                modelId = msg.modelId,
                                                actualModelUsed = msg.actualModelUsed.takeIf { it.isNotBlank() },
                                                switchNotice = msg.switchNotice.takeIf { it.isNotBlank() },
                                                citationsJson = msg.citationsJson,
                                                tokenCount = msg.tokenCount.toLong()
                                            ).toCreateMap(uid)
                                        ).await()
                                        msgCounts.incrementAndGet(0)
                                    }
                                }

                                remoteMsgs.forEach { m ->
                                    if (m.id.isNotBlank() && m.id !in localMsgIds) {
                                        localDb.messageDao().upsert(
                                            MessageEntity(
                                                id = m.id,
                                                conversationId = conv.id,
                                                role = m.role,
                                                content = m.content,
                                                reasoningTrace = m.reasoningTrace.orEmpty(),
                                                providerId = m.providerId,
                                                modelId = m.modelId,
                                                actualModelUsed = m.actualModelUsed.orEmpty(),
                                                switchNotice = m.switchNotice.orEmpty(),
                                                citationsJson = m.citationsJson ?: "[]",
                                                tokenCount = m.tokenCount.toInt(),
                                                createdAtMillis = m.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                                            )
                                        )
                                        msgCounts.incrementAndGet(1)
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                }
                var pushed = pushedAtomic.get() + msgCounts.get(0)
                pulled += msgCounts.get(1)
                val merged = mergedAtomic.get()

                remoteConvos.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById) {
                        localDb.conversationDao().upsert(
                            ConversationEntity(
                                id = fs.id,
                                workspaceId = fs.workspaceId,
                                title = fs.title,
                                pinned = fs.pinned,
                                providerId = fs.providerId,
                                modelId = fs.modelId,
                                summary = fs.summary.orEmpty(),
                                boundProjectId = fs.boundProjectId.orEmpty(),
                                autoFallbackEnabled = fs.autoFallbackEnabled,
                                createdAtMillis = fs.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                updatedAtMillis = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        )
                        pulled++
                        val remoteMsgs = userRef.collection("conversations").document(fs.id)
                            .collection("messages").get().await()
                            .toObjects(FsMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        remoteMsgs.forEach { m ->
                            if (m.id.isNotBlank()) {
                                localDb.messageDao().upsert(
                                    MessageEntity(
                                        id = m.id,
                                        conversationId = fs.id,
                                        role = m.role,
                                        content = m.content,
                                        reasoningTrace = m.reasoningTrace.orEmpty(),
                                        providerId = m.providerId,
                                        modelId = m.modelId,
                                        actualModelUsed = m.actualModelUsed.orEmpty(),
                                        switchNotice = m.switchNotice.orEmpty(),
                                        citationsJson = m.citationsJson ?: "[]",
                                        tokenCount = m.tokenCount.toInt(),
                                        createdAtMillis = m.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                                    )
                                )
                                pulled++
                            }
                        }
                    }
                }
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Threads & Messages", pushed, pulled, merged)
            }

            // 3. Knowledge Nodes (Bidirectional LWW)
            run {
                var pushed = 0
                var pulled = 0
                var merged = 0
                val localList = localDb.knowledgeDao().observeNodes().first()
                val localById = localList.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/knowledge"
                val remoteList = userRef.collection("knowledge").get().await()
                    .toObjects(FsKnowledgeNode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val remoteById = remoteList.filter { it.id.isNotBlank() }.associateBy { it.id }

                localList.forEach { node ->
                    val docId = sanitizeId(node.id)
                    val ref = userRef.collection("knowledge").document(docId)
                    currentPath = ref.path
                    val remote = remoteById[docId]
                    val fsModel = FsKnowledgeNode(
                        userId = uid,
                        workspaceId = sanitizeId(node.workspaceId),
                        kind = node.kind,
                        title = node.title,
                        body = node.body,
                        sourceOrigin = node.sourceOrigin,
                        verificationStatus = node.verificationStatus,
                        tags = node.tagsCsv.split(",").map { it.trim().take(64) }.filter { it.isNotEmpty() }.take(20)
                    )
                    if (remote == null) {
                        ref.set(fsModel.toCreateMap(uid)).await()
                        pushed++
                    } else {
                        val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                        if (node.updatedAtMillis > remoteMs + skewToleranceMs) {
                            ref.update(fsModel.toUpdateMap()).await()
                            merged++
                        } else if (remoteMs > node.updatedAtMillis + skewToleranceMs) {
                            localDb.knowledgeDao().upsertNode(
                                node.copy(
                                    workspaceId = remote.workspaceId.ifBlank { node.workspaceId },
                                    kind = remote.kind,
                                    title = remote.title.ifBlank { node.title },
                                    body = remote.body,
                                    sourceOrigin = remote.sourceOrigin.ifBlank { node.sourceOrigin },
                                    verificationStatus = remote.verificationStatus,
                                    tagsCsv = remote.tags.joinToString(","),
                                    updatedAtMillis = remoteMs
                                )
                            )
                            merged++
                        }
                    }
                }

                remoteList.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById) {
                        localDb.knowledgeDao().upsertNode(
                            KnowledgeNodeEntity(
                                id = fs.id,
                                workspaceId = fs.workspaceId,
                                kind = fs.kind,
                                title = fs.title,
                                body = fs.body,
                                sourceOrigin = fs.sourceOrigin,
                                verificationStatus = fs.verificationStatus,
                                tagsCsv = fs.tags.joinToString(","),
                                createdAtMillis = fs.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                updatedAtMillis = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        )
                        pulled++
                    }
                }
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Knowledge Graph", pushed, pulled, merged)
            }

            // 4. Workflows (Bidirectional LWW)
            run {
                var pushed = 0
                var pulled = 0
                var merged = 0
                val localList = localDb.workflowDao().observeAll().first()
                val localById = localList.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/workflows"
                val remoteList = userRef.collection("workflows").get().await()
                    .toObjects(FsWorkflow::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val remoteById = remoteList.filter { it.id.isNotBlank() }.associateBy { it.id }

                localList.forEach { wf ->
                    val docId = sanitizeId(wf.id)
                    val ref = userRef.collection("workflows").document(docId)
                    currentPath = ref.path
                    val remote = remoteById[docId]
                    val fsModel = FsWorkflow(
                        userId = uid,
                        workspaceId = sanitizeId(wf.workspaceId),
                        name = wf.name,
                        description = wf.description,
                        nodesJson = wf.nodesJson,
                        edgesJson = wf.edgesJson,
                        lastRunStatus = wf.lastRunStatus
                    )
                    if (remote == null) {
                        ref.set(fsModel.toCreateMap(uid)).await()
                        pushed++
                    } else {
                        val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                        if (wf.updatedAtMillis > remoteMs + skewToleranceMs) {
                            ref.update(fsModel.toUpdateMap()).await()
                            merged++
                        } else if (remoteMs > wf.updatedAtMillis + skewToleranceMs) {
                            localDb.workflowDao().upsert(
                                wf.copy(
                                    workspaceId = remote.workspaceId.ifBlank { wf.workspaceId },
                                    name = remote.name.ifBlank { wf.name },
                                    description = remote.description.orEmpty(),
                                    nodesJson = remote.nodesJson,
                                    edgesJson = remote.edgesJson,
                                    lastRunStatus = remote.lastRunStatus.orEmpty().ifBlank { wf.lastRunStatus },
                                    updatedAtMillis = remoteMs
                                )
                            )
                            merged++
                        }
                    }
                }

                remoteList.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById) {
                        localDb.workflowDao().upsert(
                            WorkflowEntity(
                                id = fs.id,
                                workspaceId = fs.workspaceId,
                                name = fs.name,
                                description = fs.description.orEmpty(),
                                nodesJson = fs.nodesJson,
                                edgesJson = fs.edgesJson,
                                lastRunStatus = fs.lastRunStatus.orEmpty().ifBlank { "READY" },
                                createdAtMillis = fs.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                updatedAtMillis = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        )
                        pulled++
                    }
                }
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Workflows", pushed, pulled, merged)
            }

            // 6. Model Collections (Bidirectional LWW)
            run {
                var pushed = 0
                var pulled = 0
                var merged = 0
                val localList = localDb.modelCatalogDao().observeCollections().first()
                val localById = localList.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/model_collections"
                val remoteList = userRef.collection("model_collections").get().await()
                    .toObjects(FsModelCollection::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val remoteById = remoteList.filter { it.id.isNotBlank() }.associateBy { it.id }

                localList.forEach { col ->
                    val docId = sanitizeId(col.id)
                    val ref = userRef.collection("model_collections").document(docId)
                    currentPath = ref.path
                    val remote = remoteById[docId]
                    val modelIdsList = col.modelIdsCsv.split(",").map { it.trim().take(160) }.filter { it.isNotEmpty() }.take(200)
                    val fsModel = FsModelCollection(
                        userId = uid,
                        name = col.name,
                        description = col.description,
                        modelIds = modelIdsList
                    )
                    if (remote == null) {
                        ref.set(fsModel.toCreateMap(uid)).await()
                        pushed++
                    } else {
                        val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                        if (col.updatedAtMillis > remoteMs + skewToleranceMs) {
                            ref.update(fsModel.toUpdateMap()).await()
                            merged++
                        } else if (remoteMs > col.updatedAtMillis + skewToleranceMs) {
                            localDb.modelCatalogDao().upsertCollection(
                                col.copy(
                                    name = remote.name.ifBlank { col.name },
                                    description = remote.description.orEmpty(),
                                    modelIdsCsv = remote.modelIds.joinToString(","),
                                    updatedAtMillis = remoteMs
                                )
                            )
                            merged++
                        }
                    }
                }

                remoteList.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById) {
                        localDb.modelCatalogDao().upsertCollection(
                            ModelCollectionEntity(
                                id = fs.id,
                                name = fs.name,
                                description = fs.description.orEmpty(),
                                modelIdsCsv = fs.modelIds.joinToString(","),
                                createdAtMillis = fs.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                updatedAtMillis = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        )
                        pulled++
                    }
                }
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Model Collections", pushed, pulled, merged)
            }

            Result.success(
                SyncReport(
                    uploadedCount = uploaded,
                    downloadedCount = downloaded,
                    updatedCount = updated,
                    breakdown = breakdowns,
                    timestampMillis = System.currentTimeMillis()
                )
            )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return cleaned.ifBlank { "item_${System.currentTimeMillis()}" }
    }
}
