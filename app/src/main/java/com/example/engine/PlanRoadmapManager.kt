package com.example.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class PlanPointStatus(val checkbox: String, val label: String) {
    PENDING("[ ]", "Pending"),
    IN_PROGRESS("[/]", "In progress"),
    VERIFYING("[~]", "Verifying"),
    DONE("[x]", "Done"),
    BLOCKED("[!]", "Blocked"),
    SKIPPED("[-]", "Skipped");

    companion object {
        fun fromToken(token: String): PlanPointStatus = when (token.trim()) {
            "/", "[/]" -> IN_PROGRESS
            "~", "[~]" -> VERIFYING
            "x", "X", "[x]", "[X]" -> DONE
            "!", "[!]" -> BLOCKED
            "-", "[-]" -> SKIPPED
            else -> PENDING
        }
    }
}

enum class PlanPhase(val label: String) {
    PLAN("Plan"),
    EXECUTE("Execute"),
    VERIFY("Verify"),
    REPORT("Report")
}

data class PlanPoint(
    val id: String,
    val title: String,
    val status: PlanPointStatus = PlanPointStatus.PENDING,
    val checkHint: String = "aio check",
    val deliverable: String = "",
    val retryCount: Int = 0,
    val reason: String = "",
    val evidence: String = "",
    val ownerEdited: Boolean = false
)

