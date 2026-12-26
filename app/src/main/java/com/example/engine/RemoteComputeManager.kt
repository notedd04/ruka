package com.example.engine

import com.example.core.security.EncryptedKeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class CodespaceSummary(
    val name: String,
    val displayName: String,
    val repository: String,
    val branch: String,
    val state: String,
    val machineName: String,
    val webUrl: String,
    val lastUsedAt: String,
    val idleTimeoutMinutes: Int = 30,
    val hasUncommittedChanges: Boolean = false,
    val aheadCount: Int = 0,
    val behindCount: Int = 0,
    val daemonUrl: String = ""
)

data class CodespaceMachineSpec(
    val name: String,
    val displayName: String,
    val cpus: Int,
    val memoryGb: Int,
    val storageGb: Int,
    val prebuildAvailable: Boolean = false
)

data class CodespaceEnsureOutcome(
    val codespace: CodespaceSummary,
    val actionTaken: String,
    val daemonUrl: String = "",
    val daemonReachable: Boolean = false,
    val note: String = ""
)

data class GithubRepoSummary(
    val fullName: String,
    val privateRepo: Boolean,
    val defaultBranch: String,
    val updatedAt: String,
    val htmlUrl: String
)

data class ComputeBridgeHealth(
    val configured: Boolean = false,
    val reachable: Boolean = false,
    val latencyMs: Long = 0L,
    val statusLabel: String = "Not configured",
    val detail: String = "Add a Colab tunnel or local runner URL to offload heavy builds."
)

data class GithubDeviceCodePrompt(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSec: Int,
    val intervalSec: Int
)

sealed interface GithubDevicePollOutcome {
    data object Pending : GithubDevicePollOutcome
    data class SlowDown(val newIntervalSec: Int) : GithubDevicePollOutcome
    data class Authorized(val accessToken: String) : GithubDevicePollOutcome
    data class Error(val message: String) : GithubDevicePollOutcome
}

data class RemoteComputeState(
    val githubConnected: Boolean = false,
    val githubUsername: String = "",
    val codespaces: List<CodespaceSummary> = emptyList(),
    val githubRepos: List<GithubRepoSummary> = emptyList(),
    val codespacesStatus: String = "Connect GitHub to list or launch cloud dev boxes",
    val bridgeHealth: ComputeBridgeHealth = ComputeBridgeHealth(),
    val workspaceRepo: WorkspaceRepoStatus = WorkspaceRepoStatus(),
    val offloadedTasks: List<OffloadedTaskState> = emptyList(),
    val isBusy: Boolean = false,
    val lastTaskOutput: String = ""
)

/**
 * Friendly, professional Remote Compute hub connecting GitHub Codespaces and Google Colab / Labs
 * companion runners without requiring advanced CLI setup.
 */
