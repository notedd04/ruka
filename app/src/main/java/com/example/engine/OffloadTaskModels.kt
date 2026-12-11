package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

enum class OffloadPhase(val label: String) {
    QUEUED("Queued"),
    PROVISIONING("Provisioning"),
    PLANNING("Planning"),
    BUILDING("Building"),
    PLAYTESTING("Playtesting"),
    REPAIRING("Repairing"),
    VERIFIED("Verified"),
    FAILED("Failed");

    val isTerminal: Boolean get() = this == VERIFIED || this == FAILED

    companion object {
        fun fromWire(raw: String): OffloadPhase =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: QUEUED
    }
}

enum class OffloadRunnerMode(val label: String) {
    CODESPACE_DAEMON("Codespace Daemon"),
    GITHUB_ACTIONS("GitHub Actions"),
    HYBRID("Hybrid Cloud");

    companion object {
        fun fromWire(raw: String): OffloadRunnerMode = when (raw.trim().uppercase()) {
            "CODESPACE_DAEMON", "CODESPACE" -> CODESPACE_DAEMON
            "GITHUB_ACTIONS", "ACTIONS" -> GITHUB_ACTIONS
            else -> HYBRID
        }
    }
}

data class OffloadStep(
    val id: String,
    val title: String,
    val status: String // pending, in_progress, done, failed
)

data class OffloadActivityItem(
    val seq: Long,
    val timestampIso: String,
    val kind: String, // tool, build, verify, commit, fallback
    val summary: String
)

data class OffloadVerificationReport(
    val passed: Boolean = false,
    val syntaxOk: Boolean = false,
    val consoleErrors: List<String> = emptyList(),
    val overlapIssues: List<String> = emptyList(),
    val nonBlankCanvas: Boolean = false,
    val summary: String = ""
)

data class OffloadedTaskState(
    val taskId: String,
    val conversationId: String,
    val messageId: String,
    val title: String,
    val prompt: String,
    val targetType: String,
    val repoFullName: String,
    val runnerMode: OffloadRunnerMode = OffloadRunnerMode.HYBRID,
    val phase: OffloadPhase = OffloadPhase.QUEUED,
    val seq: Long = 1L,
    val lastEtag: String = "",
    val reasoningSummary: String = "Preparing private cloud workspace...",
    val steps: List<OffloadStep> = emptyList(),
    val activity: List<OffloadActivityItem> = emptyList(),
    val screenshotPaths: List<String> = emptyList(),
    val localScreenshotPaths: List<String> = emptyList(),
    val verification: OffloadVerificationReport = OffloadVerificationReport(),
    val artifactRepoPath: String = "",
    val localArtifactPath: String = "",
    val localCreationId: String = "",
    val workflowRunUrl: String = "",
    val codespaceName: String = "",
    val errorMessage: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class WorkspaceRepoStatus(
    val configured: Boolean = false,
    val repoFullName: String = "",
    val htmlUrl: String = "",
    val isPrivate: Boolean = true,
    val bootstrapped: Boolean = false,
    val syncedSecretNames: List<String> = emptyList(),
    val lastSyncedMillis: Long = 0L,
    val statusDetail: String = "Connect GitHub to create private aio-workspace repo"
)

object OffloadJsonCodec {
    fun encodeSteps(steps: List<OffloadStep>): String = JSONArray().apply {
        steps.forEach { s ->
            put(JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("status", s.status)
            })
        }
    }.toString()

    fun decodeSteps(raw: String): List<OffloadStep> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    OffloadStep(
                        id = o.optString("id", "step_$i"),
                        title = o.optString("title", "Step"),
                        status = o.optString("status", "pending")
                    )
                )
            }
        }
    }

    fun encodeActivity(items: List<OffloadActivityItem>): String = JSONArray().apply {
        items.takeLast(24).forEach { a ->
            put(JSONObject().apply {
                put("seq", a.seq)
                put("ts", a.timestampIso)
                put("kind", a.kind)
                put("summary", a.summary)
            })
        }
    }.toString()

    fun decodeActivity(raw: String): List<OffloadActivityItem> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    OffloadActivityItem(
                        seq = o.optLong("seq", i.toLong()),
                        timestampIso = o.optString("ts", o.optString("timestampIso", "")),
                        kind = o.optString("kind", "tool"),
                        summary = o.optString("summary", "")
                    )
                )
            }
        }
    }

    fun encodeStringList(items: List<String>): String = JSONArray().apply {
        items.forEach { put(it) }
    }.toString()

    fun decodeStringList(raw: String): List<String> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotBlank()) add(item)
            }
        }
    }

    fun encodeVerification(v: OffloadVerificationReport): String = JSONObject().apply {
        put("passed", v.passed)
        put("syntaxOk", v.syntaxOk)
        put("consoleErrors", JSONArray(v.consoleErrors))
        put("overlapIssues", JSONArray(v.overlapIssues))
        put("nonBlankCanvas", v.nonBlankCanvas)
        put("summary", v.summary)
    }.toString()

    fun decodeVerification(raw: String): OffloadVerificationReport {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return OffloadVerificationReport()
        return OffloadVerificationReport(
            passed = o.optBoolean("passed", false),
            syntaxOk = o.optBoolean("syntaxOk", false),
            consoleErrors = decodeStringList(o.optJSONArray("consoleErrors")?.toString().orEmpty()),
            overlapIssues = decodeStringList(o.optJSONArray("overlapIssues")?.toString().orEmpty()),
            nonBlankCanvas = o.optBoolean("nonBlankCanvas", false),
            summary = o.optString("summary", "")
        )
    }

    fun parseRemoteStateJson(
        rawJson: String,
        existing: OffloadedTaskState,
        newEtag: String = existing.lastEtag
    ): OffloadedTaskState {
        val root = JSONObject(rawJson)
        val remoteSeq = root.optLong("seq", existing.seq)
        val phase = OffloadPhase.fromWire(root.optString("phase", existing.phase.name))
        val mode = OffloadRunnerMode.fromWire(root.optString("runnerMode", existing.runnerMode.name))
        val stepsArr = root.optJSONArray("steps")
        val parsedSteps = if (stepsArr != null) decodeSteps(stepsArr.toString()) else existing.steps
        val actArr = root.optJSONArray("activity")
        val parsedAct = if (actArr != null) decodeActivity(actArr.toString()) else existing.activity
        val shotsArr = root.optJSONArray("screenshots")
        val parsedShots = if (shotsArr != null) decodeStringList(shotsArr.toString()) else existing.screenshotPaths
        val verObj = root.optJSONObject("verification")
        val parsedVer = if (verObj != null) decodeVerification(verObj.toString()) else existing.verification

        return existing.copy(
            seq = maxOf(existing.seq, remoteSeq),
            phase = phase,
            runnerMode = mode,
            lastEtag = newEtag,
            reasoningSummary = root.optString("reasoningSummary", existing.reasoningSummary).ifBlank { existing.reasoningSummary },
            steps = parsedSteps,
            activity = parsedAct,
            screenshotPaths = parsedShots,
            verification = parsedVer,
            artifactRepoPath = root.optString("artifactPath", existing.artifactRepoPath).ifBlank { existing.artifactRepoPath },
            workflowRunUrl = root.optString("workflowRunUrl", existing.workflowRunUrl),
            errorMessage = root.optString("error", existing.errorMessage),
            updatedAtMillis = System.currentTimeMillis()
        )
    }
}
