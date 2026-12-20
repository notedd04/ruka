package com.example.data.remote

import android.content.Context
import androidx.room.withTransaction
import com.example.R
import com.example.core.security.isFirebaseAvailable
import com.example.data.local.AioDatabase
import com.example.data.local.CodeIndexCacheEntity
import com.example.data.local.DraftBuildEntity
import com.example.data.local.EventCacheEntity
import com.example.data.local.OutboxCommandEntity
import com.example.data.local.ProviderCooldownEntity
import com.example.data.local.SyncCursorEntity
import com.example.data.local.buildCooldownKey
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

data class DeltaSyncOutcome(
    val projectId: String,
    val appliedEvents: Int = 0,
    val recoveredFromSnapshot: Boolean = false,
    val flushedCommands: Int = 0,
    val staleConflicts: Int = 0,
    val lastAppliedSeq: Long = 0L
)

/**
 * Cloud-First Authoritative Runtime Sync Client (TRD v22 Tickets 1 & 2).
 *
 * Architectural rules:
 * - Cloud (`Firestore` + Codespace/Actions runner) owns project history, checkpoints, indexes,
 *   and build phase state.
 * - Device NEVER uploads full local SQLite/workspace dumps to overwrite cloud state.
 * - Device submits only idempotent commands via `outbox_commands` and pulls authoritative deltas
 *   via `afterSeq`, enforcing monotonic sequence contiguity & automatic snapshot recovery on gaps.
 */