class RemoteComputeManager(
    private val keyVault: EncryptedKeyVault,
    private val httpClient: OkHttpClient,
    private val patProvider: () -> String = { keyVault.getCustomKey(GITHUB_PAT_ALIAS) }
) {
    fun hasGithubToken(): Boolean = patProvider().isNotBlank()

    fun saveGithubToken(token: String) {
        keyVault.saveCustomKey(GITHUB_PAT_ALIAS, token.trim())
    }

    fun clearGithubToken() {
        keyVault.saveCustomKey(GITHUB_PAT_ALIAS, "")
    }

    suspend fun startGithubDeviceFlow(clientId: String): Result<GithubDeviceCodePrompt> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanClientId = clientId.trim()
            require(cleanClientId.isNotBlank()) { "GitHub OAuth App Client ID is required for browser device authorization." }
            val formBody = "client_id=${URLEncoder.encode(cleanClientId, "UTF-8")}&scope=${URLEncoder.encode("repo workflow codespace delete_repo read:user", "UTF-8")}"
                .toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType())
            val req = Request.Builder()
                .url("https://github.com/login/device/code")
                .header("Accept", "application/json")
                .header("User-Agent", "AIO-Mobile/3.2")
                .post(formBody)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("GitHub Device Flow HTTP ${resp.code}: ${raw.take(160)}")
                }
                val obj = JSONObject(raw)
                val err = obj.optString("error")
                if (err.isNotBlank()) {
                    throw IllegalStateException(obj.optString("error_description").ifBlank { err })
                }
                GithubDeviceCodePrompt(
                    deviceCode = obj.getString("device_code"),
                    userCode = obj.getString("user_code"),
                    verificationUri = obj.optString("verification_uri", "https://github.com/login/device"),
                    expiresInSec = obj.optInt("expires_in", 900),
                    intervalSec = obj.optInt("interval", 5).coerceAtLeast(3)
                )
            }
        }
    }

    suspend fun pollGithubDeviceFlowStep(clientId: String, deviceCode: String): GithubDevicePollOutcome = withContext(Dispatchers.IO) {
        runCatching {
            val cleanClientId = clientId.trim()
            val formBody = ("client_id=${URLEncoder.encode(cleanClientId, "UTF-8")}" +
                "&device_code=${URLEncoder.encode(deviceCode.trim(), "UTF-8")}" +
                "&grant_type=${URLEncoder.encode("urn:ietf:params:oauth:grant-type:device_code", "UTF-8")}")
                .toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType())
            val req = Request.Builder()
                .url("https://github.com/login/oauth/access_token")
                .header("Accept", "application/json")
                .header("User-Agent", "AIO-Mobile/3.2")
                .post(formBody)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                    ?: return@use GithubDevicePollOutcome.Error("Unexpected response HTTP ${resp.code}")
                val token = obj.optString("access_token")
                if (token.isNotBlank()) {
                    return@use GithubDevicePollOutcome.Authorized(token)
                }
                when (val err = obj.optString("error")) {
                    "authorization_pending" -> GithubDevicePollOutcome.Pending
                    "slow_down" -> GithubDevicePollOutcome.SlowDown(obj.optInt("interval", 8).coerceAtLeast(5))
                    "expired_token" -> GithubDevicePollOutcome.Error("Authorization code expired. Try again.")
                    "access_denied" -> GithubDevicePollOutcome.Error("Authorization cancelled.")
                    else -> GithubDevicePollOutcome.Error(obj.optString("error_description").ifBlank { err.ifBlank { "Authorization failed" } })
                }
            }
        }.getOrElse { err ->
            GithubDevicePollOutcome.Error(err.localizedMessage ?: "Network error polling GitHub")
        }
    }

    suspend fun refreshCodespaces(): Result<Pair<String, List<CodespaceSummary>>> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Add a GitHub token with the codespace scope first." }

            val userReq = Request.Builder()
                .url("https://api.github.com/user")
                .header("Authorization", "Bearer $pat")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "AIO-Mobile/3.1")
                .build()
            val username = httpClient.newCall(userReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    throw IllegalStateException("GitHub auth HTTP ${resp.code}: ${msg.ifBlank { "invalid or expired token" }}")
                }
                JSONObject(raw).optString("login", "github-user")
            }

            val csReq = Request.Builder()
                .url("https://api.github.com/user/codespaces")
                .header("Authorization", "Bearer $pat")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "AIO-Mobile/3.1")
                .build()
            val list = httpClient.newCall(csReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    throw IllegalStateException("Codespaces HTTP ${resp.code}: ${msg.ifBlank { "check token codespace permission" }}")
                }
                parseCodespacesResponse(raw)
            }
            username to list
        }
    }

    suspend fun listUserRepos(limit: Int = 12): Result<List<GithubRepoSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Connect GitHub first." }
            val bounded = limit.coerceIn(1, 50)
            val req = Request.Builder()
                .url("https://api.github.com/user/repos?sort=updated&per_page=$bounded&affiliation=owner,collaborator,organization_member")
                .header("Authorization", "Bearer $pat")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "AIO-Mobile/3.2")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    throw IllegalStateException("GitHub Repos HTTP ${resp.code}: ${msg.ifBlank { "check repo scope" }}")
                }
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val fullName = obj.optString("full_name")
                        if (fullName.isBlank()) continue
                        add(
                            GithubRepoSummary(
                                fullName = fullName,
                                privateRepo = obj.optBoolean("private", false),
                                defaultBranch = obj.optString("default_branch", "main"),
                                updatedAt = obj.optString("updated_at", "").take(10),
                                htmlUrl = obj.optString("html_url", "https://github.com/$fullName")
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun getCodespace(codespaceName: String): Result<CodespaceSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Connect GitHub Codespaces first." }
            val cleanName = codespaceName.trim()
            require(cleanName.isNotBlank()) { "Codespace name is required." }
            val encodedName = encodePathSegment(cleanName)
            val req = githubReq("https://api.github.com/user/codespaces/$encodedName", pat)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    throw IllegalStateException("Inspect Codespace HTTP ${resp.code}: ${msg.ifBlank { "failed" }}")
                }
                parseSingleCodespace(JSONObject(raw))
            }
        }
    }

    suspend fun listAvailableMachines(
        ownerSlashRepo: String,
        ref: String = ""
    ): Result<List<CodespaceMachineSpec>> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Connect GitHub Codespaces first." }
            val clean = ownerSlashRepo.trim().trim('/')
            require(clean.count { it == '/' } == 1 && !clean.contains("..")) {
                "Provide repository as owner/repo."
            }
            val query = if (ref.isNotBlank()) "?ref=${URLEncoder.encode(ref.trim(), "UTF-8")}" else ""
            val req = githubReq("https://api.github.com/repos/$clean/codespaces/machines$query", pat)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    throw IllegalStateException("Codespace machines HTTP ${resp.code}: ${msg.ifBlank { "failed" }}")
                }
                val arr = JSONObject(raw).optJSONArray("machines") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val name = o.optString("name").trim()
                        if (name.isBlank()) continue
                        val memBytes = o.optLong("memory_in_bytes", 0L)
                        val diskBytes = o.optLong("storage_in_bytes", 0L)
                        add(
                            CodespaceMachineSpec(
                                name = name,
                                displayName = o.optString("display_name").ifBlank { name },
                                cpus = o.optInt("cpus", 2),
                                memoryGb = (memBytes / (1024L * 1024L * 1024L)).toInt().coerceAtLeast(2),
                                storageGb = (diskBytes / (1024L * 1024L * 1024L)).toInt().coerceAtLeast(16),
                                prebuildAvailable = o.optBoolean("prebuild_availability_ready", false)
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun updateCodespace(
        codespaceName: String,
        machine: String = "",
        displayName: String = "",
        idleTimeoutMinutes: Int? = null
    ): Result<CodespaceSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Connect GitHub Codespaces first." }
            val cleanName = codespaceName.trim()
            require(cleanName.isNotBlank()) { "Codespace name is required." }
            val payload = JSONObject().apply {
                if (machine.isNotBlank()) put("machine", machine.trim())
                if (displayName.isNotBlank()) put("display_name", displayName.trim().take(48))
                if (idleTimeoutMinutes != null) put("idle_timeout_minutes", idleTimeoutMinutes.coerceIn(5, 240))
            }.toString()
            val req = githubReq("https://api.github.com/user/codespaces/${encodePathSegment(cleanName)}", pat)
                .patch(payload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    throw IllegalStateException("Update Codespace HTTP ${resp.code}: ${msg.ifBlank { "failed" }}")
                }
                parseSingleCodespace(JSONObject(raw))
            }
        }
    }

    suspend fun exportCodespaceChanges(
        codespaceName: String,
        createBranch: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Connect GitHub Codespaces first." }
            val cleanName = codespaceName.trim()
            require(cleanName.isNotBlank()) { "Codespace name is required." }
            val encodedName = encodePathSegment(cleanName)
            val body = JSONObject().apply {
                put("create_branch", createBranch)
            }.toString()
            val postReq = githubReq("https://api.github.com/user/codespaces/$encodedName/exports", pat)
                .post(body.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(postReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    throw IllegalStateException("Export Codespace HTTP ${resp.code}: ${msg.ifBlank { "failed" }}")
                }
                val o = JSONObject(raw)
                val branch = o.optString("branch")
                val state = o.optString("state", "requested")
                if (branch.isNotBlank()) "Exported Codespace $cleanName to branch $branch ($state)"
                else "Triggered export for Codespace $cleanName ($state)"
            }
        }
    }

    suspend fun probeCodespaceDaemon(
        codespaceName: String,
        customBridgeUrl: String = ""
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val candidates = buildList {
            val cleanBridge = normalizeHttpUrl(customBridgeUrl).trimEnd('/')
            if (cleanBridge.isNotBlank()) add(cleanBridge)
            val cleanName = codespaceName.trim()
            if (cleanName.isNotBlank()) {
                add("https://$cleanName-8765.app.github.dev")
            }
        }.distinct()
        for (base in candidates) {
            val ok = runCatching {
                val req = Request.Builder()
                    .url("$base/health")
                    .header("User-Agent", "AIO-Mobile/3.2")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val body = resp.body?.string().orEmpty()
                    body.contains("status") && (body.contains("ok") || body.contains("codespace"))
                }
            }.getOrDefault(false)
            if (ok) return@withContext base to true
        }
        (candidates.firstOrNull().orEmpty()) to false
    }

    /**
     * Full autonomous Codespace resolver: prefers an existing Available/Starting Codespace for the repo,
     * wakes a Stopped/Shutdown Codespace automatically, OR creates and boots a brand-new Codespace
     * without requiring the user to explicitly state "create" or "start".
     */
    suspend fun ensureCodespace(
        ownerSlashRepo: String = "",
        ref: String = "",
        preferredMachine: String = "",
        autoStart: Boolean = true,
        waitMs: Long = 12_000L,
        customBridgeUrl: String = ""
    ): Result<CodespaceEnsureOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Connect GitHub (with repo & codespace scopes) in Settings > Compute first." }

            val (_, allCodespaces) = refreshCodespaces().getOrThrow()
            var targetRepo = ownerSlashRepo.trim().trim('/')
            if (targetRepo.isBlank()) {
                val existingUsable = selectBestCodespace(allCodespaces)
                if (existingUsable != null) {
                    targetRepo = existingUsable.repository
                } else {
                    val repos = listUserRepos(limit = 10).getOrDefault(emptyList())
                    targetRepo = repos.firstOrNull { it.fullName.endsWith("/${WorkspaceTemplates.WORKSPACE_REPO_NAME}") }?.fullName
                        ?: repos.firstOrNull()?.fullName
                        ?: ""
                }
            }

            val repoCandidates = if (targetRepo.isNotBlank()) {
                allCodespaces.filter { it.repository.equals(targetRepo, ignoreCase = true) }
            } else {
                allCodespaces
            }

            var current = selectBestCodespace(repoCandidates)
            var actionTaken: String
            var note = ""

            if (current == null) {
                require(targetRepo.count { it == '/' } == 1) {
                    "No existing Codespace or target repository found. Create or specify an owner/repo first."
                }
                current = createCodespaceForRepo(
                    ownerSlashRepo = targetRepo,
                    ref = ref,
                    machine = preferredMachine
                ).getOrThrow()
                actionTaken = "created_and_started"
                note = "Created new Codespace ${current.displayName} on $targetRepo."
            } else if (isStoppedOrSleeping(current.state) && autoStart) {
                controlCodespace(current.name, "start").getOrThrow()
                actionTaken = "woke_existing"
                note = "Woke stopped Codespace ${current.displayName}."
                current = getCodespace(current.name).getOrDefault(current.copy(state = "Starting"))
            } else if (isStartingState(current.state)) {
                actionTaken = "already_starting"
                note = "Codespace ${current.displayName} is already starting."
            } else {
                actionTaken = "reused_available"
                note = "Codespace ${current.displayName} is already ${current.state}."
            }

            var active = current ?: throw IllegalStateException("Codespace unavailable.")
            val deadline = System.currentTimeMillis() + waitMs.coerceIn(0L, 25_000L)
            while (!active.state.equals("Available", ignoreCase = true) &&
                System.currentTimeMillis() < deadline
            ) {
                kotlinx.coroutines.delay(2_200L)
                val refreshed = getCodespace(active.name).getOrNull() ?: break
                active = refreshed
                if (refreshed.state.equals("Available", ignoreCase = true) ||
                    isTerminalDeadState(refreshed.state)
                ) {
                    break
                }
            }
            current = active

            val (daemonUrl, reachable) = if (current.state.equals("Available", ignoreCase = true)) {
                probeCodespaceDaemon(current.name, customBridgeUrl)
            } else {
                (normalizeHttpUrl(customBridgeUrl).trimEnd('/').ifBlank {
                    "https://${current.name}-8765.app.github.dev"
                }) to false
            }

            CodespaceEnsureOutcome(
                codespace = current.copy(daemonUrl = daemonUrl),
                actionTaken = actionTaken,
                daemonUrl = daemonUrl,
                daemonReachable = reachable,
                note = note
            )
        }
    }

    suspend fun controlCodespace(codespaceName: String, action: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Connect GitHub Codespaces before controlling an environment." }
            val cleanName = codespaceName.trim()
            require(cleanName.isNotBlank()) { "Codespace name is required." }
            val normalizedAction = when (action.trim().lowercase()) {
                "create", "new" -> {
                    if (cleanName.contains('/')) {
                        val created = createCodespaceForRepo(cleanName).getOrThrow()
                        return@runCatching "Created Codespace ${created.name} for ${created.repository} (${created.state})"
                    }
                    throw IllegalArgumentException("To create a Codespace, specify repository as owner/repo.")
                }
                "ensure" -> {
                    val outcome = if (cleanName.contains('/')) {
                        ensureCodespace(ownerSlashRepo = cleanName).getOrThrow()
                    } else {
                        val existing = getCodespace(cleanName).getOrNull()
                        if (existing != null && isStoppedOrSleeping(existing.state)) {
                            controlCodespace(cleanName, "start").getOrThrow()
                            val refreshed = getCodespace(cleanName).getOrDefault(existing.copy(state = "Starting"))
                            return@runCatching "Started Codespace ${refreshed.name} (${refreshed.state})"
                        } else if (existing != null) {
                            return@runCatching "Codespace ${existing.name} is ${existing.state}"
                        } else {
                            ensureCodespace().getOrThrow()
                        }
                    }
                    return@runCatching "${outcome.note} State=${outcome.codespace.state}"
                }
                "start", "resume", "wake" -> "start"
                "stop", "pause", "sleep" -> "stop"
                "delete", "remove", "destroy" -> "delete"
                else -> throw IllegalArgumentException("Unsupported Codespace action: $action")
            }

            if (normalizedAction == "start") {
                val preState = getCodespace(cleanName).getOrNull()?.state.orEmpty()
                if (preState.equals("Available", ignoreCase = true) || isStartingState(preState)) {
                    return@runCatching "Codespace $cleanName is already $preState"
                }
            }

            val encodedName = encodePathSegment(cleanName)
            val reqBuilder = githubReq("", pat)
            val req = if (normalizedAction == "delete") {
                reqBuilder
                    .url("https://api.github.com/user/codespaces/$encodedName")
                    .delete()
                    .build()
            } else {
                reqBuilder
                    .url("https://api.github.com/user/codespaces/$encodedName/$normalizedAction")
                    .post("{}".toRequestBody("application/json; charset=UTF-8".toMediaType()))
                    .build()
            }
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    if (normalizedAction == "start" && (resp.code == 409 || resp.code == 422)) {
                        val refreshed = getCodespace(cleanName).getOrNull()
                        if (refreshed != null && (refreshed.state.equals("Available", true) || isStartingState(refreshed.state))) {
                            return@runCatching "Codespace $cleanName is already ${refreshed.state}"
                        }
                    }
                    throw IllegalStateException("GitHub $normalizedAction HTTP ${resp.code}: ${msg.ifBlank { "failed" }}")
                }
                if (normalizedAction == "delete") {
                    "Deleted Codespace $cleanName"
                } else {
                    val newState = runCatching { JSONObject(raw).optString("state") }.getOrNull().orEmpty()
                    "Codespace $cleanName -> $normalizedAction (${newState.ifBlank { "requested" }})"
                }
            }
        }
    }

    suspend fun createCodespaceForRepo(
        ownerSlashRepo: String,
        ref: String = "",
        machine: String = ""
    ): Result<CodespaceSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = patProvider()
            require(pat.isNotBlank()) { "Connect GitHub Codespaces before creating an environment." }
            val clean = ownerSlashRepo.trim().trim('/')
            require(clean.count { it == '/' } == 1 && !clean.contains("..")) {
                "Provide repository as owner/repo."
            }
            val resolvedBranch = ref.trim().ifBlank { resolveDefaultBranch(pat, clean) }
            val chosenMachine = machine.trim().ifBlank {
                val machines = listAvailableMachines(clean, resolvedBranch).getOrDefault(emptyList())
                machines.firstOrNull { it.cpus in 2..4 && it.memoryGb >= 8 }?.name
                    ?: machines.firstOrNull()?.name.orEmpty()
            }
            val body = JSONObject().apply {
                put("ref", resolvedBranch)
                if (chosenMachine.isNotBlank()) put("machine", chosenMachine)
                put("idle_timeout_minutes", 30)
            }.toString()
            val req = githubReq("https://api.github.com/repos/$clean/codespaces", pat)
                .post(body.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    if (resp.code == 409 || resp.code == 422 || msg.contains("limit", ignoreCase = true) || msg.contains("already", ignoreCase = true)) {
                        val existing = listRepoCodespaces(clean)
                        val reusable = selectBestCodespace(existing)
                        if (reusable != null) {
                            if (isStoppedOrSleeping(reusable.state)) {
                                controlCodespace(reusable.name, "start")
                                return@use getCodespace(reusable.name).getOrDefault(reusable.copy(state = "Starting"))
                            }
                            return@use reusable
                        }
                    }
                    throw IllegalStateException("Create Codespace HTTP ${resp.code}: ${msg.ifBlank { "failed" }}")
                }
                parseSingleCodespace(JSONObject(raw), fallbackRepo = clean, fallbackBranch = resolvedBranch)
            }
        }
    }

    private fun githubReq(url: String, pat: String): Request.Builder {
        val b = Request.Builder()
            .header("Authorization", "Bearer $pat")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "AIO-Mobile/3.2")
        if (url.isNotBlank()) b.url(url)
        return b
    }

    private fun encodePathSegment(raw: String): String =
        URLEncoder.encode(raw.trim(), "UTF-8").replace("+", "%20")

    private fun resolveDefaultBranch(pat: String, repoFullName: String): String =
        runCatching {
            httpClient.newCall(githubReq("https://api.github.com/repos/$repoFullName", pat).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) "main"
                else JSONObject(resp.body?.string().orEmpty()).optString("default_branch", "main").ifBlank { "main" }
            }
        }.getOrDefault("main")

    private fun listRepoCodespaces(repoFullName: String): List<CodespaceSummary> =
        runCatching {
            val pat = patProvider()
            if (pat.isBlank()) return@runCatching emptyList()
            httpClient.newCall(githubReq("https://api.github.com/repos/$repoFullName/codespaces", pat).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) emptyList() else parseCodespacesResponse(resp.body?.string().orEmpty())
            }
        }.getOrDefault(emptyList())

    private fun selectBestCodespace(list: List<CodespaceSummary>): CodespaceSummary? {
        val usable = list.filterNot { isTerminalDeadState(it.state) }
        if (usable.isEmpty()) return null
        return usable.firstOrNull { it.state.equals("Available", ignoreCase = true) }
            ?: usable.firstOrNull { isStartingState(it.state) }
            ?: usable.firstOrNull()
    }

    private fun isStoppedOrSleeping(state: String): Boolean {
        val s = state.trim().lowercase()
        return s == "shutdown" || s == "stopped" || s == "suspended" || s == "unknown"
    }

    private fun isStartingState(state: String): Boolean {
        val s = state.trim().lowercase()
        return "start" in s || "rebuild" in s || "queue" in s || "provision" in s || "creat" in s || "await" in s
    }

    private fun isTerminalDeadState(state: String): Boolean {
        val s = state.trim().lowercase()
        return "delet" in s || "archiv" in s || "fail" in s
    }

    suspend fun checkBridgeHealth(rawUrl: String): ComputeBridgeHealth = withContext(Dispatchers.IO) {
        val clean = normalizeHttpUrl(rawUrl)
        if (clean.isBlank()) {
            return@withContext ComputeBridgeHealth(
                configured = false,
                reachable = false,
                statusLabel = "Not configured",
                detail = "Paste a Colab ngrok/cloudflared tunnel URL or local companion host."
            )
        }
        val healthUrl = if (clean.endsWith("/health")) clean else "${clean.trimEnd('/')}/health"
        val started = System.nanoTime()
        runCatching {
            val req = Request.Builder()
                .url(healthUrl)
                .header("User-Agent", "AIO-Mobile/3.1")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val ms = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
                if (resp.isSuccessful) {
                    ComputeBridgeHealth(
                        configured = true,
                        reachable = true,
                        latencyMs = ms,
                        statusLabel = "Connected · ${ms}ms",
                        detail = "Bridge online at $clean"
                    )
                } else {
                    ComputeBridgeHealth(
                        configured = true,
                        reachable = false,
                        latencyMs = ms,
                        statusLabel = "HTTP ${resp.code}",
                        detail = "Bridge responded with HTTP ${resp.code} at $healthUrl"
                    )
                }
            }
        }.getOrElse { err ->
            ComputeBridgeHealth(
                configured = true,
                reachable = false,
                latencyMs = 0L,
                statusLabel = "Unreachable",
                detail = err.localizedMessage ?: "Could not connect to $clean"
            )
        }
    }

    suspend fun runBridgeTask(
        rawUrl: String,
        taskType: String,
        payload: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = normalizeHttpUrl(rawUrl)
            require(clean.isNotBlank()) { "Set a Remote Compute Bridge URL in Settings first." }
            val runUrl = "${clean.trimEnd('/')}/run"
            val bodyJson = JSONObject().apply {
                put("task", taskType.trim().ifBlank { "python" })
                put("payload", payload)
                put("source", "aio-mobile")
            }.toString()
            val req = Request.Builder()
                .url(runUrl)
                .header("User-Agent", "AIO-Mobile/3.1")
                .post(bodyJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Remote Bridge HTTP ${resp.code}: ${raw.take(180)}")
                }
                val parsed = runCatching { JSONObject(raw) }.getOrNull()
                parsed?.optString("output")?.takeIf { it.isNotBlank() }
                    ?: parsed?.optString("result")?.takeIf { it.isNotBlank() }
                    ?: raw.ifBlank { "Remote task completed (HTTP ${resp.code})." }
            }
        }
    }

    companion object {
        const val GITHUB_PAT_ALIAS = "github_codespaces_pat"
        const val GITHUB_PAT_CREATE_URL =
            "https://github.com/settings/tokens/new?scopes=repo,workflow,codespace,delete_repo,read:user&description=AIO%20Mobile%20Autonomous%20Workspace"
        const val GITHUB_CODESPACES_WEB_URL = "https://github.com/codespaces"
        const val GOOGLE_COLAB_NEW_URL = "https://colab.research.google.com/#create=true"
        const val GOOGLE_AI_STUDIO_URL = "https://aistudio.google.com/"

        val COLAB_BRIDGE_SNIPPET: String = """
            # Paste into a Google Colab cell and run -> copy the trycloudflare.com URL into AIO Settings
            !pip -q install fastapi uvicorn pyyaml
            !wget -q https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64 -O /tmp/cloudflared && chmod +x /tmp/cloudflared
            import subprocess, threading, time, io, contextlib, re, uvicorn
            from fastapi import FastAPI
            from fastapi.middleware.cors import CORSMiddleware
            from pydantic import BaseModel

            app = FastAPI()
            app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_methods=["*"], allow_headers=["*"])

            class RunReq(BaseModel):
                task: str = "python"
                payload: str = ""
                source: str = "aio-mobile"

            @app.get("/health")
            def health():
                return {"status": "ok", "runtime": "colab"}

            @app.post("/run")
            def run_task(req: RunReq):
                buf = io.StringIO()
                if req.task == "shell":
                    out = subprocess.check_output(req.payload, shell=True, stderr=subprocess.STDOUT, text=True, timeout=60)
                    return {"output": out}
                with contextlib.redirect_stdout(buf):
                    exec(req.payload, {"__name__": "__main__"})
                return {"output": buf.getvalue() or "OK"}

            threading.Thread(target=lambda: uvicorn.run(app, host="0.0.0.0", port=8765, log_level="warning"), daemon=True).start()
            proc = subprocess.Popen(["/tmp/cloudflared", "tunnel", "--url", "http://127.0.0.1:8765"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            for line in proc.stdout:
                m = re.search(r"https://[a-z0-9-]+\.trycloudflare\.com", line)
                if m:
                    print("AIO COLAB BRIDGE URL:", m.group(0))
                    break
        """.trimIndent()

        fun normalizeHttpUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            return if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }

        fun parseSingleCodespace(
            obj: JSONObject,
            fallbackRepo: String = "",
            fallbackBranch: String = ""
        ): CodespaceSummary {
            val repo = obj.optJSONObject("repository")?.optString("full_name").orEmpty().ifBlank { fallbackRepo }
            val gitStatus = obj.optJSONObject("git_status")
            val branch = gitStatus?.optString("ref").orEmpty().ifBlank { fallbackBranch }
            val machine = obj.optJSONObject("machine")?.optString("display_name")
                ?.ifBlank { obj.optJSONObject("machine")?.optString("name").orEmpty() }
                .orEmpty()
            return CodespaceSummary(
                name = obj.optString("name"),
                displayName = obj.optString("display_name").ifBlank { obj.optString("name") },
                repository = repo,
                branch = branch,
                state = obj.optString("state", "Unknown"),
                machineName = machine,
                webUrl = obj.optString("web_url", GITHUB_CODESPACES_WEB_URL),
                lastUsedAt = obj.optString("last_used_at", ""),
                idleTimeoutMinutes = obj.optInt("idle_timeout_minutes", 30),
                hasUncommittedChanges = gitStatus?.optBoolean("has_uncommitted_changes", false) ?: false,
                aheadCount = gitStatus?.optInt("ahead", 0) ?: 0,
                behindCount = gitStatus?.optInt("behind", 0) ?: 0
            )
        }

        fun parseCodespacesResponse(rawJson: String): List<CodespaceSummary> {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("codespaces") ?: JSONArray()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(parseSingleCodespace(obj))
                }
            }
        }
    }
}