data class PlanActivityEntry(
    val id: String = "act_${UUID.randomUUID().toString().take(8)}",
    val pointId: String,
    val toolName: String,
    val title: String,
    val detail: String,
    val durationMs: Long = 0L,
    val ok: Boolean = true,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class PlanState(
    val projectId: String,
    val planTitle: String = "Implementation Plan",
    val planMarkdown: String = "",
    val phase: PlanPhase = PlanPhase.PLAN,
    val points: List<PlanPoint> = emptyList(),
    val activePointId: String? = null,
    val awaitingApproval: Boolean = false,
    val planApproved: Boolean = false,
    val activityByPoint: Map<String, List<PlanActivityEntry>> = emptyMap(),
    val bookkeepingCalls: Int = 0,
    val workCalls: Int = 0,
    val recentChangeNotice: String? = null,
    val revertSnapshotPoints: List<PlanPoint>? = null,
    val revertSnapshotPlanMd: String? = null,
    val ownerEditedNotice: String? = null
) {
    val activePoint: PlanPoint?
        get() = points.firstOrNull { it.id == activePointId }
            ?: points.firstOrNull {
                it.status == PlanPointStatus.IN_PROGRESS || it.status == PlanPointStatus.VERIFYING
            }

    val blockedPoint: PlanPoint?
        get() = points.firstOrNull { it.status == PlanPointStatus.BLOCKED }

    val totalCalls: Int
        get() = bookkeepingCalls + workCalls

    val bookkeepingSharePercent: Int
        get() = if (totalCalls == 0) 0 else (bookkeepingCalls * 100) / totalCalls
}

data class PlanOperationResult(
    val ok: Boolean,
    val message: String,
    val state: PlanState
)

/**
 * Model-Written, Engine-Guarded Plan, Roadmap & Agent Memory Engine (AIO Update 5 · PS1–PS16).
 *
 * - Owns disk-backed `docs/ROADMAP.md`, `docs/PLAN.md`, `.aio/work/Pn.md`, `findings.md`, `decisions.md`, and `.aio/activity.json`.
 * - Enforces all runtime guards:
 *   PS3: Plan mode requires >= 2 concrete points (prefer 2–8, no filler) and substantive `docs/PLAN.md`
 *   PS4/PS5/PS6: Tail recitation + `.aio/work/Pn.md` point brief survives restarts/model switches
 *   PS8: Never pre-ticked on create; only P1 becomes `[/]` after approval
 *   PS9/PS11: Single active point `[/]`, sequential ordering, rejects skipping ahead
 *   PS10: `DONE` requires passing verification + attached evidence via `VERIFYING` `[~]` transition
 *   PS12: Plan mutations emit visible change banner + 1-tap `Revert` snapshot
 *   PS13: 3 consecutive failures on a point auto-block `[!]` with recovery options
 *   PS14/PS15: Engine handles routine progression & enforces <10% `plan.*` bookkeeping budget
 */
class PlanRoadmapManager(
    private val vfs: AioSandboxVfs
) {
    private val statesByProject = java.util.concurrent.ConcurrentHashMap<String, PlanState>()
    private val projectLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    private fun mutexFor(projectId: String): Mutex =
        projectLocks.computeIfAbsent(projectId.ifBlank { "_default" }) { Mutex() }

    private val _activePlanState = MutableStateFlow<PlanState?>(null)
    val activePlanState: StateFlow<PlanState?> = _activePlanState.asStateFlow()

    companion object {
        private val ROADMAP_LINE_REGEX = Regex(
            """^\s*-\s*\[([ /~xX!\-])\]\s*(P\d+)\s+([^\n]+?)\s*$"""
        )

        private fun escapeMetaValue(raw: String): String = raw
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(")", "\\)")

        private fun unescapeMetaValue(raw: String): String = buildString {
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                if (c == '\\' && i + 1 < raw.length) {
                    append(raw[i + 1])
                    i += 2
                } else {
                    append(c)
                    i++
                }
            }
        }

        private fun splitUnescapedSemicolons(raw: String): List<String> {
            val parts = mutableListOf<String>()
            val cur = StringBuilder()
            var escaped = false
            for (c in raw) {
                if (escaped) {
                    cur.append('\\').append(c)
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == ';') {
                    parts += cur.toString()
                    cur.clear()
                } else {
                    cur.append(c)
                }
            }
            if (escaped) cur.append('\\')
            if (cur.isNotEmpty()) parts += cur.toString()
            return parts
        }

        private fun extractTrailingMetaParen(raw: String): Pair<String, String>? {
            if (!raw.endsWith(')') || (raw.length >= 2 && raw[raw.lastIndex - 1] == '\\')) return null
            var depth = 0
            var i = raw.lastIndex
            while (i >= 0) {
                val c = raw[i]
                val isEscaped = i > 0 && raw[i - 1] == '\\' && !(i > 1 && raw[i - 2] == '\\')
                if (!isEscaped) {
                    when (c) {
                        ')' -> depth++
                        '(' -> {
                            depth--
                            if (depth == 0) {
                                val inner = raw.substring(i + 1, raw.lastIndex).trim()
                                val isMeta = inner.startsWith("check:") ||
                                    inner.startsWith("deliverable:") ||
                                    inner.startsWith("reason:") ||
                                    inner.startsWith("evidence:")
                                return if (isMeta) {
                                    raw.substring(0, i).trim() to inner
                                } else null
                            }
                        }
                    }
                }
                i--
            }
            return null
        }

        private val PLAN_MODE_MUTATION_TOOLS = setOf(
            "write_file", "write_files_batch", "dusk_scaffold",
            "apply_patch", "apply_patch_hunks", "patch_symbol", "patch_region",
            "delete_file", "move_file", "rename_file",
            "rollback_file", "dusk_sync", "dusk_build_apk", "shell", "aio_shell",
            "github_write_file", "github_create_repo", "github_delete_repo",
            "github_trigger_workflow", "drive_upload", "drive_backup"
        )

        private val WORK_MUTATION_TOOLS = setOf(
            "write_file", "write_files_batch", "dusk_scaffold",
            "apply_patch", "apply_patch_hunks", "patch_symbol", "patch_region",
            "delete_file", "move_file", "rename_file"
        )

        private val READ_ONLY_SHELL_PREFIXES = listOf(
            "ls", "cat", "head", "tail", "grep", "rg", "find", "pwd", "which",
            "echo", "wc", "stat", "git status", "git diff", "git log",
            "aio plan show", "aio plan status", "aio check", "dusk doctor", "dusk status"
        )

        private val MUTATING_SHELL_TOKENS = Regex(
            """(?:^|\s)(?:rm|mv|cp|mkdir|rmdir|touch|chmod|chown|git\s+(?:commit|push|reset|checkout|clean)|npm\s+install|pip\s+install|aio\s+plan\s+update|dusk\s+rollback)\b|[>|]"""
        )

        fun isReadOnlyShellCommand(cmd: String): Boolean {
            val norm = cmd.trim().lowercase()
            if (norm.isBlank()) return true
            if (MUTATING_SHELL_TOKENS.containsMatchIn(norm)) return false
            return READ_ONLY_SHELL_PREFIXES.any { prefix ->
                norm == prefix || norm.startsWith("$prefix ")
            }
        }

        fun serializeRoadmapMarkdown(title: String, points: List<PlanPoint>): String = buildString {
            append("# Roadmap — ").append(title.ifBlank { "Implementation Plan" }).append("\n\n")
            points.forEach { pt ->
                append("- ").append(pt.status.checkbox).append(' ')
                    .append(pt.id).append(' ').append(pt.title.trim())
                val metaParts = mutableListOf<String>()
                if (pt.checkHint.isNotBlank()) metaParts += "check: ${escapeMetaValue(pt.checkHint.trim())}"
                if (pt.deliverable.isNotBlank()) metaParts += "deliverable: ${escapeMetaValue(pt.deliverable.trim())}"
                if (pt.reason.isNotBlank()) metaParts += "reason: ${escapeMetaValue(pt.reason.trim())}"
                if (pt.evidence.isNotBlank()) metaParts += "evidence: ${escapeMetaValue(pt.evidence.trim())}"
                if (metaParts.isNotEmpty()) {
                    append(" (").append(metaParts.joinToString("; ")).append(')')
                }
                append('\n')
            }
        }

        fun parseRoadmapMarkdown(markdown: String): List<PlanPoint> {
            val out = mutableListOf<PlanPoint>()
            markdown.lines().forEach { line ->
                val match = ROADMAP_LINE_REGEX.matchEntire(line) ?: return@forEach
                val token = match.groupValues[1]
                val id = match.groupValues[2].trim()
                val rawRest = match.groupValues[3].trim()

                var checkHint = "aio check"
                var deliverable = ""
                var reason = ""
                var evidence = ""
                val extracted = extractTrailingMetaParen(rawRest)
                val cleanTitle = if (extracted != null) {
                    val (titlePart, metaStr) = extracted
                    splitUnescapedSemicolons(metaStr).forEach { part ->
                        val kv = part.split(':', limit = 2)
                        if (kv.size == 2) {
                            val k = kv[0].trim().lowercase()
                            val v = unescapeMetaValue(kv[1].trim())
                            when (k) {
                                "check" -> checkHint = v
                                "deliverable" -> deliverable = v
                                "reason" -> reason = v
                                "evidence" -> evidence = v
                            }
                        }
                    }
                    titlePart
                } else {
                    rawRest
                }

                if (cleanTitle.isNotBlank()) {
                    out += PlanPoint(
                        id = id,
                        title = cleanTitle,
                        status = PlanPointStatus.fromToken(token),
                        checkHint = checkHint,
                        deliverable = deliverable,
                        reason = reason,
                        evidence = evidence
                    )
                }
            }
            return out
        }

        fun parsePointsFromToolJson(jsonArray: JSONArray?): List<PlanPoint> {
            if (jsonArray == null) return emptyList()
            val list = mutableListOf<PlanPoint>()
            for (i in 0 until jsonArray.length()) {
                val item = jsonArray.opt(i)
                when (item) {
                    is String -> {
                        val clean = item.trim()
                        if (clean.isNotBlank()) {
                            list += PlanPoint(id = "P${list.size + 1}", title = clean)
                        }
                    }
                    is JSONObject -> {
                        val id = item.optString("id").trim().ifBlank { "P${list.size + 1}" }
                        val title = item.optString("title").ifBlank { item.optString("label") }.trim()
                        if (title.isNotBlank()) {
                            val rawStatus = item.optString("status").trim().lowercase()
                            val st = when (rawStatus) {
                                "done", "completed", "x", "[x]" -> PlanPointStatus.DONE
                                "in_progress", "active", "/", "[/]" -> PlanPointStatus.IN_PROGRESS
                                "verifying", "~", "[~]" -> PlanPointStatus.VERIFYING
                                "blocked", "!", "[!]" -> PlanPointStatus.BLOCKED
                                "skipped", "-", "[-]" -> PlanPointStatus.SKIPPED
                                else -> PlanPointStatus.PENDING
                            }
                            list += PlanPoint(
                                id = id,
                                title = title,
                                status = st,
                                checkHint = item.optString("check", item.optString("check_hint", "aio check")).trim().ifBlank { "aio check" },
                                deliverable = item.optString("deliverable").trim(),
                                reason = item.optString("reason").trim(),
                                evidence = item.optString("evidence").trim()
                            )
                        }
                    }
                }
            }
            return list
        }
    }

    suspend fun loadOrRehydrate(projectId: String): PlanState = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock { loadOrRehydrateLocked(projectId) }
    }

    private suspend fun loadOrRehydrateLocked(projectId: String): PlanState {
        val existing = statesByProject[projectId]
        if (existing != null && existing.points.isNotEmpty()) {
            _activePlanState.value = existing
            return existing
        }

        val roadmapMd = vfs.readDocFile(projectId, "ROADMAP.md").orEmpty()
        val planMd = vfs.readDocFile(projectId, "PLAN.md").orEmpty()
        val canonicalJsonState = readCanonicalPlanStateSync(projectId)
        val parsedMdPoints = parseRoadmapMarkdown(roadmapMd)
        val parsedPoints = when {
            canonicalJsonState != null && canonicalJsonState.points.isNotEmpty() && parsedMdPoints.isEmpty() ->
                canonicalJsonState.points
            canonicalJsonState != null && canonicalJsonState.points.isNotEmpty() -> {
                val jsonById = canonicalJsonState.points.associateBy { it.id }
                parsedMdPoints.map { mdPt ->
                    val saved = jsonById[mdPt.id]
                    if (saved != null && saved.title == mdPt.title) {
                        mdPt.copy(
                            retryCount = saved.retryCount,
                            ownerEdited = saved.ownerEdited,
                            checkHint = mdPt.checkHint.ifBlank { saved.checkHint },
                            deliverable = mdPt.deliverable.ifBlank { saved.deliverable },
                            reason = mdPt.reason.ifBlank { saved.reason },
                            evidence = mdPt.evidence.ifBlank { saved.evidence }
                        )
                    } else {
                        mdPt
                    }
                }
            }
            else -> parsedMdPoints
        }
        val manifest = vfs.readManifest(projectId)
        val activity = readActivityLogSync(projectId)

        val inferredPhase = canonicalJsonState?.phase ?: when {
            parsedPoints.isEmpty() -> PlanPhase.PLAN
            parsedPoints.all { it.status == PlanPointStatus.PENDING } -> PlanPhase.PLAN
            parsedPoints.all { it.status == PlanPointStatus.DONE || it.status == PlanPointStatus.SKIPPED } -> PlanPhase.REPORT
            parsedPoints.any { it.status == PlanPointStatus.VERIFYING } -> PlanPhase.VERIFY
            else -> PlanPhase.EXECUTE
        }
        val activePt = parsedPoints.firstOrNull { it.id == (canonicalJsonState?.activePointId ?: manifest?.activePointId) }
            ?: parsedPoints.firstOrNull {
                it.status == PlanPointStatus.IN_PROGRESS || it.status == PlanPointStatus.VERIFYING
            }

        val titleFromPlan = canonicalJsonState?.planTitle?.takeIf { it.isNotBlank() }
            ?: Regex("""^#\s+(.+)$""", RegexOption.MULTILINE).find(planMd)?.groupValues?.getOrNull(1)?.trim()
            ?: manifest?.title?.let { "$it Plan" }
            ?: "Implementation Plan"

        val persistedMeta = readPlanMetaSync(projectId)
        val effectiveAwaiting = if (persistedMeta != null) {
            persistedMeta.optBoolean("awaitingApproval", false) &&
                !persistedMeta.optBoolean("dismissed", false) &&
                parsedPoints.isNotEmpty() &&
                inferredPhase == PlanPhase.PLAN
        } else {
            canonicalJsonState?.awaitingApproval == true &&
                parsedPoints.isNotEmpty() &&
                inferredPhase == PlanPhase.PLAN
        }
        val effectiveApproved = if (persistedMeta != null && inferredPhase != PlanPhase.PLAN) {
            true
        } else if (canonicalJsonState != null) {
            canonicalJsonState.planApproved || inferredPhase != PlanPhase.PLAN
        } else {
            inferredPhase != PlanPhase.PLAN || !effectiveAwaiting
        }

        val state = PlanState(
            projectId = projectId,
            planTitle = titleFromPlan,
            planMarkdown = planMd,
            phase = inferredPhase,
            points = parsedPoints,
            activePointId = activePt?.id,
            awaitingApproval = effectiveAwaiting,
            planApproved = effectiveApproved,
            activityByPoint = activity,
            bookkeepingCalls = canonicalJsonState?.bookkeepingCalls ?: 0,
            workCalls = canonicalJsonState?.workCalls ?: 0
        )
        statesByProject[projectId] = state
        _activePlanState.value = state
        return state
    }

    fun getCachedState(projectId: String): PlanState? = statesByProject[projectId]

    fun clearActiveInMemory() {
        statesByProject.clear()
        _activePlanState.value = null
    }

    suspend fun createPlan(
        projectId: String,
        pointsInput: List<PlanPoint>,
        planTitle: String = "Implementation Plan",
        planMarkdown: String = "",
        isPlanMode: Boolean = false
    ): PlanOperationResult = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val current = loadOrRehydrateLocked(projectId)
        val nextBookkeeping = current.bookkeepingCalls + 1

        // PS8: A plan CANNOT be created with any item pre-ticked [x] or [/]
        val preTicked = pointsInput.firstOrNull {
            it.status == PlanPointStatus.DONE || it.status == PlanPointStatus.IN_PROGRESS || it.status == PlanPointStatus.VERIFYING
        }
        if (preTicked != null) {
            val rejected = current.copy(bookkeepingCalls = nextBookkeeping)
            saveStateSync(rejected)
            return@withContext PlanOperationResult(
                ok = false,
                message = "Rejected (PS8): Point ${preTicked.id} cannot start as ${preTicked.status.checkbox}. All points in plan.create must start [ ].",
                state = rejected
            )
        }

        // Plan mode needs real steps, but forcing >=4 pads filler milestones for simple tasks.
        // Industry Plan Mode (Cursor / Plan-and-Execute): as few steps as the task needs (typically 2–8).
        if (isPlanMode && pointsInput.size < 2) {
            val rejected = current.copy(bookkeepingCalls = nextBookkeeping)
            saveStateSync(rejected)
            return@withContext PlanOperationResult(
                ok = false,
                message = "Rejected: Plan mode requires at least 2 concrete points in plan.create (received ${pointsInput.size}). Prefer 2–8 steps; do not pad filler milestones.",
                state = rejected
            )
        }
        if (isPlanMode && planMarkdown.trim().length < 80) {
            val rejected = current.copy(bookkeepingCalls = nextBookkeeping)
            saveStateSync(rejected)
            return@withContext PlanOperationResult(
                ok = false,
                message = "Rejected (PS3): docs/PLAN.md requires meaningful plan content (>=80 chars).",
                state = rejected
            )
        }

        if (pointsInput.isEmpty()) {
            val rejected = current.copy(bookkeepingCalls = nextBookkeeping)
            saveStateSync(rejected)
            return@withContext PlanOperationResult(
                ok = false,
                message = "Rejected: plan.create requires at least 1 roadmap point.",
                state = rejected
            )
        }

        val normalizedPoints = pointsInput.mapIndexed { idx, pt ->
            val id = pt.id.trim().takeIf { it.matches(Regex("P\\d+")) } ?: "P${idx + 1}"
            pt.copy(id = id, status = PlanPointStatus.PENDING, retryCount = 0)
        }

        val finalPlanMd = if (planMarkdown.isNotBlank()) {
            if (planMarkdown.trimStart().startsWith("#")) planMarkdown.trim()
            else "# ${planTitle.ifBlank { "Implementation Plan" }}\n\n${planMarkdown.trim()}"
        } else {
            current.planMarkdown.ifBlank {
                "# ${planTitle.ifBlank { "Implementation Plan" }}\n\nTarget modular plan (${normalizedPoints.size} steps)."
            }
        }

        val hadPriorStartedWork = current.points.any { it.status != PlanPointStatus.PENDING }
        val changeNotice = if (hadPriorStartedWork) {
            "Plan changed: replaced roadmap (${normalizedPoints.size} points)"
        } else null

        val nextPhase = if (isPlanMode) PlanPhase.PLAN else PlanPhase.EXECUTE
        val firstActiveId = if (isPlanMode) null else normalizedPoints.firstOrNull()?.id
        val committedPoints = if (isPlanMode) {
            normalizedPoints
        } else {
            normalizedPoints.mapIndexed { idx, pt ->
                if (idx == 0) pt.copy(status = PlanPointStatus.IN_PROGRESS) else pt
            }
        }

        val nextState = current.copy(
            planTitle = planTitle.ifBlank { "Implementation Plan" },
            planMarkdown = finalPlanMd,
            phase = nextPhase,
            points = committedPoints,
            activePointId = firstActiveId,
            awaitingApproval = isPlanMode,
            planApproved = !isPlanMode,
            bookkeepingCalls = nextBookkeeping,
            recentChangeNotice = changeNotice ?: current.recentChangeNotice,
            revertSnapshotPoints = if (hadPriorStartedWork) current.points else current.revertSnapshotPoints,
            revertSnapshotPlanMd = if (hadPriorStartedWork) current.planMarkdown else current.revertSnapshotPlanMd
        )

        persistPlanFilesSync(nextState)
        if (!isPlanMode && firstActiveId != null) {
            committedPoints.firstOrNull()?.let { ensurePointBriefExistsSync(projectId, it) }
        }
        PlanOperationResult(
            ok = true,
            message = "[PLAN_CREATE OK] Wrote docs/ROADMAP.md (${committedPoints.size} points) & docs/PLAN.md. Phase=${nextPhase.label}.",
            state = nextState
        )
        }
    }

    suspend fun approvePlan(projectId: String): PlanOperationResult = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val current = loadOrRehydrateLocked(projectId)
            if (current.points.isEmpty()) {
                return@withLock PlanOperationResult(
                    ok = false,
                    message = "No roadmap points to approve.",
                    state = current
                )
            }
            val startedPoints = current.points.mapIndexed { idx, pt ->
                when {
                    idx == 0 && pt.status == PlanPointStatus.PENDING -> pt.copy(status = PlanPointStatus.IN_PROGRESS)
                    idx > 0 && pt.status == PlanPointStatus.IN_PROGRESS -> pt.copy(status = PlanPointStatus.PENDING)
                    else -> pt
                }
            }
            val activePt = startedPoints.firstOrNull { it.status == PlanPointStatus.IN_PROGRESS } ?: startedPoints.first()
            val next = current.copy(
                phase = PlanPhase.EXECUTE,
                points = startedPoints,
                activePointId = activePt.id,
                awaitingApproval = false,
                planApproved = true
            )
            persistPlanFilesSync(next)
            ensurePointBriefExistsSync(projectId, activePt)
            PlanOperationResult(
                ok = true,
                message = "Plan approved. Active point is ${activePt.id}: ${activePt.title}.",
                state = next
            )
        }
    }

    suspend fun enterPlanRevision(projectId: String): PlanState = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val current = loadOrRehydrateLocked(projectId)
            val next = current.copy(
                phase = PlanPhase.PLAN,
                awaitingApproval = false,
                planApproved = false
            )
            persistPlanFilesSync(next)
            next
        }
    }

    /**
     * Dismisses a pending plan proposal both in memory and on disk so it won't reappear
     * or block subsequent normal build turns.
     */
    suspend fun dismissProposal(projectId: String): PlanState = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val current = loadOrRehydrateLocked(projectId)
            val next = current.copy(
                awaitingApproval = false,
                planApproved = false
            )
            saveStateSync(next)
            writePlanMetaSync(projectId, awaitingApproval = false, dismissed = true)
            writeCanonicalPlanStateSync(next)
            next
        }
    }

    suspend fun updatePlanPoint(
        projectId: String,
        pointId: String,
        action: String = "status",
        requestedStatus: PlanPointStatus? = null,
        newTitle: String? = null,
        newCheckHint: String? = null,
        newDeliverable: String? = null,
        reason: String = "",
        evidence: String = "",
        insertAfterId: String? = null,
        newIndex: Int? = null,
        verificationCheck: (suspend (PlanPoint) -> Pair<Boolean, String>)? = null
    ): PlanOperationResult = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            updatePlanPointLocked(
                projectId = projectId,
                pointId = pointId,
                action = action,
                requestedStatus = requestedStatus,
                newTitle = newTitle,
                newCheckHint = newCheckHint,
                newDeliverable = newDeliverable,
                reason = reason,
                evidence = evidence,
                insertAfterId = insertAfterId,
                newIndex = newIndex,
                verificationCheck = verificationCheck
            )
        }
    }

    private suspend fun updatePlanPointLocked(
        projectId: String,
        pointId: String,
        action: String = "status",
        requestedStatus: PlanPointStatus? = null,
        newTitle: String? = null,
        newCheckHint: String? = null,
        newDeliverable: String? = null,
        reason: String = "",
        evidence: String = "",
        insertAfterId: String? = null,
        newIndex: Int? = null,
        verificationCheck: (suspend (PlanPoint) -> Pair<Boolean, String>)? = null
    ): PlanOperationResult {
        val current = loadOrRehydrateLocked(projectId)
        val nextBookkeeping = current.bookkeepingCalls + 1

        if (current.workCalls >= 10 &&
            action.lowercase() == "status" &&
            requestedStatus == PlanPointStatus.IN_PROGRESS &&
            ((nextBookkeeping * 100) / (current.workCalls + nextBookkeeping)) > 15
        ) {
            val blockedBudget = current.copy(bookkeepingCalls = nextBookkeeping)
            saveStateSync(blockedBudget)
            return PlanOperationResult(
                ok = false,
                message = "Rejected (PS15): Bookkeeping share exceeded 15%. Engine advances routine status automatically; execute real work tools.",
                state = blockedBudget
            )
        }

        val normalizedAction = action.lowercase().trim()
        val working = current.points.toMutableList()
        val idx = working.indexOfFirst { it.id.equals(pointId.trim(), ignoreCase = true) }

        when (normalizedAction) {
            "add" -> {
                val title = newTitle?.trim().orEmpty()
                if (title.isBlank()) {
                    return PlanOperationResult(false, "Rejected: new point title cannot be blank.", current.copy(bookkeepingCalls = nextBookkeeping))
                }
                val candidateCheck = newCheckHint?.trim().orEmpty().ifBlank { "aio check" }
                if (candidateCheck.lowercase().startsWith("aio plan")) {
                    return PlanOperationResult(false, "Rejected: recursive 'aio plan' check command is not allowed.", current.copy(bookkeepingCalls = nextBookkeeping))
                }
                val newNum = (working.mapNotNull { it.id.removePrefix("P").toIntOrNull() }.maxOrNull() ?: working.size) + 1
                val added = PlanPoint(
                    id = pointId.takeIf { it.matches(Regex("P\\d+")) && working.none { p -> p.id == it } } ?: "P$newNum",
                    title = title,
                    status = PlanPointStatus.PENDING,
                    checkHint = candidateCheck,
                    deliverable = newDeliverable?.trim().orEmpty(),
                    reason = reason.trim()
                )
                val afterIdx = insertAfterId?.let { aid -> working.indexOfFirst { it.id.equals(aid, true) } } ?: -1
                if (afterIdx >= 0) working.add(afterIdx + 1, added) else working.add(added)
                val next = current.copy(
                    points = working,
                    bookkeepingCalls = nextBookkeeping,
                    recentChangeNotice = "Plan changed: added ${added.id} ${added.title}",
                    revertSnapshotPoints = current.points,
                    revertSnapshotPlanMd = current.planMarkdown
                )
                persistPlanFilesSync(next)
                return PlanOperationResult(true, "Added ${added.id} ${added.title}.", next)
            }

            "remove" -> {
                if (idx < 0) return PlanOperationResult(false, "Point $pointId not found.", current.copy(bookkeepingCalls = nextBookkeeping))
                val target = working[idx]
                // PS12: Removing a started point requires a reason
                if (target.status != PlanPointStatus.PENDING && reason.isBlank()) {
                    val rej = current.copy(bookkeepingCalls = nextBookkeeping)
                    saveStateSync(rej)
                    return PlanOperationResult(
                        ok = false,
                        message = "Rejected (PS12): Removing started point ${target.id} requires a non-empty reason.",
                        state = rej
                    )
                }
                working.removeAt(idx)
                val next = current.copy(
                    points = working,
                    activePointId = if (current.activePointId == target.id) working.firstOrNull { it.status == PlanPointStatus.PENDING }?.id else current.activePointId,
                    bookkeepingCalls = nextBookkeeping,
                    recentChangeNotice = "Plan changed: removed ${target.id} ${target.title}",
                    revertSnapshotPoints = current.points,
                    revertSnapshotPlanMd = current.planMarkdown
                )
                persistPlanFilesSync(next)
                return PlanOperationResult(true, "Removed ${target.id}.", next)
            }

            "reorder" -> {
                if (idx < 0) return PlanOperationResult(false, "Point $pointId not found.", current.copy(bookkeepingCalls = nextBookkeeping))
                val target = working[idx]
                if (target.status != PlanPointStatus.PENDING && reason.isBlank()) {
                    val rej = current.copy(bookkeepingCalls = nextBookkeeping)
                    saveStateSync(rej)
                    return PlanOperationResult(
                        ok = false,
                        message = "Rejected (PS12): Reordering started point ${target.id} requires a reason.",
                        state = rej
                    )
                }
                val dstIdx = (newIndex ?: working.lastIndex).coerceIn(0, working.lastIndex)
                working.removeAt(idx)
                working.add(dstIdx, target)
                val next = current.copy(
                    points = working,
                    bookkeepingCalls = nextBookkeeping,
                    recentChangeNotice = "Plan changed: moved ${target.id} to position ${dstIdx + 1}",
                    revertSnapshotPoints = current.points,
                    revertSnapshotPlanMd = current.planMarkdown
                )
                persistPlanFilesSync(next)
                return PlanOperationResult(true, "Reordered ${target.id}.", next)
            }

            "reword", "edit" -> {
                if (idx < 0) return PlanOperationResult(false, "Point $pointId not found.", current.copy(bookkeepingCalls = nextBookkeeping))
                val target = working[idx]
                val candidateCheck = newCheckHint?.trim()?.takeIf { it.isNotBlank() } ?: target.checkHint
                if (candidateCheck.lowercase().startsWith("aio plan")) {
                    return PlanOperationResult(false, "Rejected: recursive 'aio plan' check command is not allowed.", current.copy(bookkeepingCalls = nextBookkeeping))
                }
                val updated = target.copy(
                    title = newTitle?.trim()?.takeIf { it.isNotBlank() } ?: target.title,
                    checkHint = candidateCheck,
                    deliverable = newDeliverable?.trim()?.takeIf { it.isNotBlank() } ?: target.deliverable,
                    reason = reason.trim().ifBlank { target.reason }
                )
                working[idx] = updated
                val next = current.copy(
                    points = working,
                    bookkeepingCalls = nextBookkeeping,
                    recentChangeNotice = "Plan changed: updated ${updated.id} ${updated.title}",
                    revertSnapshotPoints = current.points,
                    revertSnapshotPlanMd = current.planMarkdown
                )
                persistPlanFilesSync(next)
                return PlanOperationResult(true, "Updated ${updated.id}.", next)
            }

            else -> {
                // Status transition
                if (idx < 0) {
                    val rej = current.copy(bookkeepingCalls = nextBookkeeping)
                    saveStateSync(rej)
                    return PlanOperationResult(false, "Point $pointId not found in docs/ROADMAP.md.", rej)
                }
                val target = working[idx]
                val nextSt = requestedStatus ?: when (normalizedAction) {
                    "block", "blocked" -> PlanPointStatus.BLOCKED
                    "done", "complete" -> PlanPointStatus.DONE
                    "skip", "skipped" -> PlanPointStatus.SKIPPED
                    "pending" -> PlanPointStatus.PENDING
                    else -> PlanPointStatus.IN_PROGRESS
                }

                when (nextSt) {
                    PlanPointStatus.IN_PROGRESS -> {
                        // PS9: One active at a time
                        val otherActive = working.firstOrNull {
                            it.id != target.id && (it.status == PlanPointStatus.IN_PROGRESS || it.status == PlanPointStatus.VERIFYING)
                        }
                        if (otherActive != null) {
                            val rej = current.copy(bookkeepingCalls = nextBookkeeping)
                            saveStateSync(rej)
                            return PlanOperationResult(
                                ok = false,
                                message = "Rejected (PS9): You are on ${otherActive.id} (${otherActive.title}). Finish or block it first.",
                                state = rej
                            )
                        }
                        // PS11: Earlier points must be DONE or SKIPPED
                        val earlierUnfinished = working.take(idx).firstOrNull {
                            it.status != PlanPointStatus.DONE && it.status != PlanPointStatus.SKIPPED
                        }
                        if (earlierUnfinished != null) {
                            val rej = current.copy(bookkeepingCalls = nextBookkeeping)
                            saveStateSync(rej)
                            return PlanOperationResult(
                                ok = false,
                                message = "Rejected (PS11): ${target.id} cannot start until ${earlierUnfinished.id} (${earlierUnfinished.title}) is [x] or [-] with a reason.",
                                state = rej
                            )
                        }
                        working[idx] = target.copy(status = PlanPointStatus.IN_PROGRESS)
                        ensurePointBriefExistsSync(projectId, working[idx])
                        val next = current.copy(
                            phase = PlanPhase.EXECUTE,
                            points = working,
                            activePointId = target.id,
                            bookkeepingCalls = nextBookkeeping
                        )
                        persistPlanFilesSync(next)
                        return PlanOperationResult(true, "${target.id} is now in progress.", next)
                    }

                    PlanPointStatus.SKIPPED -> {
                        if (reason.isBlank()) {
                            val rej = current.copy(bookkeepingCalls = nextBookkeeping)
                            saveStateSync(rej)
                            return PlanOperationResult(
                                ok = false,
                                message = "Rejected (PS2/PS11): Skipping ${target.id} requires a non-blank reason.",
                                state = rej
                            )
                        }
                        working[idx] = target.copy(status = PlanPointStatus.SKIPPED, reason = reason.trim())
                        val nextPendingIdx = working.indexOfFirst { it.status == PlanPointStatus.PENDING }
                        var nextActiveId: String? = null
                        if (nextPendingIdx >= 0) {
                            working[nextPendingIdx] = working[nextPendingIdx].copy(status = PlanPointStatus.IN_PROGRESS)
                            nextActiveId = working[nextPendingIdx].id
                            ensurePointBriefExistsSync(projectId, working[nextPendingIdx])
                        }
                        val nextPhase = if (nextPendingIdx >= 0) PlanPhase.EXECUTE else PlanPhase.VERIFY
                        val next = current.copy(
                            phase = nextPhase,
                            points = working,
                            activePointId = nextActiveId,
                            bookkeepingCalls = nextBookkeeping
                        )
                        persistPlanFilesSync(next)
                        return PlanOperationResult(true, "Skipped ${target.id}: $reason", next)
                    }

                    PlanPointStatus.BLOCKED -> {
                        val blockReason = reason.trim().ifBlank { "Blocked during execution" }
                        working[idx] = target.copy(status = PlanPointStatus.BLOCKED, reason = blockReason)
                        val next = current.copy(
                            points = working,
                            activePointId = target.id,
                            bookkeepingCalls = nextBookkeeping
                        )
                        persistPlanFilesSync(next)
                        return PlanOperationResult(true, "Marked ${target.id} blocked: $blockReason", next)
                    }

                    PlanPointStatus.DONE -> {
                        // PS11 order check
                        val earlierUnfinished = working.take(idx).firstOrNull {
                            it.status != PlanPointStatus.DONE && it.status != PlanPointStatus.SKIPPED
                        }
                        if (earlierUnfinished != null) {
                            val rej = current.copy(bookkeepingCalls = nextBookkeeping)
                            saveStateSync(rej)
                            return PlanOperationResult(
                                ok = false,
                                message = "Rejected (PS11): Cannot complete ${target.id} before ${earlierUnfinished.id}.",
                                state = rej
                            )
                        }

                        // Guard against recursive aio plan checkHint loops
                        if (target.checkHint.trim().lowercase().startsWith("aio plan")) {
                            val rej = current.copy(bookkeepingCalls = nextBookkeeping)
                            saveStateSync(rej)
                            return PlanOperationResult(
                                ok = false,
                                message = "Rejected: recursive 'aio plan' check command is not allowed.",
                                state = rej
                            )
                        }

                        // PS10: Distinct VERIFYING [~] state before DONE
                        working[idx] = target.copy(status = PlanPointStatus.VERIFYING)
                        val verifyingState = current.copy(
                            phase = PlanPhase.VERIFY,
                            points = working.toList(),
                            activePointId = target.id,
                            bookkeepingCalls = nextBookkeeping
                        )
                        saveStateSync(verifyingState)

                        val checkResult: Pair<Boolean, String> = if (verificationCheck != null) {
                            runCatching { verificationCheck(target) }.getOrElse {
                                false to (it.localizedMessage ?: "Verification check failed")
                            }
                        } else {
                            // Require real tool evidence (not empty / pure attestation)
                            val proof = evidence.trim()
                            when {
                                proof.isBlank() ->
                                    false to "Missing verification evidence or passing check for ${target.id} (${target.checkHint})."
                                !WorkPlanFacade.isAcceptableDoneEvidence(proof) ->
                                    false to "Rejected: evidence for ${target.id} is too weak or pure attestation. Cite tool output (e.g. dusk_check / preview_verify summary)."
                                else -> true to proof
                            }
                        }

                        if (!checkResult.first || checkResult.second.isBlank()) {
                            val failMsg = checkResult.second.ifBlank { "Check failed for ${target.id}" }
                            val newRetries = target.retryCount + 1
                            // PS13: 3 repair attempts on one point -> auto-block [!]
                            val failStatus = if (newRetries >= 3) PlanPointStatus.BLOCKED else PlanPointStatus.IN_PROGRESS
                            working[idx] = target.copy(
                                status = failStatus,
                                retryCount = newRetries,
                                reason = failMsg
                            )
                            val failedState = verifyingState.copy(
                                phase = PlanPhase.EXECUTE,
                                points = working,
                                activePointId = target.id
                            )
                            persistPlanFilesSync(failedState)
                            val suffix = if (failStatus == PlanPointStatus.BLOCKED) " (auto-blocked after 3 retries)" else ""
                            return PlanOperationResult(
                                ok = false,
                                message = "${target.id} not done: $failMsg$suffix",
                                state = failedState
                            )
                        }

                        val proof = evidence.trim().ifBlank { checkResult.second.trim() }
                        working[idx] = target.copy(
                            status = PlanPointStatus.DONE,
                            evidence = proof,
                            reason = ""
                        )
                        appendPointResultToBriefSync(projectId, working[idx], proof)

                        // PS14: Automatically start next pending point if one remains
                        val nextPendingIdx = working.indexOfFirst { it.status == PlanPointStatus.PENDING }
                        var nextActiveId: String? = null
                        if (nextPendingIdx >= 0) {
                            working[nextPendingIdx] = working[nextPendingIdx].copy(status = PlanPointStatus.IN_PROGRESS)
                            nextActiveId = working[nextPendingIdx].id
                            ensurePointBriefExistsSync(projectId, working[nextPendingIdx])
                        }
                        val nextPhase = if (nextPendingIdx >= 0) PlanPhase.EXECUTE else PlanPhase.REPORT
                        val doneState = verifyingState.copy(
                            phase = nextPhase,
                            points = working,
                            activePointId = nextActiveId
                        )
                        persistPlanFilesSync(doneState)
                        return PlanOperationResult(
                            ok = true,
                            message = "${target.id} verified and marked [x]: $proof",
                            state = doneState
                        )
                    }

                    else -> {
                        working[idx] = target.copy(status = nextSt)
                        val next = current.copy(points = working, bookkeepingCalls = nextBookkeeping)
                        persistPlanFilesSync(next)
                        return PlanOperationResult(true, "Updated ${target.id}.", next)
                    }
                }
            }
        }
    }

    /**
     * Guards every tool call before execution (PS9, PS11, Phase policy).
     */
    suspend fun guardToolExecution(
        projectId: String,
        toolName: String,
        targetPathOrCmd: String = "",
        explicitTargetPointId: String? = null,
        isPlanRun: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val state = loadOrRehydrateLocked(projectId)
            val normTool = toolName.lowercase().trim()
            val isPlanPhaseLocked = isPlanRun ||
                (state.points.isNotEmpty() && state.phase == PlanPhase.PLAN && state.awaitingApproval)

            // 1. Plan Phase Read-Only Guard (allow read-only shell commands; allow normal builds after dismissal)
            if (isPlanPhaseLocked && normTool in PLAN_MODE_MUTATION_TOOLS) {
                val allowedReadOnlyShell = (normTool == "shell" || normTool == "aio_shell") && isReadOnlyShellCommand(targetPathOrCmd)
                if (!allowedReadOnlyShell) {
                    return@withLock Result.failure(
                        IllegalStateException("Phase is PLAN. Tool '$normTool' is blocked until the user approves the plan.")
                    )
                }
            }

            // 2. If active point is BLOCKED [!], refuse further work mutations until resolved/skipped/retried
            val blocked = state.blockedPoint
            if (blocked != null && normTool in WORK_MUTATION_TOOLS) {
                return@withLock Result.failure(
                    IllegalStateException("${blocked.id} (${blocked.title}) is BLOCKED [!]: ${blocked.reason}. Retry, skip, or edit plan first.")
                )
            }

            // 3. PS9 Explicit point target guard
            val active = state.activePoint
            if (active != null && !explicitTargetPointId.isNullOrBlank() &&
                !explicitTargetPointId.equals(active.id, ignoreCase = true)
            ) {
                return@withLock Result.failure(
                    IllegalStateException("You are on ${active.id} (${active.title}). Finish or block it first — do not jump to $explicitTargetPointId.")
                )
            }

            // 4. PS9 Deliverable path guard (supports multi-line targetPathOrCmd for write_files_batch)
            if (active != null && normTool in WORK_MUTATION_TOOLS && targetPathOrCmd.isNotBlank()) {
                val sharedEntryFiles = setOf(
                    "build.gradle.kts", "build.gradle", "settings.gradle.kts",
                    "androidmanifest.xml", "mainactivity.kt", "index.html", "package.json"
                )
                val activeIdx = state.points.indexOfFirst { it.id == active.id }.coerceAtLeast(0)
                val candidatePaths = targetPathOrCmd.lines().map { it.trim() }.filter { it.isNotBlank() }
                for (pathItem in candidatePaths) {
                    val cleanTarget = pathItem.substringAfterLast('/').lowercase()
                    val mentionsInActive = active.deliverable.lowercase().contains(cleanTarget) ||
                        active.title.lowercase().contains(cleanTarget)
                    if (cleanTarget !in sharedEntryFiles && !mentionsInActive && cleanTarget.contains('.')) {
                        val laterMatch = state.points.drop(activeIdx + 1).firstOrNull { later ->
                            val d = later.deliverable.trim().lowercase()
                            d.isNotBlank() && (d == pathItem.lowercase() || d.substringAfterLast('/') == cleanTarget)
                        }
                        if (laterMatch != null) {
                            return@withLock Result.failure(
                                IllegalStateException("You are on ${active.id} (${active.title}). Finish or block it first before editing '$pathItem' (deliverable of ${laterMatch.id}).")
                            )
                        }
                    }
                }
            }

            Result.success(Unit)
        }
    }

    suspend fun recordToolOutcome(
        projectId: String,
        toolName: String,
        title: String,
        detail: String,
        durationMs: Long = 0L,
        ok: Boolean = true,
        syntaxOk: Boolean = true,
        targetPath: String = ""
    ): PlanState = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val current = loadOrRehydrateLocked(projectId)
            val normTool = toolName.lowercase().trim()
            val isPlanBookkeeping = normTool.startsWith("plan.") || normTool.startsWith("plan_")

            val updatedPoints = current.points.toMutableList()
            var activePt = current.activePoint

            // PS14: Engine starts first pending point automatically on first real work call if approved/not in plan mode
            if (!isPlanBookkeeping && activePt == null && current.phase != PlanPhase.PLAN && updatedPoints.isNotEmpty()) {
                val firstPendingIdx = updatedPoints.indexOfFirst { it.status == PlanPointStatus.PENDING }
                if (firstPendingIdx >= 0) {
                    updatedPoints[firstPendingIdx] = updatedPoints[firstPendingIdx].copy(status = PlanPointStatus.IN_PROGRESS)
                    activePt = updatedPoints[firstPendingIdx]
                    ensurePointBriefExistsSync(projectId, activePt)
                }
            }

            val ownerPointId = activePt?.id ?: "general"
            val entry = PlanActivityEntry(
                pointId = ownerPointId,
                toolName = toolName,
                title = title.ifBlank { toolName },
                detail = detail.take(240),
                durationMs = durationMs.coerceAtLeast(0L),
                ok = ok && syntaxOk
            )
            val newActivityMap = current.activityByPoint.toMutableMap()
            val existingList = newActivityMap[ownerPointId].orEmpty()
            newActivityMap[ownerPointId] = (existingList + entry).takeLast(50)

            // PS13: Track consecutive failures on the active point during EXECUTE; reset on success
            if (!isPlanBookkeeping && activePt != null && (normTool in WORK_MUTATION_TOOLS || normTool == "dusk_check" || normTool == "preview_verify")) {
                val ptIdx = updatedPoints.indexOfFirst { it.id == activePt.id }
                if (ptIdx >= 0) {
                    val curPt = updatedPoints[ptIdx]
                    if (!ok || !syntaxOk) {
                        if (normTool in WORK_MUTATION_TOOLS) {
                            val nextRetries = curPt.retryCount + 1
                            val nextStatus = if (nextRetries >= 3) PlanPointStatus.BLOCKED else curPt.status
                            updatedPoints[ptIdx] = curPt.copy(
                                status = nextStatus,
                                retryCount = nextRetries,
                                reason = detail.take(180).ifBlank { "Tool or syntax error ($toolName)" }
                            )
                        }
                    } else if (curPt.retryCount > 0 && curPt.status != PlanPointStatus.BLOCKED) {
                        updatedPoints[ptIdx] = curPt.copy(retryCount = 0, reason = "")
                    }
                }
            }

            val next = current.copy(
                points = updatedPoints,
                activePointId = updatedPoints.firstOrNull { it.status == PlanPointStatus.IN_PROGRESS || it.status == PlanPointStatus.VERIFYING }?.id
                    ?: activePt?.id,
                activityByPoint = newActivityMap,
                bookkeepingCalls = current.bookkeepingCalls + if (isPlanBookkeeping) 1 else 0,
                workCalls = current.workCalls + if (isPlanBookkeeping) 0 else 1
            )
            persistPlanFilesSync(next)
            appendActivityEntrySync(projectId, newActivityMap)
            next
        }
    }

    /**
     * Owner edits a point inline in the UI — marks notice for next model turn (Update 5 Section 4).
     */
    suspend fun handleOwnerEditPoint(
        projectId: String,
        pointId: String,
        newTitle: String,
        newCheckHint: String? = null
    ): PlanState = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val current = loadOrRehydrateLocked(projectId)
            val cleanTitle = newTitle.trim()
            if (cleanTitle.isBlank()) return@withLock current
            val updated = current.points.map { pt ->
                if (pt.id.equals(pointId, true)) {
                    pt.copy(
                        title = cleanTitle,
                        checkHint = newCheckHint?.trim()?.takeIf { it.isNotBlank() } ?: pt.checkHint,
                        ownerEdited = true
                    )
                } else pt
            }
            val notice = "$pointId: \"$cleanTitle\""
            val next = current.copy(
                points = updated,
                ownerEditedNotice = notice,
                recentChangeNotice = "Owner edited $pointId",
                revertSnapshotPoints = current.points,
                revertSnapshotPlanMd = current.planMarkdown
            )
            persistPlanFilesSync(next)
            next
        }
    }

    suspend fun revertLastPlanChange(projectId: String): PlanOperationResult = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val current = loadOrRehydrateLocked(projectId)
            val snapPts = current.revertSnapshotPoints
                ?: return@withLock PlanOperationResult(false, "Nothing to revert.", current)
            val next = current.copy(
                points = snapPts,
                planMarkdown = current.revertSnapshotPlanMd ?: current.planMarkdown,
                activePointId = snapPts.firstOrNull { it.status == PlanPointStatus.IN_PROGRESS }?.id,
                recentChangeNotice = "Reverted last plan change",
                revertSnapshotPoints = null,
                revertSnapshotPlanMd = null
            )
            persistPlanFilesSync(next)
            PlanOperationResult(true, "Reverted plan to previous snapshot.", next)
        }
    }

    suspend fun retryBlockedPoint(projectId: String, pointId: String): PlanState = withContext(Dispatchers.IO) {
        mutexFor(projectId).withLock {
            val current = loadOrRehydrateLocked(projectId)
            val updated = current.points.map { pt ->
                when {
                    pt.id.equals(pointId, true) -> pt.copy(status = PlanPointStatus.IN_PROGRESS, retryCount = 0, reason = "")
                    pt.status == PlanPointStatus.IN_PROGRESS || pt.status == PlanPointStatus.VERIFYING -> pt.copy(status = PlanPointStatus.PENDING)
                    else -> pt
                }
            }
            val activeId = updated.firstOrNull { it.id.equals(pointId, true) }?.id ?: pointId
            val next = current.copy(
                phase = PlanPhase.EXECUTE,
                points = updated,
                activePointId = activeId
            )
            persistPlanFilesSync(next)
            ensurePointBriefExistsSync(projectId, updated.firstOrNull { it.id == activeId } ?: return@withLock next)
            next
        }
    }

    suspend fun skipBlockedPoint(projectId: String, pointId: String, reason: String = "Skipped by user"): PlanOperationResult =
        updatePlanPoint(
            projectId = projectId,
            pointId = pointId,
            action = "status",
            requestedStatus = PlanPointStatus.SKIPPED,
            reason = reason
        )

    /**
     * PS6 / PS7: Write compact point brief `.aio/work/Pn.md` or scratchpad (`findings.md`, `decisions.md`).
     */
    suspend fun writeWorkDoc(projectId: String, name: String, content: String): File = withContext(Dispatchers.IO) {
        val root = vfs.projectDir(projectId)
        val workDir = File(root, ".aio/work").apply { mkdirs() }
        val cleanName = name.substringAfterLast('/').ifBlank { "notes.md" }
        val target = File(workDir, cleanName)
        target.writeText(ProjectFileCacheRepository.normalizeNewlines(content))
        target
    }

    suspend fun readWorkDoc(projectId: String, name: String): String = withContext(Dispatchers.IO) {
        val root = vfs.projectDir(projectId)
        val cleanName = name.substringAfterLast('/').ifBlank { "notes.md" }
        val target = File(root, ".aio/work/$cleanName")
        if (target.exists() && target.isFile) target.readText() else ""
    }

    /**
     * PS4 / PS5: Tail recitation block injected at the VERY END of every model turn.
     */
    suspend fun buildTailRecitation(projectId: String, consumeOwnerNotice: Boolean = false): String =
        withContext(Dispatchers.IO) {
            mutexFor(projectId).withLock {
                val state = loadOrRehydrateLocked(projectId)
                if (state.points.isEmpty()) return@withLock ""
                val active = state.activePoint
                val nextPending = state.points.firstOrNull { it.status == PlanPointStatus.PENDING }
                val doneCount = state.points.count { it.status == PlanPointStatus.DONE || it.status == PlanPointStatus.SKIPPED }
                val briefMd = active?.let {
                    val f = File(vfs.projectDir(projectId), ".aio/work/${it.id}.md")
                    if (f.exists() && f.isFile) f.readText() else ""
                }.orEmpty().take(900)
                val findings = File(vfs.projectDir(projectId), ".aio/work/findings.md").let {
                    if (it.exists() && it.isFile) it.readText() else ""
                }.take(500)

                val ownerNotice = state.ownerEditedNotice
                if (consumeOwnerNotice && ownerNotice != null) {
                    val cleared = state.copy(ownerEditedNotice = null)
                    saveStateSync(cleared)
                    writeCanonicalPlanStateSync(cleared)
                }

                buildString {
                    append("\n[PLAN GOAL & STATE — ACTIVE PLAN RECITATION — PHASE: ").append(state.phase.name).append("]\n")
                    if (ownerNotice != null) {
                        append("OWNER EDIT NOTICE: Owner edited ").append(ownerNotice).append(". You MUST follow this edit.\n")
                    }
                    if (doneCount > 0) {
                        val doneIds = state.points.filter { it.status == PlanPointStatus.DONE || it.status == PlanPointStatus.SKIPPED }
                            .joinToString(", ") { "${it.id}${it.status.checkbox}" }
                        append("Completed/Skipped (").append(doneCount).append('/').append(state.points.size).append("): ").append(doneIds).append('\n')
                    }
                    if (active != null) {
                        append("CURRENT ACTIVE POINT: ").append(active.status.checkbox).append(' ')
                            .append(active.id).append(' ').append(active.title)
                        if (active.checkHint.isNotBlank()) append(" (check: ").append(active.checkHint).append(')')
                        if (active.deliverable.isNotBlank()) append(" [deliverable: ").append(active.deliverable).append(']')
                        append('\n')
                        if (briefMd.isNotBlank()) {
                            append("Point Brief (.aio/work/").append(active.id).append(".md):\n").append(briefMd.trim()).append('\n')
                        } else {
                            append("Tip (PS6): Before editing, save a short 3–6 line point brief to `.aio/work/").append(active.id).append(".md` (via `save_memory` or `write_file`).\n")
                        }
                    }
                    val pending = state.points.filter { it.status == PlanPointStatus.PENDING || it.status == PlanPointStatus.BLOCKED }
                    if (pending.isNotEmpty()) {
                        append("Remaining points:\n")
                        pending.forEach { pt ->
                            append("  - ").append(pt.status.checkbox).append(' ').append(pt.id).append(' ').append(pt.title).append('\n')
                        }
                    }
                    if (findings.isNotBlank()) {
                        append("Recent Findings (.aio/work/findings.md):\n").append(findings.trim()).append('\n')
                    }
                    when {
                        state.phase == PlanPhase.PLAN ->
                            append("Phase Instruction: Finish plan via `plan.create` (>=4 points + PLAN.md) and pause for user Proceed approval. Do NOT mutate code files yet.")
                        active != null -> {
                            val nextLabel = nextPending?.id ?: "subsequent points"
                            append("You are on ").append(active.id).append(": ").append(active.title)
                                .append(". Your next action must advance ").append(active.id)
                                .append(". Do not start ").append(nextLabel).append('.')
                        }
                        else -> append("All roadmap points complete. Run final verification checks and report attachments cleanly.")
                    }
                }.trim()
            }
        }

    fun formatRoadmapForDisplay(state: PlanState): String = buildString {
        append("Phase: ").append(state.phase.label)
        append(" · ").append(state.points.count { it.status == PlanPointStatus.DONE }).append('/').append(state.points.size).append(" done")
        append(" · Bookkeeping ").append(state.bookkeepingSharePercent).append("%\n\n")
        state.points.forEach { pt ->
            append("- ").append(pt.status.checkbox).append(' ').append(pt.id).append(' ').append(pt.title)
            if (pt.checkHint.isNotBlank()) append(" (check: ").append(pt.checkHint).append(')')
            if (pt.evidence.isNotBlank()) append(" [proof: ").append(pt.evidence.take(80)).append(']')
            if (pt.reason.isNotBlank()) append(" [reason: ").append(pt.reason.take(80)).append(']')
            append('\n')
        }
    }

    private suspend fun persistPlanFilesSync(state: PlanState) {
        saveStateSync(state)
        val rmText = serializeRoadmapMarkdown(state.planTitle, state.points)
        vfs.writeDocFile(state.projectId, "ROADMAP.md", rmText)
        if (state.planMarkdown.isNotBlank()) {
            vfs.writeDocFile(state.projectId, "PLAN.md", state.planMarkdown)
        }
        val root = vfs.projectDir(state.projectId)
        val activeId = state.activePointId ?: state.activePoint?.id.orEmpty()
        runCatching {
            val manifestFile = File(root, AioSandboxVfs.MANIFEST_FILENAME)
            if (manifestFile.exists()) {
                val m = VfsManifest.fromJson(manifestFile.readText())
                if (m != null && m.activePointId != activeId) {
                    vfs.updateManifest(state.projectId) { it.copy(activePointId = activeId) }
                }
            }
        }
        writePlanMetaSync(
            projectId = state.projectId,
            awaitingApproval = state.awaitingApproval,
            dismissed = false
        )
        writeCanonicalPlanStateSync(state)
    }

    private fun saveStateSync(state: PlanState) {
        statesByProject[state.projectId] = state
        _activePlanState.value = state
    }

    private fun writeCanonicalPlanStateSync(state: PlanState) {
        runCatching {
            val root = vfs.projectDir(state.projectId)
            val stateFile = File(root, ".aio/work/plan_state.json")
            stateFile.parentFile?.mkdirs()
            val ptsArr = JSONArray()
            state.points.forEach { pt ->
                ptsArr.put(
                    JSONObject()
                        .put("id", pt.id)
                        .put("title", pt.title)
                        .put("status", pt.status.name)
                        .put("checkHint", pt.checkHint)
                        .put("deliverable", pt.deliverable)
                        .put("retryCount", pt.retryCount)
                        .put("reason", pt.reason)
                        .put("evidence", pt.evidence)
                        .put("ownerEdited", pt.ownerEdited)
                )
            }
            val payload = JSONObject()
                .put("planTitle", state.planTitle)
                .put("phase", state.phase.name)
                .put("activePointId", state.activePointId ?: JSONObject.NULL)
                .put("awaitingApproval", state.awaitingApproval)
                .put("planApproved", state.planApproved)
                .put("bookkeepingCalls", state.bookkeepingCalls)
                .put("workCalls", state.workCalls)
                .put("ownerEditedNotice", state.ownerEditedNotice ?: JSONObject.NULL)
                .put("points", ptsArr)
                .put("updatedAtMillis", System.currentTimeMillis())
            stateFile.writeText(payload.toString(2))
        }
    }

    private fun readCanonicalPlanStateSync(projectId: String): PlanState? = runCatching {
        val root = vfs.projectDir(projectId)
        val stateFile = File(root, ".aio/work/plan_state.json")
        if (!stateFile.exists() || !stateFile.isFile) return@runCatching null
        val obj = JSONObject(stateFile.readText())
        val ptsArr = obj.optJSONArray("points") ?: JSONArray()
        val pts = mutableListOf<PlanPoint>()
        for (i in 0 until ptsArr.length()) {
            val item = ptsArr.optJSONObject(i) ?: continue
            val statusName = item.optString("status", PlanPointStatus.PENDING.name)
            val status = runCatching { PlanPointStatus.valueOf(statusName) }.getOrDefault(PlanPointStatus.PENDING)
            pts += PlanPoint(
                id = item.optString("id", "P${i + 1}"),
                title = item.optString("title", ""),
                status = status,
                checkHint = item.optString("checkHint", "aio check"),
                deliverable = item.optString("deliverable", ""),
                retryCount = item.optInt("retryCount", 0),
                reason = item.optString("reason", ""),
                evidence = item.optString("evidence", ""),
                ownerEdited = item.optBoolean("ownerEdited", false)
            )
        }
        val phaseName = obj.optString("phase", PlanPhase.PLAN.name)
        val phase = runCatching { PlanPhase.valueOf(phaseName) }.getOrDefault(PlanPhase.PLAN)
        val activePointId = obj.optString("activePointId", "").takeIf { it.isNotBlank() && it != "null" }
        val ownerNotice = obj.optString("ownerEditedNotice", "").takeIf { it.isNotBlank() && it != "null" }
        PlanState(
            projectId = projectId,
            planTitle = obj.optString("planTitle", "Implementation Plan"),
            phase = phase,
            points = pts,
            activePointId = activePointId,
            awaitingApproval = obj.optBoolean("awaitingApproval", false),
            planApproved = obj.optBoolean("planApproved", false),
            bookkeepingCalls = obj.optInt("bookkeepingCalls", 0),
            workCalls = obj.optInt("workCalls", 0),
            ownerEditedNotice = ownerNotice
        )
    }.getOrNull()

    private fun writePlanMetaSync(projectId: String, awaitingApproval: Boolean, dismissed: Boolean) {
        runCatching {
            val root = vfs.projectDir(projectId)
            val metaFile = File(root, ".aio/work/plan_meta.json")
            metaFile.parentFile?.mkdirs()
            metaFile.writeText(
                JSONObject()
                    .put("awaitingApproval", awaitingApproval)
                    .put("dismissed", dismissed)
                    .put("updatedAtMillis", System.currentTimeMillis())
                    .toString()
            )
        }
    }

    private fun readPlanMetaSync(projectId: String): JSONObject? = runCatching {
        val root = vfs.projectDir(projectId)
        val metaFile = File(root, ".aio/work/plan_meta.json")
        if (metaFile.exists() && metaFile.isFile) JSONObject(metaFile.readText()) else null
    }.getOrNull()

    private fun ensurePointBriefExistsSync(projectId: String, point: PlanPoint) {
        val root = vfs.projectDir(projectId)
        val workDir = File(root, ".aio/work").apply { mkdirs() }
        val briefFile = File(workDir, "${point.id}.md")
        if (!briefFile.exists()) {
            briefFile.writeText(
                buildString {
                    append("# Point Brief — ").append(point.id).append(": ").append(point.title).append("\n\n")
                    append("- **Check**: `").append(point.checkHint.ifBlank { "aio check" }).append("`\n")
                    if (point.deliverable.isNotBlank()) {
                        append("- **Deliverable**: `").append(point.deliverable).append("`\n")
                    }
                    append("- **Approach**: Focus strictly on ").append(point.title).append(" in small modular patches.\n")
                }
            )
        }
    }

    private fun appendPointResultToBriefSync(projectId: String, point: PlanPoint, evidence: String) {
        val root = vfs.projectDir(projectId)
        val workDir = File(root, ".aio/work").apply { mkdirs() }
        val briefFile = File(workDir, "${point.id}.md")
        val existing = if (briefFile.exists()) briefFile.readText() else "# Point Brief — ${point.id}: ${point.title}\n"
        if (!existing.contains("## Verification Result")) {
            briefFile.writeText(
                existing.trimEnd() + "\n\n## Verification Result\n- Status: [x] Done\n- Evidence: $evidence\n"
            )
        }
    }

    private fun appendActivityEntrySync(projectId: String, map: Map<String, List<PlanActivityEntry>>) {
        val root = vfs.projectDir(projectId)
        val file = File(root, ".aio/activity.json")
        file.parentFile?.mkdirs()
        runCatching {
            val obj = JSONObject()
            map.forEach { (pointId, entries) ->
                val arr = JSONArray()
                entries.forEach { e ->
                    arr.put(JSONObject().apply {
                        put("id", e.id)
                        put("pointId", e.pointId)
                        put("toolName", e.toolName)
                        put("title", e.title)
                        put("detail", e.detail)
                        put("durationMs", e.durationMs)
                        put("ok", e.ok)
                        put("timestampMillis", e.timestampMillis)
                    })
                }
                obj.put(pointId, arr)
            }
            file.writeText(obj.toString(2))
        }
    }

    private fun readActivityLogSync(projectId: String): Map<String, List<PlanActivityEntry>> {
        val root = vfs.projectDir(projectId)
        val file = File(root, ".aio/activity.json")
        if (!file.exists()) return emptyMap()
        return runCatching {
            val obj = JSONObject(file.readText())
            val out = linkedMapOf<String, List<PlanActivityEntry>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val ptId = keys.next()
                val arr = obj.optJSONArray(ptId) ?: continue
                val list = mutableListOf<PlanActivityEntry>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    list += PlanActivityEntry(
                        id = item.optString("id"),
                        pointId = item.optString("pointId", ptId),
                        toolName = item.optString("toolName"),
                        title = item.optString("title"),
                        detail = item.optString("detail"),
                        durationMs = item.optLong("durationMs", 0L),
                        ok = item.optBoolean("ok", true),
                        timestampMillis = item.optLong("timestampMillis", 0L)
                    )
                }
                out[ptId] = list
            }
            out
        }.getOrElse { emptyMap() }
    }
}