class CloudRuntimeSyncRepository(
    private val context: Context?,
    private val localDb: AioDatabase,
    private val dbOverride: FirebaseFirestore? = null,
    private val authOverride: FirebaseAuth? = null
) {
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

    fun observeCursor(projectId: String): Flow<SyncCursorEntity?> =
        localDb.syncCursorDao().observe(sanitizeId(projectId))

    fun observeProjectEvents(projectId: String, limit: Int = 80): Flow<List<EventCacheEntity>> =
        localDb.eventCacheDao().observeRecent(sanitizeId(projectId), limit)

    fun observeActiveCooldowns(): Flow<List<ProviderCooldownEntity>> =
        localDb.providerCooldownDao().observeActive()

    /**
     * Queues a command in Room `outbox_commands` first (safe offline / process-death durable)
     * and attempts an immediate flush to Firestore if online & signed in.
     */
    suspend fun enqueueCommand(
        projectId: String,
        commandType: String,
        payloadJson: String,
        baseVersionHash: String = "",
        clientCommandId: String = "cmd_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    ): OutboxCommandEntity {
        val cleanProjectId = sanitizeId(projectId)
        val cmd = OutboxCommandEntity(
            clientCommandId = sanitizeId(clientCommandId),
            projectId = cleanProjectId,
            commandType = commandType.trim().take(64),
            payloadJson = payloadJson.take(64000),
            baseVersionHash = baseVersionHash.trim().take(128),
            status = "PENDING",
            retryCount = 0,
            errorCode = "",
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis()
        )
        localDb.outboxCommandDao().enqueue(cmd)
        runCatching { flushOutbox(cleanProjectId) }
        return cmd
    }

    /**
     * Checks optimistic concurrency hash for `APPLY_PATCH` commands; returns `409_STALE_HASH` when
     * the device's `baseVersionHash` differs from the cloud/authoritative hash.
     */
    fun validatePatchCommandFreshness(
        commandType: String,
        baseVersionHash: String,
        authoritativeHash: String
    ): String? {
        if (!commandType.equals("APPLY_PATCH", ignoreCase = true)) return null
        if (baseVersionHash.isBlank() || authoritativeHash.isBlank()) return null
        return if (baseVersionHash != authoritativeHash) "409_STALE_HASH" else null
    }

    suspend fun flushAllPendingOutbox(): DeltaSyncOutcome {
        val pending = localDb.outboxCommandDao().listPendingAll()
        if (pending.isEmpty()) return DeltaSyncOutcome(projectId = "")
        var flushed = 0
        var stale = 0
        val projects = pending.map { it.projectId }.distinct()
        projects.forEach { pid ->
            val outcome = flushOutbox(pid)
            flushed += outcome.flushedCommands
            stale += outcome.staleConflicts
        }
        return DeltaSyncOutcome(
            projectId = projects.firstOrNull().orEmpty(),
            flushedCommands = flushed,
            staleConflicts = stale
        )
    }

    suspend fun flushOutbox(projectId: String): DeltaSyncOutcome {
        val cleanProjectId = sanitizeId(projectId)
        val db = resolveDb() ?: return DeltaSyncOutcome(projectId = cleanProjectId)
        val uid = resolveAuth()?.currentUser?.uid ?: return DeltaSyncOutcome(projectId = cleanProjectId)
        val pending = localDb.outboxCommandDao().listPendingForProject(cleanProjectId)
        if (pending.isEmpty()) return DeltaSyncOutcome(projectId = cleanProjectId)

        var flushed = 0
        var staleConflicts = 0
        val projRef = db.collection("users").document(uid).collection("projects").document(cleanProjectId)

        try {
            withTimeout(12_000L) {
                val projSnap = projRef.get().await()
                val remoteProject = if (projSnap.exists()) {
                    projSnap.toObject(FsCloudProject::class.java)
                } else {
                    val initProj = FsCloudProject(
                        id = cleanProjectId,
                        userId = uid,
                        name = cleanProjectId,
                        lastEventSeq = 0L
                    )
                    projRef.set(initProj.toCreateMap(uid)).await()
                    initProj
                }
            var remoteHash = remoteProject?.activeVersionHash.orEmpty()
            if (remoteHash.isBlank()) {
                remoteHash = localDb.syncCursorDao().get(cleanProjectId)?.lastSnapshotHash.orEmpty()
            }

            pending.forEach { cmd ->
                val conflict = validatePatchCommandFreshness(
                    commandType = cmd.commandType,
                    baseVersionHash = cmd.baseVersionHash,
                    authoritativeHash = remoteHash
                )
                val cmdRef = projRef.collection("commands").document(cmd.clientCommandId)
                if (conflict != null) {
                    val staleDoc = FsClientCommand(
                        userId = uid,
                        projectId = cleanProjectId,
                        clientCommandId = cmd.clientCommandId,
                        commandType = cmd.commandType,
                        payloadJson = cmd.payloadJson,
                        baseVersionHash = cmd.baseVersionHash,
                        status = "CONFLICT_STALE",
                        assignedSeq = 0L,
                        errorCode = conflict
                    )
                    if (!cmdRef.get().await().exists()) {
                        cmdRef.set(staleDoc.toCreateMap(uid)).await()
                    } else {
                        cmdRef.update(
                            mapOf(
                                "status" to "CONFLICT_STALE",
                                "errorCode" to conflict,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    localDb.outboxCommandDao().updateStatus(
                        id = cmd.clientCommandId,
                        status = "CONFLICT_STALE",
                        errorCode = conflict,
                        retryInc = 1
                    )
                    staleConflicts++
                } else {
                    val existingCmd = cmdRef.get().await()
                    if (!existingCmd.exists()) {
                        cmdRef.set(
                            FsClientCommand(
                                userId = uid,
                                projectId = cleanProjectId,
                                clientCommandId = cmd.clientCommandId,
                                commandType = cmd.commandType,
                                payloadJson = cmd.payloadJson,
                                baseVersionHash = cmd.baseVersionHash.takeIf { it.isNotBlank() },
                                status = "QUEUED",
                                assignedSeq = 0L
                            ).toCreateMap(uid)
                        ).await()
                    }
                    localDb.outboxCommandDao().updateStatus(
                        id = cmd.clientCommandId,
                        status = "APPLIED",
                        errorCode = "",
                        retryInc = 0
                    )
                    flushed++
                }
            }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, projRef.path)
            pending.forEach { cmd ->
                localDb.outboxCommandDao().updateStatus(
                    id = cmd.clientCommandId,
                    status = "FAILED",
                    errorCode = e.message?.take(64) ?: "NETWORK_ERROR",
                    retryInc = 1
                )
            }
        }
        return DeltaSyncOutcome(
            projectId = cleanProjectId,
            flushedCommands = flushed,
            staleConflicts = staleConflicts
        )
    }

    /**
     * Pulls only events with `seq > cursor.lastAppliedSeq`. Detects sequence gaps (`first.seq > cursor + 1`)
     * and invokes [recoverFromSnapshot] before applying deltas atomically in Room.
     */
    suspend fun pullEvents(projectId: String): DeltaSyncOutcome {
        val cleanProjectId = sanitizeId(projectId)
        val db = resolveDb() ?: return DeltaSyncOutcome(projectId = cleanProjectId)
        val uid = resolveAuth()?.currentUser?.uid ?: return DeltaSyncOutcome(projectId = cleanProjectId)

        val projRef = db.collection("users").document(uid).collection("projects").document(cleanProjectId)
        val existingCursor = localDb.syncCursorDao().get(cleanProjectId) ?: SyncCursorEntity(projectId = cleanProjectId)

        return try {
            val remoteEvents = withTimeout(10_000L) {
                projRef.collection("events")
                    .whereGreaterThan("seq", existingCursor.lastAppliedSeq)
                    .orderBy("seq", Query.Direction.ASCENDING)
                    .limit(200)
                    .get()
                    .await()
            }
                .toObjects(FsSessionEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .map { fs ->
                    EventCacheEntity(
                        id = fs.id.ifBlank { "${cleanProjectId}_seq_${fs.seq}" },
                        projectId = cleanProjectId,
                        seq = fs.seq,
                        type = fs.type,
                        payloadJson = fs.payloadJson,
                        idempotencyKey = fs.idempotencyKey,
                        actor = fs.actor,
                        applied = true,
                        createdAtMillis = fs.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }

            var recovered = false
            val firstSeq = remoteEvents.firstOrNull()?.seq
            if (firstSeq != null && firstSeq > existingCursor.lastAppliedSeq + 1L) {
                recoverFromSnapshot(cleanProjectId)
                recovered = true
            } else if (remoteEvents.isEmpty()) {
                // Also pull active build job / cooldowns silently when reconnecting
                pullLatestBuildJobAndCooldowns(uid, cleanProjectId, db)
            }

            val appliedCount = applyEventsLocally(cleanProjectId, remoteEvents)
            val updatedSeq = localDb.syncCursorDao().get(cleanProjectId)?.lastAppliedSeq ?: existingCursor.lastAppliedSeq
            DeltaSyncOutcome(
                projectId = cleanProjectId,
                appliedEvents = appliedCount,
                recoveredFromSnapshot = recovered,
                lastAppliedSeq = updatedSeq
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "${projRef.path}/events")
            DeltaSyncOutcome(projectId = cleanProjectId, lastAppliedSeq = existingCursor.lastAppliedSeq)
        }
    }

    /**
     * Authoritative snapshot recovery when sequence gap or cold crash recovery happens.
     */
    suspend fun recoverFromSnapshot(projectId: String): Boolean {
        val cleanProjectId = sanitizeId(projectId)
        val db = resolveDb() ?: return false
        val uid = resolveAuth()?.currentUser?.uid ?: return false
        val projRef = db.collection("users").document(uid).collection("projects").document(cleanProjectId)

        return try {
            val (proj, latestJob, indexes) = withTimeout(12_000L) {
                val p = projRef.get().await().toObject(FsCloudProject::class.java)
                val jobs = projRef.collection("build_jobs")
                    .orderBy("updatedAt", Query.Direction.DESCENDING)
                    .limit(1)
                    .get()
                    .await()
                    .toObjects(FsBuildJob::class.java)
                val idxs = projRef.collection("code_indexes")
                    .get()
                    .await()
                    .toObjects(FsCodeIndexDoc::class.java)
                Triple(p, jobs.firstOrNull(), idxs)
            }

            localDb.withTransaction {
                val cur = localDb.syncCursorDao().get(cleanProjectId) ?: SyncCursorEntity(projectId = cleanProjectId)
                val targetSeq = maxOf(cur.lastAppliedSeq, proj?.lastEventSeq ?: 0L, latestJob?.checkpointSeq ?: 0L)
                localDb.syncCursorDao().upsert(
                    cur.copy(
                        lastAppliedSeq = targetSeq,
                        lastSnapshotHash = latestJob?.activeVersionHash ?: proj?.activeVersionHash ?: cur.lastSnapshotHash,
                        activeBuildJobId = latestJob?.id ?: proj?.activeBuildJobId ?: cur.activeBuildJobId,
                        activeBuildPhase = latestJob?.status ?: cur.activeBuildPhase,
                        focusingOn = latestJob?.focusingOn ?: cur.focusingOn,
                        issueCount = latestJob?.issueCount?.toInt() ?: cur.issueCount,
                        progressPercent = latestJob?.progressPercent?.toInt() ?: cur.progressPercent,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                indexes.forEach { idx ->
                    if (idx.filePath.isNotBlank()) {
                        localDb.codeIndexCacheDao().upsert(
                            CodeIndexCacheEntity(
                                cacheKey = "${cleanProjectId}::${idx.filePath}",
                                projectId = cleanProjectId,
                                filePath = idx.filePath,
                                fileHash = idx.fileHash,
                                indexVersion = idx.indexVersion.toInt(),
                                coveragePercent = idx.coveragePercent.toInt(),
                                indexJson = idx.indexJson,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
            pullLatestBuildJobAndCooldowns(uid, cleanProjectId, db)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, projRef.path)
            false
        }
    }

    private suspend fun pullLatestBuildJobAndCooldowns(
        uid: String,
        cleanProjectId: String,
        db: FirebaseFirestore
    ) {
        val now = System.currentTimeMillis()
        runCatching { localDb.providerCooldownDao().clearExpired(now) }
        runCatching {
            val cooldowns = withTimeout(8_000L) {
                db.collection("users").document(uid)
                    .collection("provider_cooldowns")
                    .get()
                    .await()
            }
                .toObjects(FsProviderCooldownDoc::class.java)
            cooldowns.forEach { cd ->
                if (cd.providerId.isNotBlank() && cd.resetAtMillis > now) {
                    val resolvedKey = cd.cooldownKey.ifBlank {
                        buildCooldownKey(cd.providerId, cd.modelId, cd.accountKeyHash)
                    }
                    localDb.providerCooldownDao().upsert(
                        ProviderCooldownEntity(
                            cooldownKey = resolvedKey,
                            providerId = cd.providerId,
                            modelId = cd.modelId,
                            accountKeyHash = cd.accountKeyHash,
                            reason = cd.reason,
                            statusCode = cd.statusCode.toInt().takeIf { it in 100..599 } ?: 429,
                            sourceHeader = cd.sourceHeader,
                            retryAfterMillis = cd.retryAfterMillis,
                            resetAtMillis = cd.resetAtMillis,
                            fallbackProviderId = cd.fallbackProviderId.orEmpty(),
                            updatedAtMillis = now
                        )
                    )
                }
            }
        }
    }

    /**
     * Applies authoritative ordered event deltas inside a single Room transaction.
     * Guarantees idempotency by skipping `seq <= lastAppliedSeq` or duplicate `idempotencyKey`.
     */
    suspend fun applyEventsLocally(projectId: String, events: List<EventCacheEntity>): Int {
        if (events.isEmpty()) return 0
        val cleanProjectId = sanitizeId(projectId)
        val sorted = events.sortedBy { it.seq }
        var appliedCount = 0

        localDb.withTransaction {
            var cursor = localDb.syncCursorDao().get(cleanProjectId) ?: SyncCursorEntity(projectId = cleanProjectId)

            sorted.forEach { ev ->
                if (ev.seq <= cursor.lastAppliedSeq) return@forEach
                if (ev.idempotencyKey.isNotBlank() &&
                    localDb.eventCacheDao().existsByIdempotencyKey(cleanProjectId, ev.idempotencyKey)
                ) {
                    return@forEach
                }

                val inserted = localDb.eventCacheDao().insertIgnore(ev.copy(projectId = cleanProjectId, applied = true))
                if (inserted == -1L) return@forEach

                val payload = runCatching { JSONObject(ev.payloadJson) }.getOrNull() ?: JSONObject()
                when (ev.type) {
                    "BUILD_PHASE", "ROADMAP_STEP", "VERIFICATION_RESULT" -> {
                        val status = payload.optString("status").ifBlank {
                            payload.optString("phase").ifBlank { cursor.activeBuildPhase }
                        }
                        val focusing = payload.optString("focusingOn").ifBlank { cursor.focusingOn }
                        val issueCount = if (payload.has("issueCount")) payload.optInt("issueCount", 0) else cursor.issueCount
                        val rawPct = if (payload.has("progressPercent")) payload.optInt("progressPercent", cursor.progressPercent) else cursor.progressPercent
                        val cleanPct = if (status == "VERIFY_FAILED" || issueCount > 0) minOf(rawPct, 95) else rawPct
                        val verHash = payload.optString("versionHash").ifBlank { cursor.lastSnapshotHash }

                        cursor = cursor.copy(
                            activeBuildJobId = payload.optString("jobId").ifBlank { cursor.activeBuildJobId },
                            activeBuildPhase = status,
                            focusingOn = if (issueCount > 0 && status == "VERIFY_FAILED") "Verify Failed — $issueCount issues" else focusing,
                            issueCount = issueCount,
                            progressPercent = cleanPct,
                            lastSnapshotHash = verHash
                        )
                    }
                    "CODE_INDEX_UPDATED" -> {
                        val filePath = payload.optString("filePath")
                        val fileHash = payload.optString("fileHash")
                        val indexJson = payload.optString("indexJson", "{}")
                        if (filePath.isNotBlank()) {
                            localDb.codeIndexCacheDao().upsert(
                                CodeIndexCacheEntity(
                                    cacheKey = "${cleanProjectId}::${filePath}",
                                    projectId = cleanProjectId,
                                    filePath = filePath,
                                    fileHash = fileHash,
                                    indexVersion = payload.optInt("indexVersion", 2),
                                    coveragePercent = payload.optInt("coveragePercent", 100),
                                    indexJson = indexJson,
                                    updatedAtMillis = ev.createdAtMillis
                                )
                            )
                        }
                    }
                    "PATCH_APPLIED" -> {
                        val newHash = payload.optString("newHash")
                        if (newHash.isNotBlank()) {
                            cursor = cursor.copy(lastSnapshotHash = newHash)
                        }
                    }
                    "DRAFT_ARTIFACT" -> {
                        val draftId = payload.optString("draftId").ifBlank { "draft_${ev.seq}" }
                        localDb.draftBuildDao().upsert(
                            DraftBuildEntity(
                                id = draftId,
                                workspaceId = payload.optString("workspaceId", "ws_ark_studio"),
                                projectId = cleanProjectId,
                                title = payload.optString("title", "Draft Build"),
                                creationType = payload.optString("creationType", "APP"),
                                status = payload.optString("status", "DRAFT"),
                                entryPath = payload.optString("entryPath", "index.html"),
                                rawSource = payload.optString("rawSource", ""),
                                versionHash = payload.optString("versionHash", ""),
                                issueCount = payload.optInt("issueCount", 0),
                                linkedCreationId = payload.optString("linkedCreationId", ""),
                                createdAtMillis = ev.createdAtMillis,
                                updatedAtMillis = ev.createdAtMillis
                            )
                        )
                    }
                }
                cursor = cursor.copy(
                    lastAppliedSeq = maxOf(cursor.lastAppliedSeq, ev.seq),
                    updatedAtMillis = System.currentTimeMillis()
                )
                appliedCount++
            }
            localDb.syncCursorDao().upsert(cursor)
        }
        return appliedCount
    }

    private val buildProgressMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Records an authoritative build phase transition + checkpoint + event in cloud & Room mirror.
     */
    suspend fun recordBuildProgress(
        projectId: String,
        jobId: String,
        status: String,
        currentPhase: String,
        focusingOn: String,
        progressPercent: Int,
        issueCount: Int = 0,
        activeVersionHash: String = ""
    ) {
        val cleanProjectId = sanitizeId(projectId)
        val cleanJobId = sanitizeId(jobId)
        val canonicalStatus = normalizeBuildJobStatus(status)
        val normalizedPct = if (canonicalStatus == "VERIFY_FAILED" || issueCount > 0) progressPercent.coerceAtMost(95) else progressPercent.coerceIn(0, 100)
        val normalizedFocus = if (canonicalStatus == "VERIFY_FAILED" && issueCount > 0) {
            "Verify Failed — $issueCount ${if (issueCount == 1) "issue" else "issues"}"
        } else {
            focusingOn.take(240)
        }

        val currentSeq = buildProgressMutex.lock().let {
            try {
                val seq = (localDb.syncCursorDao().get(cleanProjectId)?.lastAppliedSeq ?: 0L) + 1L
                val payload = JSONObject().apply {
                    put("jobId", cleanJobId)
                    put("status", canonicalStatus)
                    put("phase", currentPhase)
                    put("focusingOn", normalizedFocus)
                    put("progressPercent", normalizedPct)
                    put("issueCount", issueCount)
                    if (activeVersionHash.isNotBlank()) put("versionHash", activeVersionHash)
                }.toString()

                applyEventsLocally(
                    projectId = cleanProjectId,
                    events = listOf(
                        EventCacheEntity(
                            id = "${cleanProjectId}_ev_${seq}",
                            projectId = cleanProjectId,
                            seq = seq,
                            type = "BUILD_PHASE",
                            payloadJson = payload,
                            idempotencyKey = "${cleanJobId}_${canonicalStatus}_${seq}",
                            actor = "cloud",
                            applied = true,
                            createdAtMillis = System.currentTimeMillis()
                        )
                    )
                )
                seq
            } finally {
                buildProgressMutex.unlock()
            }
        }

        val payload = JSONObject().apply {
            put("jobId", cleanJobId)
            put("status", canonicalStatus)
            put("phase", currentPhase)
            put("focusingOn", normalizedFocus)
            put("progressPercent", normalizedPct)
            put("issueCount", issueCount)
            if (activeVersionHash.isNotBlank()) put("versionHash", activeVersionHash)
        }.toString()

        val db = resolveDb() ?: return
        val uid = resolveAuth()?.currentUser?.uid ?: return
        runCatching {
            withTimeout(8_000L) {
            val projRef = db.collection("users").document(uid).collection("projects").document(cleanProjectId)
            val projSnap = projRef.get().await()
            if (!projSnap.exists()) {
                projRef.set(
                    FsCloudProject(
                        userId = uid,
                        name = cleanProjectId,
                        lastEventSeq = currentSeq,
                        activeBuildJobId = cleanJobId,
                        activeVersionHash = activeVersionHash.takeIf { it.isNotBlank() }
                    ).toCreateMap(uid)
                ).await()
            } else {
                projRef.update(
                    buildMap<String, Any> {
                        put("lastEventSeq", currentSeq)
                        put("activeBuildJobId", cleanJobId)
                        if (activeVersionHash.isNotBlank()) put("activeVersionHash", activeVersionHash)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                ).await()
            }

            val jobRef = projRef.collection("build_jobs").document(cleanJobId)
            val jobExists = jobRef.get().await().exists()
            if (!jobExists) {
                jobRef.set(
                    FsBuildJob(
                        userId = uid,
                        projectId = cleanProjectId,
                        status = canonicalStatus,
                        currentPhase = currentPhase,
                        focusingOn = normalizedFocus,
                        progressPercent = normalizedPct.toLong(),
                        checkpointSeq = currentSeq,
                        issueCount = issueCount.toLong(),
                        activeVersionHash = activeVersionHash.takeIf { it.isNotBlank() }
                    ).toCreateMap(uid)
                ).await()
            } else {
                jobRef.update(
                    buildMap<String, Any> {
                        put("status", canonicalStatus)
                        put("currentPhase", currentPhase)
                        put("focusingOn", normalizedFocus)
                        put("progressPercent", normalizedPct.toLong())
                        put("checkpointSeq", currentSeq)
                        put("issueCount", issueCount.toLong())
                        if (activeVersionHash.isNotBlank()) put("activeVersionHash", activeVersionHash)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                ).await()
            }

            projRef.collection("events").document("ev_$currentSeq").set(
                FsSessionEvent(
                    userId = uid,
                    projectId = cleanProjectId,
                    seq = currentSeq,
                    type = "BUILD_PHASE",
                    payloadJson = payload,
                    idempotencyKey = "${cleanJobId}_${canonicalStatus}_${currentSeq}",
                    actor = "cloud"
                ).toCreateMap(uid)
            ).await()
            }
        }.onFailure { e ->
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/projects/$cleanProjectId")
        }
    }

    internal fun normalizeBuildJobStatus(rawStatus: String): String = when (rawStatus.trim().uppercase()) {
        "RUNNING", "BUILDING" -> "BUILD"
        "VERIFIED", "DONE", "SUCCESS" -> "COMPLETED"
        "SCOPE", "VISUAL", "ROADMAP", "BUILD", "VERIFY", "COMPLETED", "VERIFY_FAILED", "CANCELLED" ->
            rawStatus.trim().uppercase()
        else -> "BUILD"
    }

    suspend fun saveProviderCooldown(
        providerId: String,
        modelId: String = "",
        accountKeyHash: String = "",
        reason: String,
        retryAfterMillis: Long,
        statusCode: Int = 429,
        sourceHeader: String = "",
        fallbackProviderId: String = ""
    ) {
        val now = System.currentTimeMillis()
        localDb.providerCooldownDao().clearExpired(now)
        val resetAt = now + retryAfterMillis.coerceIn(1_000L, 86_400_000L)
        val cleanProvider = sanitizeId(providerId)
        val cleanModel = modelId.trim().take(160)
        val cleanAcct = accountKeyHash.trim().take(64)
        val key = buildCooldownKey(cleanProvider, cleanModel, cleanAcct)
        val cleanReason = reason.take(200).ifBlank { "Rate limit" }
        val cleanHeader = sourceHeader.take(120)
        localDb.providerCooldownDao().upsert(
            ProviderCooldownEntity(
                cooldownKey = key,
                providerId = cleanProvider,
                modelId = cleanModel,
                accountKeyHash = cleanAcct,
                reason = cleanReason,
                statusCode = statusCode.coerceIn(400, 599),
                sourceHeader = cleanHeader,
                retryAfterMillis = retryAfterMillis.coerceAtLeast(0L),
                resetAtMillis = resetAt,
                fallbackProviderId = fallbackProviderId.take(64),
                updatedAtMillis = now
            )
        )
        val db = resolveDb() ?: return
        val uid = resolveAuth()?.currentUser?.uid ?: return
        runCatching {
            withTimeout(8_000L) {
                db.collection("users").document(uid)
                    .collection("provider_cooldowns").document(key)
                    .set(
                        buildMap {
                            put("userId", uid)
                            put("cooldownKey", key)
                            put("providerId", cleanProvider)
                            put("modelId", cleanModel)
                            put("accountKeyHash", cleanAcct)
                            put("reason", cleanReason)
                            put("statusCode", statusCode.coerceIn(400, 599))
                            put("sourceHeader", cleanHeader)
                            put("retryAfterMillis", retryAfterMillis.coerceIn(0L, 86_400_000L))
                            put("resetAtMillis", resetAt)
                            if (fallbackProviderId.isNotBlank()) put("fallbackProviderId", fallbackProviderId.take(64))
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                    ).await()
            }
        }
    }

    suspend fun clearProviderCooldown(
        providerId: String,
        modelId: String = "",
        accountKeyHash: String = ""
    ) {
        val cleanProvider = sanitizeId(providerId)
        val key = buildCooldownKey(cleanProvider, modelId.trim(), accountKeyHash.trim())
        localDb.providerCooldownDao().clearByKey(key)
        val db = resolveDb() ?: return
        val uid = resolveAuth()?.currentUser?.uid ?: return
        runCatching {
            withTimeout(8_000L) {
                db.collection("users").document(uid)
                    .collection("provider_cooldowns").document(key)
                    .delete()
                    .await()
            }
        }
    }

    suspend fun pruneExpiredCooldowns() {
        localDb.providerCooldownDao().clearExpired(System.currentTimeMillis())
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-.]"), "_").take(128).ifBlank { "default_project" }
}
