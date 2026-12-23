package com.example.engine

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.AioContainer
import com.example.data.local.AioDefaults
import com.example.data.local.DevFileEntity
import com.example.data.local.OffloadedTaskEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Coordinates durable foreground + WorkManager delta-JSON syncing for offloaded Codespace /
 * GitHub Actions builds so tasks continue and deliver verified creations even after app restart.
 */
class OffloadTaskCoordinator(
    private val container: AioContainer
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var watcherJob: Job? = null

    fun observeAllTasks(): Flow<List<OffloadedTaskState>> =
        container.database.offloadedTaskDao().observeAll().map { rows -> rows.map { it.toDomain() } }

    fun observeConversationTasks(conversationId: String): Flow<List<OffloadedTaskState>> =
        container.database.offloadedTaskDao().observeByConversation(conversationId).map { rows -> rows.map { it.toDomain() } }

    suspend fun saveTask(state: OffloadedTaskState) {
        container.database.offloadedTaskDao().upsert(state.toEntity())
    }

    fun startForegroundWatcherIfNeeded() {
        if (watcherJob?.isActive == true) return
        watcherJob = scope.launch {
            while (isActive) {
                val active = container.database.offloadedTaskDao().listActive()
                if (active.isEmpty()) break
                if (container.networkMonitor.refresh().isOnline) {
                    val daemonUrl = runCatching { container.preferencesStore.preferences.first().remoteCompanionUrl }.getOrDefault("")
                    active.forEach { entity ->
                        syncSingleTaskOnce(entity.toDomain(), daemonUrl)
                    }
                }
                delay(4_500L)
            }
        }
        scheduleBackgroundWorker(container.appContext)
    }

    suspend fun syncAllActiveOnce(): Boolean {
        val active = container.database.offloadedTaskDao().listActive()
        if (active.isEmpty()) return false
        val daemonUrl = runCatching { container.preferencesStore.preferences.first().remoteCompanionUrl }.getOrDefault("")
        var firstTransientErr: Throwable? = null
        active.forEach { entity ->
            val err = syncSingleTaskOnce(entity.toDomain(), daemonUrl)
            if (err != null && firstTransientErr == null) {
                firstTransientErr = err
            }
        }
        val errToThrow = firstTransientErr
        if (errToThrow != null && container.database.offloadedTaskDao().listActive().isNotEmpty()) {
            throw errToThrow
        }
        return container.database.offloadedTaskDao().listActive().isNotEmpty()
    }

    private suspend fun syncSingleTaskOnce(current: OffloadedTaskState, daemonUrl: String): Throwable? {
        val pollRes = container.codespaceWorkspaceManager.pollTaskDelta(current, daemonUrl)
        pollRes.onSuccess { delta ->
            if (delta == null) return null
            var enriched = delta
            if (delta.phase == OffloadPhase.VERIFIED &&
                delta.localArtifactPath.isNotBlank() &&
                delta.localCreationId.isBlank()
            ) {
                val creationId = registerVerifiedArtifactInCreations(delta)
                if (creationId.isNotBlank()) {
                    enriched = delta.copy(localCreationId = creationId)
                }
            }
            saveTask(enriched)
            return null
        }
        val err = pollRes.exceptionOrNull() ?: return null
        if (isTerminalHttpError(err)) {
            saveTask(
                current.copy(
                    phase = OffloadPhase.FAILED,
                    errorMessage = err.localizedMessage ?: "Offload sync failed (terminal authorization/missing resource)",
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            return null
        }
        return err
    }

    private suspend fun registerVerifiedArtifactInCreations(task: OffloadedTaskState): String {
        val file = File(task.localArtifactPath)
        if (!file.exists()) return ""
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
        if (raw.isBlank()) return ""
        val workspaceId = runCatching { container.preferencesStore.preferences.first().activeWorkspaceId }
            .getOrDefault(AioDefaults.DEFAULT_WORKSPACE_ID)
            .ifBlank { AioDefaults.DEFAULT_WORKSPACE_ID }
        val ext = file.extension.lowercase().ifBlank { "html" }
        val bundled = if (ext == "html") {
            ProjectAssetPackager.rewriteBareModuleImportsToLocalVendor(
                ProjectAssetPackager.injectSafeAreaCssIfMissing(raw)
            )
        } else raw
        val id = "offload_${task.taskId}"
        val slug = task.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { task.taskId }
        val relPath = "creations/${slug}.${ext}"
        val entity = DevFileEntity(
            id = id,
            workspaceId = workspaceId,
            path = relPath,
            language = ext,
            content = bundled,
            projectId = workspaceId,
            updatedAtMillis = System.currentTimeMillis()
        )
        runCatching { container.database.devFileDao().upsert(entity) }
        runCatching { container.projectFileCacheRepository.cacheFile(workspaceId, relPath, bundled, markRead = true) }
        runCatching { container.aioSandboxVfs.syncSourceFileToVfs(workspaceId, relPath, bundled, titleHint = task.title) }
        return id
    }

    companion object {
        private const val WORK_NAME = "aio_offload_delta_sync"
        private const val MAX_SYNC_ATTEMPTS = 5

        internal fun isTerminalHttpError(err: Throwable?): Boolean {
            val msg = err?.message.orEmpty()
            return Regex("""\bHTTP\s*(401|403|404)\b""", RegexOption.IGNORE_CASE).containsMatchIn(msg) ||
                Regex("""\b(401|403|404)\b""").containsMatchIn(msg)
        }

        fun scheduleBackgroundWorker(context: Context, delaySeconds: Long = 10L) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<OffloadSyncWorker>()
                .setConstraints(constraints)
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

class OffloadSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (runAttemptCount >= 5) {
            return Result.failure()
        }
        val container = AioContainer.getInstance(applicationContext)
        return try {
            val hasRemaining = container.offloadTaskCoordinator.syncAllActiveOnce()
            if (hasRemaining) {
                OffloadTaskCoordinator.scheduleBackgroundWorker(
                    applicationContext,
                    delaySeconds = (18L * (runAttemptCount + 1)).coerceAtMost(120L)
                )
            }
            Result.success()
        } catch (t: Throwable) {
            if (OffloadTaskCoordinator.isTerminalHttpError(t) || runAttemptCount >= 4) {
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }
}

class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (runAttemptCount >= 5) {
            return Result.failure()
        }
        val container = AioContainer.getInstance(applicationContext)
        val projectId = inputData.getString(KEY_PROJECT_ID)?.takeIf { it.isNotBlank() }
            ?: AioDefaults.DEFAULT_PROJECT_ID
        return try {
            container.cloudRuntimeSyncRepository.flushAllPendingOutbox()
            container.cloudRuntimeSyncRepository.pullEvents(projectId)
            Result.success()
        } catch (t: Throwable) {
            if (OffloadTaskCoordinator.isTerminalHttpError(t) || runAttemptCount >= 4) {
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }

    companion object {
        private const val WORK_NAME = "aio_cloud_runtime_delta_sync"
        const val KEY_PROJECT_ID = "project_id"

        fun schedule(
            context: Context,
            projectId: String = AioDefaults.DEFAULT_PROJECT_ID,
            delaySeconds: Long = 2L
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val data = androidx.work.workDataOf(KEY_PROJECT_ID to projectId)
            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .setInputData(data)
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

fun OffloadedTaskEntity.toDomain(): OffloadedTaskState = OffloadedTaskState(
    taskId = taskId,
    conversationId = conversationId,
    messageId = messageId,
    title = title,
    prompt = prompt,
    targetType = targetType,
    repoFullName = repoFullName,
    runnerMode = OffloadRunnerMode.fromWire(runnerMode),
    phase = OffloadPhase.fromWire(phase),
    seq = seq,
    lastEtag = lastEtag,
    reasoningSummary = reasoningSummary,
    steps = OffloadJsonCodec.decodeSteps(stepsJson),
    activity = OffloadJsonCodec.decodeActivity(activityJson),
    screenshotPaths = OffloadJsonCodec.decodeStringList(screenshotPathsJson),
    localScreenshotPaths = OffloadJsonCodec.decodeStringList(localScreenshotPathsJson),
    verification = OffloadJsonCodec.decodeVerification(verificationJson),
    artifactRepoPath = artifactRepoPath,
    localArtifactPath = localArtifactPath,
    localCreationId = localCreationId,
    workflowRunUrl = workflowRunUrl,
    codespaceName = codespaceName,
    errorMessage = errorMessage,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun OffloadedTaskState.toEntity(): OffloadedTaskEntity = OffloadedTaskEntity(
    taskId = taskId,
    conversationId = conversationId,
    messageId = messageId,
    title = title,
    prompt = prompt,
    targetType = targetType,
    repoFullName = repoFullName,
    runnerMode = runnerMode.name,
    phase = phase.name,
    seq = seq,
    lastEtag = lastEtag,
    reasoningSummary = reasoningSummary,
    stepsJson = OffloadJsonCodec.encodeSteps(steps),
    activityJson = OffloadJsonCodec.encodeActivity(activity),
    screenshotPathsJson = OffloadJsonCodec.encodeStringList(screenshotPaths),
    localScreenshotPathsJson = OffloadJsonCodec.encodeStringList(localScreenshotPaths),
    verificationJson = OffloadJsonCodec.encodeVerification(verification),
    artifactRepoPath = artifactRepoPath,
    localArtifactPath = localArtifactPath,
    localCreationId = localCreationId,
    workflowRunUrl = workflowRunUrl,
    codespaceName = codespaceName,
    errorMessage = errorMessage,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)
