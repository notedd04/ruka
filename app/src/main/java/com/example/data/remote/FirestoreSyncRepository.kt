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

import com.example.data.local.deleteConversationCascade
import com.example.data.local.deleteKnowledgeNodeCascade
import com.example.data.local.deleteWorkspaceCascade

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
    private val authOverride: FirebaseAuth? = null,
    private val tombstoneStore: CloudDeletionTombstoneStore? = context?.let { CloudDeletionTombstoneStore(it) }
) {
    constructor(db: FirebaseFirestore, localDb: AioDatabase, auth: FirebaseAuth) : this(
        context = null,
        localDb = localDb,
        dbOverride = db,
        authOverride = auth,
        tombstoneStore = null
    )

    constructor(
        context: Context,
        localDb: AioDatabase,
        tombstoneStore: CloudDeletionTombstoneStore = CloudDeletionTombstoneStore(context)
    ) : this(
        context = context.applicationContext,
        localDb = localDb,
        dbOverride = null,
        authOverride = null,
        tombstoneStore = tombstoneStore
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

            val userRef = db.collection("users").document(uid)
            currentPath = userRef.path
            val existingUser = withTimeout(12_000L) { userRef.get().await() }
            if (!existingUser.exists()) {
                withTimeout(12_000L) {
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
                withTimeout(12_000L) {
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
            val stepTimeoutMs = 15_000L
            val syncNow = System.currentTimeMillis()
            val breakdowns = mutableListOf<SyncCategoryBreakdown>()

            // 1. Workspaces (Bidirectional LWW + Tombstones)
            run {
                var pushed = 0
                var pulled = 0
                var merged = 0
                val colName = CloudDeletionTombstoneStore.COL_WORKSPACES
                val tombstones = tombstoneStore?.getTombstones(colName).orEmpty().toMutableMap()
                val lastSynced = tombstoneStore?.loadSyncedManifest(uid, colName).orEmpty()
                val nextManifest = mutableMapOf<String, Long>()

                val localList = localDb.workspaceDao().observeAll().first()
                val localById = localList.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/workspaces"
                val remoteList = withTimeout(stepTimeoutMs) {
                    userRef.collection("workspaces").get().await()
                        .toObjects(FsWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                val remoteById = remoteList.filter { it.id.isNotBlank() }.associateBy { it.id }

                // Process pending local deletion tombstones
                tombstones.forEach { (docId, deletedAt) ->
                    val localMatch = localById[docId]
                    if (localMatch != null && localMatch.updatedAtMillis > deletedAt) {
                        tombstoneStore?.clearTombstone(colName, docId)
                    } else {
                        val remote = remoteById[docId]
                        val remoteMs = remote?.updatedAt?.toDate()?.time ?: 0L
                        if (remote != null && remoteMs <= deletedAt + skewToleranceMs) {
                            withTimeout(10_000L) {
                                userRef.collection("workspaces").document(docId).delete().await()
                            }
                            tombstoneStore?.clearTombstone(colName, docId)
                            merged++
                        } else if (remote == null) {
                            tombstoneStore?.clearTombstone(colName, docId)
                        } else {
                            tombstoneStore?.clearTombstone(colName, docId)
                        }
                    }
                }

                localList.forEach { ws ->
                    val docId = sanitizeId(ws.id)
                    if (docId in tombstones && ws.updatedAtMillis <= (tombstones[docId] ?: 0L)) return@forEach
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
                        val prevSyncMs = lastSynced[docId]
                        if (prevSyncMs != null && ws.updatedAtMillis <= prevSyncMs + skewToleranceMs && localList.size > 1) {
                            localDb.deleteWorkspaceCascade(ws.id)
                            merged++
                        } else {
                            withTimeout(10_000L) { ref.set(fsModel.toCreateMap(uid)).await() }
                            nextManifest[docId] = syncNow
                            pushed++
                        }
                    } else {
                        val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                        if (ws.updatedAtMillis > remoteMs + skewToleranceMs) {
                            withTimeout(10_000L) { ref.update(fsModel.toUpdateMap()).await() }
                            nextManifest[docId] = maxOf(syncNow, ws.updatedAtMillis)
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
                            nextManifest[docId] = remoteMs
                            merged++
                        } else {
                            nextManifest[docId] = maxOf(remoteMs, ws.updatedAtMillis)
                        }
                    }
                }

                val activeTombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                remoteList.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById && fs.id !in activeTombstones) {
                        val remoteMs = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        localDb.workspaceDao().upsert(
                            WorkspaceEntity(
                                id = fs.id,
                                name = fs.name,
                                description = fs.description,
                                systemInstructions = fs.systemInstructions.orEmpty(),
                                projectTarget = fs.godotProjectName.orEmpty(),
                                remoteEndpoint = fs.remoteEndpoint.orEmpty(),
                                createdAtMillis = fs.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                updatedAtMillis = remoteMs
                            )
                        )
                        nextManifest[fs.id] = remoteMs
                        pulled++
                    }
                }
                tombstoneStore?.saveSyncedManifest(uid, colName, nextManifest)
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Workspaces", pushed, pulled, merged)
            }

            // 2. Conversations & Messages (Bidirectional LWW + Tombstones + Bounded Batches)
            run {
                val pushedAtomic = java.util.concurrent.atomic.AtomicInteger(0)
                var pulled = 0
                val mergedAtomic = java.util.concurrent.atomic.AtomicInteger(0)
                val colName = CloudDeletionTombstoneStore.COL_CONVERSATIONS
                val tombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                val lastSynced = tombstoneStore?.loadSyncedManifest(uid, colName).orEmpty()
                val nextManifest = java.util.concurrent.ConcurrentHashMap<String, Long>()

                val localConvos = localDb.conversationDao().observeAll().first()
                val localById = localConvos.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/conversations"
                val remoteConvos = withTimeout(stepTimeoutMs) {
                    userRef.collection("conversations").get().await()
                        .toObjects(FsConversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                val remoteById = remoteConvos.filter { it.id.isNotBlank() }.associateBy { it.id }

                // Delete tombstoned conversations + child messages remotely
                tombstones.forEach { (convId, deletedAt) ->
                    val localMatch = localById[convId]
                    if (localMatch != null && localMatch.updatedAtMillis > deletedAt) {
                        tombstoneStore?.clearTombstone(colName, convId)
                    } else {
                        val remote = remoteById[convId]
                        val remoteMs = remote?.updatedAt?.toDate()?.time ?: 0L
                        if (remote != null && remoteMs <= deletedAt + skewToleranceMs) {
                            val convRef = userRef.collection("conversations").document(convId)
                            deleteCollectionDocsBounded(convRef.collection("messages"))
                            withTimeout(10_000L) { convRef.delete().await() }
                            tombstoneStore?.clearTombstone(colName, convId)
                            mergedAtomic.incrementAndGet()
                        } else {
                            tombstoneStore?.clearTombstone(colName, convId)
                        }
                    }
                }

                val msgCounts = java.util.concurrent.atomic.AtomicIntegerArray(2) // [pushed, pulled]
                localConvos.chunked(4).forEach { chunk ->
                    coroutineScope {
                        chunk.map { conv ->
                            async {
                                val convId = sanitizeId(conv.id)
                                if (convId in tombstones && conv.updatedAtMillis <= (tombstones[convId] ?: 0L)) {
                                    return@async
                                }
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
                                    val prevSyncMs = lastSynced[convId]
                                    if (prevSyncMs != null && conv.updatedAtMillis <= prevSyncMs + skewToleranceMs) {
                                        localDb.deleteConversationCascade(conv.id)
                                        mergedAtomic.incrementAndGet()
                                        return@async
                                    }
                                    withTimeout(10_000L) { convRef.set(fsModel.toCreateMap(uid)).await() }
                                    nextManifest[convId] = syncNow
                                    pushedAtomic.incrementAndGet()
                                } else {
                                    val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                                    if (conv.updatedAtMillis > remoteMs + skewToleranceMs) {
                                        withTimeout(10_000L) { convRef.update(fsModel.toUpdateMap()).await() }
                                        nextManifest[convId] = maxOf(syncNow, conv.updatedAtMillis)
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
                                        nextManifest[convId] = remoteMs
                                        mergedAtomic.incrementAndGet()
                                    } else {
                                        nextManifest[convId] = maxOf(remoteMs, conv.updatedAtMillis)
                                    }
                                }

                                // Merge messages bidirectionally for this conversation
                                val localMsgs = localDb.messageDao().listByConversation(conv.id)
                                val localMsgIds = localMsgs.map { sanitizeId(it.id) }.toSet()
                                val remoteMsgs = withTimeout(12_000L) {
                                    convRef.collection("messages").get().await()
                                }
                                    .toObjects(FsMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                                val remoteMsgIds = remoteMsgs.map { it.id }.toSet()

                                localMsgs.filter { sanitizeId(it.id) !in remoteMsgIds }.chunked(10).forEach { msgBatch ->
                                    withTimeout(12_000L) {
                                        msgBatch.forEach { msg ->
                                            val msgId = sanitizeId(msg.id)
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

                val activeTombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                remoteConvos.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById && fs.id !in activeTombstones) {
                        val remoteMs = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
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
                                updatedAtMillis = remoteMs
                            )
                        )
                        nextManifest[fs.id] = remoteMs
                        pulled++
                        val remoteMsgs = withTimeout(12_000L) {
                            userRef.collection("conversations").document(fs.id)
                                .collection("messages").get().await()
                                .toObjects(FsMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }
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
                tombstoneStore?.saveSyncedManifest(uid, colName, nextManifest)
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Threads & Messages", pushed, pulled, merged)
            }

            // 3. Knowledge Nodes (Bidirectional LWW + Tombstones)
            run {
                var pushed = 0
                var pulled = 0
                var merged = 0
                val colName = CloudDeletionTombstoneStore.COL_KNOWLEDGE
                val tombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                val lastSynced = tombstoneStore?.loadSyncedManifest(uid, colName).orEmpty()
                val nextManifest = mutableMapOf<String, Long>()

                val localList = localDb.knowledgeDao().observeNodes().first()
                val localById = localList.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/knowledge"
                val remoteList = withTimeout(stepTimeoutMs) {
                    userRef.collection("knowledge").get().await()
                        .toObjects(FsKnowledgeNode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                val remoteById = remoteList.filter { it.id.isNotBlank() }.associateBy { it.id }

                tombstones.forEach { (docId, deletedAt) ->
                    val localMatch = localById[docId]
                    if (localMatch != null && localMatch.updatedAtMillis > deletedAt) {
                        tombstoneStore?.clearTombstone(colName, docId)
                    } else {
                        val remote = remoteById[docId]
                        val remoteMs = remote?.updatedAt?.toDate()?.time ?: 0L
                        if (remote != null && remoteMs <= deletedAt + skewToleranceMs) {
                            withTimeout(10_000L) {
                                userRef.collection("knowledge").document(docId).delete().await()
                            }
                            merged++
                        }
                        tombstoneStore?.clearTombstone(colName, docId)
                    }
                }

                localList.forEach { node ->
                    val docId = sanitizeId(node.id)
                    if (docId in tombstones && node.updatedAtMillis <= (tombstones[docId] ?: 0L)) return@forEach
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
                        val prevSyncMs = lastSynced[docId]
                        if (prevSyncMs != null && node.updatedAtMillis <= prevSyncMs + skewToleranceMs) {
                            localDb.deleteKnowledgeNodeCascade(node.id)
                            merged++
                        } else {
                            withTimeout(10_000L) { ref.set(fsModel.toCreateMap(uid)).await() }
                            nextManifest[docId] = syncNow
                            pushed++
                        }
                    } else {
                        val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                        if (node.updatedAtMillis > remoteMs + skewToleranceMs) {
                            withTimeout(10_000L) { ref.update(fsModel.toUpdateMap()).await() }
                            nextManifest[docId] = maxOf(syncNow, node.updatedAtMillis)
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
                            nextManifest[docId] = remoteMs
                            merged++
                        } else {
                            nextManifest[docId] = maxOf(remoteMs, node.updatedAtMillis)
                        }
                    }
                }

                val activeTombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                remoteList.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById && fs.id !in activeTombstones) {
                        val remoteMs = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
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
                                updatedAtMillis = remoteMs
                            )
                        )
                        nextManifest[fs.id] = remoteMs
                        pulled++
                    }
                }
                tombstoneStore?.saveSyncedManifest(uid, colName, nextManifest)
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Knowledge Graph", pushed, pulled, merged)
            }

            // 4. Workflows (Bidirectional LWW + Tombstones)
            run {
                var pushed = 0
                var pulled = 0
                var merged = 0
                val colName = CloudDeletionTombstoneStore.COL_WORKFLOWS
                val tombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                val lastSynced = tombstoneStore?.loadSyncedManifest(uid, colName).orEmpty()
                val nextManifest = mutableMapOf<String, Long>()

                val localList = localDb.workflowDao().observeAll().first()
                val localById = localList.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/workflows"
                val remoteList = withTimeout(stepTimeoutMs) {
                    userRef.collection("workflows").get().await()
                        .toObjects(FsWorkflow::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                val remoteById = remoteList.filter { it.id.isNotBlank() }.associateBy { it.id }

                tombstones.forEach { (docId, deletedAt) ->
                    val localMatch = localById[docId]
                    if (localMatch != null && localMatch.updatedAtMillis > deletedAt) {
                        tombstoneStore?.clearTombstone(colName, docId)
                    } else {
                        val remote = remoteById[docId]
                        val remoteMs = remote?.updatedAt?.toDate()?.time ?: 0L
                        if (remote != null && remoteMs <= deletedAt + skewToleranceMs) {
                            withTimeout(10_000L) {
                                userRef.collection("workflows").document(docId).delete().await()
                            }
                            merged++
                        }
                        tombstoneStore?.clearTombstone(colName, docId)
                    }
                }

                localList.forEach { wf ->
                    val docId = sanitizeId(wf.id)
                    if (docId in tombstones && wf.updatedAtMillis <= (tombstones[docId] ?: 0L)) return@forEach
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
                        val prevSyncMs = lastSynced[docId]
                        if (prevSyncMs != null && wf.updatedAtMillis <= prevSyncMs + skewToleranceMs) {
                            localDb.workflowDao().deleteById(wf.id)
                            merged++
                        } else {
                            withTimeout(10_000L) { ref.set(fsModel.toCreateMap(uid)).await() }
                            nextManifest[docId] = syncNow
                            pushed++
                        }
                    } else {
                        val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                        if (wf.updatedAtMillis > remoteMs + skewToleranceMs) {
                            withTimeout(10_000L) { ref.update(fsModel.toUpdateMap()).await() }
                            nextManifest[docId] = maxOf(syncNow, wf.updatedAtMillis)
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
                            nextManifest[docId] = remoteMs
                            merged++
                        } else {
                            nextManifest[docId] = maxOf(remoteMs, wf.updatedAtMillis)
                        }
                    }
                }

                val activeTombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                remoteList.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById && fs.id !in activeTombstones) {
                        val remoteMs = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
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
                                updatedAtMillis = remoteMs
                            )
                        )
                        nextManifest[fs.id] = remoteMs
                        pulled++
                    }
                }
                tombstoneStore?.saveSyncedManifest(uid, colName, nextManifest)
                uploaded += pushed
                downloaded += pulled
                updated += merged
                breakdowns += SyncCategoryBreakdown("Workflows", pushed, pulled, merged)
            }

            // 5. Model Collections (Bidirectional LWW + Tombstones)
            run {
                var pushed = 0
                var pulled = 0
                var merged = 0
                val colName = CloudDeletionTombstoneStore.COL_MODEL_COLLECTIONS
                val tombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                val lastSynced = tombstoneStore?.loadSyncedManifest(uid, colName).orEmpty()
                val nextManifest = mutableMapOf<String, Long>()

                val localList = localDb.modelCatalogDao().observeCollections().first()
                val localById = localList.associateBy { sanitizeId(it.id) }
                currentPath = "${userRef.path}/model_collections"
                val remoteList = withTimeout(stepTimeoutMs) {
                    userRef.collection("model_collections").get().await()
                        .toObjects(FsModelCollection::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                val remoteById = remoteList.filter { it.id.isNotBlank() }.associateBy { it.id }

                tombstones.forEach { (docId, deletedAt) ->
                    val localMatch = localById[docId]
                    if (localMatch != null && localMatch.updatedAtMillis > deletedAt) {
                        tombstoneStore?.clearTombstone(colName, docId)
                    } else {
                        val remote = remoteById[docId]
                        val remoteMs = remote?.updatedAt?.toDate()?.time ?: 0L
                        if (remote != null && remoteMs <= deletedAt + skewToleranceMs) {
                            withTimeout(10_000L) {
                                userRef.collection("model_collections").document(docId).delete().await()
                            }
                            merged++
                        }
                        tombstoneStore?.clearTombstone(colName, docId)
                    }
                }

                localList.forEach { col ->
                    val docId = sanitizeId(col.id)
                    if (docId in tombstones && col.updatedAtMillis <= (tombstones[docId] ?: 0L)) return@forEach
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
                        val prevSyncMs = lastSynced[docId]
                        if (prevSyncMs != null && col.updatedAtMillis <= prevSyncMs + skewToleranceMs) {
                            localDb.modelCatalogDao().deleteCollection(col.id)
                            merged++
                        } else {
                            withTimeout(10_000L) { ref.set(fsModel.toCreateMap(uid)).await() }
                            nextManifest[docId] = syncNow
                            pushed++
                        }
                    } else {
                        val remoteMs = remote.updatedAt?.toDate()?.time ?: 0L
                        if (col.updatedAtMillis > remoteMs + skewToleranceMs) {
                            withTimeout(10_000L) { ref.update(fsModel.toUpdateMap()).await() }
                            nextManifest[docId] = maxOf(syncNow, col.updatedAtMillis)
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
                            nextManifest[docId] = remoteMs
                            merged++
                        } else {
                            nextManifest[docId] = maxOf(remoteMs, col.updatedAtMillis)
                        }
                    }
                }

                val activeTombstones = tombstoneStore?.getTombstones(colName).orEmpty()
                remoteList.forEach { fs ->
                    if (fs.id.isNotBlank() && fs.id !in localById && fs.id !in activeTombstones) {
                        val remoteMs = fs.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        localDb.modelCatalogDao().upsertCollection(
                            ModelCollectionEntity(
                                id = fs.id,
                                name = fs.name,
                                description = fs.description.orEmpty(),
                                modelIdsCsv = fs.modelIds.joinToString(","),
                                createdAtMillis = fs.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                updatedAtMillis = remoteMs
                            )
                        )
                        nextManifest[fs.id] = remoteMs
                        pulled++
                    }
                }
                tombstoneStore?.saveSyncedManifest(uid, colName, nextManifest)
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    /**
     * Deletes the authenticated user's Firestore collections and root profile document.
     * Immutable audit logs (`events`, `build_checkpoints`) are skipped gracefully if rules forbid deletion.
     */
    suspend fun deleteAllUserCloudData(): Result<Unit> = syncMutex.withLock {
        val db = resolveDb() ?: return@withLock Result.success(Unit)
        val auth = resolveAuth() ?: return@withLock Result.success(Unit)
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return@withLock Result.success(Unit)
        return@withLock try {
            val userRef = db.collection("users").document(uid)
            val convSnap = withTimeout(12_000L) { userRef.collection("conversations").get().await() }
            convSnap.documents.forEach { convDoc ->
                deleteCollectionDocsBounded(convDoc.reference.collection("messages"))
                withTimeout(10_000L) { convDoc.reference.delete().await() }
            }
            val projSnap = withTimeout(12_000L) { userRef.collection("projects").get().await() }
            val deletableProjectSubs = listOf(
                "commands",
                "build_jobs",
                "code_indexes",
                "artifact_versions",
                "project_memories",
                "identity_assets"
            )
            projSnap.documents.forEach { projDoc ->
                deletableProjectSubs.forEach { sub ->
                    runCatching { deleteCollectionDocsBounded(projDoc.reference.collection(sub)) }
                }
                runCatching { withTimeout(10_000L) { projDoc.reference.delete().await() } }
            }
            listOf("workspaces", "knowledge", "workflows", "model_collections", "provider_cooldowns").forEach { col ->
                deleteCollectionDocsBounded(userRef.collection(col))
            }
            withTimeout(10_000L) { userRef.delete().await() }
            tombstoneStore?.clearAll()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }

    private suspend fun deleteCollectionDocsBounded(
        colRef: com.google.firebase.firestore.CollectionReference
    ) {
        val snap = withTimeout(12_000L) { colRef.get().await() }
        snap.documents.chunked(20).forEach { batchDocs ->
            withTimeout(12_000L) {
                coroutineScope {
                    batchDocs.map { doc ->
                        async { doc.reference.delete().await() }
                    }.awaitAll()
                }
            }
        }
    }

    private fun sanitizeId(raw: String): String =
        CloudDeletionTombstoneStore.sanitizeCloudId(raw)
}
