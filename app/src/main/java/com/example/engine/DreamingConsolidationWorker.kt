package com.example.engine

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.AioContainer
import java.util.concurrent.TimeUnit

/**
 * Ticket M5: ChatGPT-style "Dreaming" Consolidation Worker.
 *
 * Runs asynchronously in the background after builds finish or when idle:
 * 1. Reads recent session messages + PatchRecordEntity journal.
 * 2. Extracts durable facts, architectural decisions, and syntax/bug corrections.
 * 3. Writes/updates topic memory files and regenerates MEMORY.md (one line per entry).
 * 4. Deduplicates near-identical entries, marks superseded memories stale, and prunes old stale entries.
 */
class DreamingConsolidationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val projectId = inputData.getString(KEY_PROJECT_ID).orEmpty().ifBlank { "ws_aio_dev" }
        val conversationId = inputData.getString(KEY_CONVERSATION_ID).orEmpty()

        return runCatching {
            val container = AioContainer.getInstance(applicationContext)
            consolidateNow(
                projectId = projectId,
                conversationId = conversationId,
                container = container
            )
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val KEY_PROJECT_ID = "project_id"
        private const val KEY_CONVERSATION_ID = "conversation_id"
        private const val UNIQUE_WORK_PREFIX = "aio_dreaming_consolidator_"

        fun enqueue(
            context: Context,
            projectId: String,
            conversationId: String = "",
            delaySeconds: Long = 2L
        ) {
            val input = Data.Builder()
                .putString(KEY_PROJECT_ID, projectId)
                .putString(KEY_CONVERSATION_ID, conversationId)
                .build()
            val req = OneTimeWorkRequestBuilder<DreamingConsolidationWorker>()
                .setInitialDelay(delaySeconds.coerceAtLeast(0L), TimeUnit.SECONDS)
                .setInputData(input)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(
                    "$UNIQUE_WORK_PREFIX${projectId.take(24)}",
                    ExistingWorkPolicy.REPLACE,
                    req
                )
        }

        suspend fun consolidateNow(
            projectId: String,
            conversationId: String,
            container: AioContainer
        ) {
            val db = container.database
            val memoryBank = container.projectMemoryBank
            val now = System.currentTimeMillis()

            // 1. Consolidate recent verified patches per file into durable change facts
            val recentPatches = db.patchJournalDao().listRecentForProject(projectId, limit = 16)
            if (recentPatches.isNotEmpty()) {
                val byFile = recentPatches.groupBy { it.filePath }
                byFile.forEach { (path, patches) ->
                    val latest = patches.first()
                    val fileName = path.substringAfterLast('/')
                    val title = "Recent changes: $fileName"
                    val summary = buildString {
                        append("Latest hash: ").append(latest.newHash.take(12))
                        append(" | syntaxOk=").append(latest.syntaxOk).append("\n")
                        patches.take(4).forEach { p ->
                            append("- ").append(p.reason?.takeIf { it.isNotBlank() } ?: "Incremental edit")
                                .append(" (").append(p.oldHash.take(8)).append(" -> ").append(p.newHash.take(8)).append(")\n")
                        }
                    }.trim()
                    memoryBank.saveMemory(
                        projectId = projectId,
                        title = title,
                        content = summary,
                        type = "fact",
                        tags = listOf("patch", fileName)
                    )
                }
            }

            // 1b. Maintain compact Project Architecture & Modules memory from VFS / file_cache
            val manifest = runCatching { container.aioSandboxVfs.readManifest(projectId) }.getOrNull()
            val cachedFiles = db.fileCacheDao().listByProject(projectId)
                .filter { !it.path.startsWith("artifacts/") }
            if (cachedFiles.isNotEmpty() || manifest != null) {
                val archBody = buildString {
                    if (manifest != null) {
                        append("Project: ").append(manifest.title)
                            .append(" (/projects/").append(manifest.slug).append("/)")
                            .append(" | Entry: ").append(manifest.normalizedMainPath())
                            .append(" | Rev ").append(manifest.currentRevision).append('\n')
                    }
                    cachedFiles.take(18).forEach { f ->
                        val summary = RepoMapBuilder.fromStructureJson(f.structureSummary)
                        val topSyms = summary?.symbols
                            ?.filter { it.kind in setOf("class", "function", "handler", "state") }
                            ?.take(5)
                            ?.joinToString(", ") { it.name }
                            .orEmpty()
                        append("- ").append(f.path).append(" (").append(f.lineCount).append("L)")
                        if (topSyms.isNotBlank()) append(": ").append(topSyms)
                        append('\n')
                    }
                }.trim()
                if (archBody.isNotBlank()) {
                    memoryBank.saveMemory(
                        projectId = projectId,
                        title = "Project Architecture & Modules",
                        content = archBody,
                        type = "architecture",
                        tags = listOf("architecture", "modules")
                    )
                }
            }

            // 2. Extract durable user constraints / architectural & game-system decisions
            if (conversationId.isNotBlank()) {
                val hasProjectActivity = recentPatches.isNotEmpty() ||
                    cachedFiles.isNotEmpty() ||
                    manifest != null ||
                    runCatching { container.planRoadmapManager.loadOrRehydrate(projectId).points.isNotEmpty() }.getOrDefault(false)
                if (hasProjectActivity) {
                    val msgs = db.messageDao().listByConversation(conversationId).takeLast(16)
                    val explicitDirectiveRegex = Regex(
                        """^\s*(?:please\s+)?(?:always|never|preserve|prefer|remember that)\b|\b(?:always preserve|never remove|prefer using)\b""",
                        RegexOption.IGNORE_CASE
                    )
                    val systemDecisionRegex = Regex(
                        """\b(?:architecture|invariant|save\s*format|save\s*system|inventory|combat|physics|controls?|lore|canon|quest|biome|tick\s*rate|ecs|state\s*machine|schema|must\s+(?:stay|keep|use|support)|decision:|rule:)\b""",
                        RegexOption.IGNORE_CASE
                    )
                    val userConstraints = msgs
                        .filter { it.role == "user" && it.content.length in 16..400 }
                        .filter { m -> explicitDirectiveRegex.containsMatchIn(m.content) }
                        .takeLast(4)

                    if (userConstraints.isNotEmpty()) {
                        val convTitle = "Session preferences & constraints"
                        val body = userConstraints.joinToString("\n") { "- ${it.content.replace('\n', ' ').trim().take(200)}" }
                        memoryBank.saveMemory(
                            projectId = projectId,
                            title = convTitle,
                            content = body,
                            type = "decision",
                            tags = listOf("preferences", "session")
                        )
                    }

                    val designDecisions = msgs
                        .filter { it.content.length in 24..420 }
                        .filter { m ->
                            systemDecisionRegex.containsMatchIn(m.content) &&
                                !m.content.trimStart().startsWith("<")
                        }
                        .takeLast(5)

                    if (designDecisions.isNotEmpty()) {
                        val body = designDecisions.joinToString("\n") { m ->
                            val who = if (m.role == "user") "Spec" else "Agreed"
                            "- [$who] ${m.content.replace('\n', ' ').replace(Regex("\\s+"), " ").trim().take(200)}"
                        }
                        memoryBank.saveMemory(
                            projectId = projectId,
                            title = "Game & System Decisions",
                            content = body,
                            type = "decision",
                            tags = listOf("design", "systems")
                        )
                    }
                }
            }

            // 3. Deduplicate & mark superseded/stale entries
            val active = db.projectMemoryDao().listActiveByProject(projectId)
            val seenFingerprints = HashMap<String, String>() // fingerprint -> kept entry ID
            for (entry in active) {
                val normTitle = entry.title.lowercase().replace(Regex("[^a-z0-9]+"), "")
                val normContent = entry.content.lowercase().replace(Regex("\\s+"), " ").take(120)
                val fingerprint = "${entry.type}:$normTitle:$normContent"
                val keptId = seenFingerprints[fingerprint]
                if (keptId == null) {
                    seenFingerprints[fingerprint] = entry.id
                } else {
                    // List is ordered by updatedAt DESC, so older duplicate is marked stale
                    db.projectMemoryDao().markStale(entry.id)
                }
            }

            // 4. Prune old stale entries older than 7 days
            val sevenDaysMs = 7L * 24L * 60L * 60L * 1000L
            db.projectMemoryDao().pruneStale(projectId, now - sevenDaysMs)

            // 5. Rebuild MEMORY.md enforcing 200-line / 25 KB cap
            memoryBank.regenerateMemoryIndex(projectId)
        }
    }
}
