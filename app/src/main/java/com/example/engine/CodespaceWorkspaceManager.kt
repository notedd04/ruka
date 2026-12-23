package com.example.engine

import android.content.Context
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.GitHubSealedBoxCrypto
import com.example.core.security.SecretProviderKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.SecureRandom

data class GitHubReleaseInfo(
    val id: Long,
    val tagName: String,
    val name: String,
    val htmlUrl: String,
    val uploadUrlTemplate: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val assetCount: Int,
    val uploadedAssetUrls: List<String> = emptyList()
)

data class PrivateRepoInfo(
    val id: Long,
    val fullName: String,
    val owner: String,
    val name: String,
    val htmlUrl: String,
    val defaultBranch: String,
    val isPrivate: Boolean
)

data class SecretSyncReport(
    val repoFullName: String,
    val codespaceSynced: List<String>,
    val actionsSynced: List<String>,
    val skippedReason: String = ""
)

data class WorkflowRunSummary(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String,
    val htmlUrl: String,
    val updatedAt: String,
    val artifactsUrl: String
)

class CodespaceWorkspaceManager(
    private val appContext: Context,
    private val keyVault: EncryptedKeyVault,
    private val httpClient: OkHttpClient
) {
    private val computeManager: RemoteComputeManager by lazy {
        RemoteComputeManager(keyVault, httpClient)
    }

    private fun requirePat(): String {
        val pat = keyVault.getCustomKey(RemoteComputeManager.GITHUB_PAT_ALIAS).trim()
        require(pat.isNotBlank()) { "Connect a GitHub token (repo, workflow, codespace) in Settings > Compute first." }
        return pat
    }

    fun getOrCreateDaemonToken(repoFullName: String): String {
        val scopeKey = repoFullName.trim().ifBlank { WorkspaceTemplates.WORKSPACE_REPO_NAME }
        val alias = "codespace_daemon_token_$scopeKey"
        val existing = keyVault.getCustomKey(alias).trim()
        if (existing.isNotBlank()) return existing
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val generated = bytes.joinToString("") { "%02x".format(it) }
        keyVault.saveCustomKey(alias, generated)
        return generated
    }

    private fun githubReq(url: String, pat: String, extraHeaders: Map<String, String> = emptyMap()): Request.Builder {
        val b = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $pat")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "AIO-Mobile/3.2")
        extraHeaders.forEach { (k, v) -> b.header(k, v) }
        return b
    }

    suspend fun fetchUsername(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            httpClient.newCall(githubReq("https://api.github.com/user", pat).get().build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("GitHub user HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                JSONObject(raw).optString("login").ifBlank { throw IllegalStateException("Empty GitHub login") }
            }
        }
    }

    suspend fun ensurePrivateWorkspaceRepo(): Result<PrivateRepoInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val owner = fetchUsername().getOrThrow()
            val repoName = WorkspaceTemplates.WORKSPACE_REPO_NAME
            val getReq = githubReq("https://api.github.com/repos/$owner/$repoName", pat).get().build()
            httpClient.newCall(getReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    return@runCatching parseRepoInfo(JSONObject(raw), owner, repoName)
                }
                if (resp.code != 404) {
                    throw IllegalStateException("GitHub repo check HTTP ${resp.code}: ${extractMessage(raw)}")
                }
            }

            val createBody = JSONObject().apply {
                put("name", repoName)
                put("description", "AIO Mobile private autonomous workspace (reasoning traces, checkpoints, verified artifacts)")
                put("private", true)
                put("auto_init", true)
            }.toString()
            val createReq = githubReq("https://api.github.com/user/repos", pat)
                .post(createBody.toRequestBody(JSON_MEDIA))
                .build()
            httpClient.newCall(createReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val hint = if (resp.code == 403 || resp.code == 404) {
                        " Ensure your GitHub token includes 'repo' and 'workflow' scopes."
                    } else ""
                    throw IllegalStateException("Create private repo HTTP ${resp.code}: ${extractMessage(raw)}$hint")
                }
                parseRepoInfo(JSONObject(raw), owner, repoName)
            }
        }
    }

    suspend fun createRepository(
        name: String,
        description: String = "Created by AIO Mobile autonomous workspace",
        isPrivate: Boolean = true
    ): Result<PrivateRepoInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val owner = fetchUsername().getOrThrow()
            val cleanName = name.trim().replace(Regex("[^A-Za-z0-9._-]"), "-").trim('-')
            require(cleanName.isNotBlank()) { "Repository name is required." }

            val createBody = JSONObject().apply {
                put("name", cleanName)
                put("description", description.ifBlank { "Created by AIO Mobile" })
                put("private", isPrivate)
                put("auto_init", true)
            }.toString()
            val createReq = githubReq("https://api.github.com/user/repos", pat)
                .post(createBody.toRequestBody(JSON_MEDIA))
                .build()
            httpClient.newCall(createReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Create repo HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                parseRepoInfo(JSONObject(raw), owner, cleanName)
            }
        }
    }

    suspend fun deleteRepository(ownerSlashRepo: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val clean = ownerSlashRepo.trim().trim('/')
            require(clean.count { it == '/' } == 1 && !clean.contains("..")) {
                "Provide repository as owner/repo."
            }
            val delReq = githubReq("https://api.github.com/repos/$clean", pat)
                .delete()
                .build()
            httpClient.newCall(delReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Delete repo HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                "Deleted repository $clean"
            }
        }
    }

    suspend fun listRepositories(limit: Int = 20): Result<List<PrivateRepoInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val safeLimit = limit.coerceIn(1, 50)
            val req = githubReq("https://api.github.com/user/repos?sort=updated&per_page=$safeLimit", pat)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("List repos HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val full = obj.optString("full_name")
                        val ownerPart = full.substringBefore('/', "")
                        val namePart = full.substringAfter('/', obj.optString("name"))
                        add(parseRepoInfo(obj, ownerPart, namePart))
                    }
                }
            }
        }
    }

    suspend fun writeRepoFile(
        ownerSlashRepo: String,
        path: String,
        content: String,
        branch: String = "",
        commitMessage: String = "Update $path via AIO"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val cleanRepo = ownerSlashRepo.trim().trim('/')
            require(cleanRepo.count { it == '/' } == 1 && !cleanRepo.contains("..")) {
                "Provide repository as owner/repo."
            }
            val cleanPath = path.trim().trimStart('/')
            require(cleanPath.isNotBlank() && !cleanPath.contains("..")) {
                "Invalid repository file path."
            }
            val targetBranch = branch.trim().ifBlank { resolveDefaultBranch(pat, cleanRepo) }
            upsertRepoFile(
                pat = pat,
                repoFullName = cleanRepo,
                branch = targetBranch,
                path = cleanPath,
                bytes = content.toByteArray(Charsets.UTF_8),
                commitMessage = commitMessage.ifBlank { "Update $cleanPath" },
                skipIfUnchanged = false
            )
            "Committed $cleanPath to $cleanRepo@$targetBranch"
        }
    }

    suspend fun createBranch(
        ownerSlashRepo: String,
        newBranch: String,
        fromBranch: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val cleanRepo = ownerSlashRepo.trim().trim('/')
            require(cleanRepo.count { it == '/' } == 1 && !cleanRepo.contains("..")) {
                "Provide repository as owner/repo."
            }
            val cleanNew = newBranch.trim().removePrefix("refs/heads/")
            require(cleanNew.isNotBlank() && !cleanNew.contains(' ')) { "Valid branch name required." }
            val sourceBranch = fromBranch.trim().ifBlank { resolveDefaultBranch(pat, cleanRepo) }
            val getRefReq = githubReq("https://api.github.com/repos/$cleanRepo/git/ref/heads/${URLEncoder.encode(sourceBranch, "UTF-8")}", pat)
                .get()
                .build()
            val sha = httpClient.newCall(getRefReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Source branch HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                JSONObject(raw).optJSONObject("object")?.optString("sha").orEmpty()
            }
            require(sha.isNotBlank()) { "Could not resolve HEAD SHA for $sourceBranch." }

            val body = JSONObject().apply {
                put("ref", "refs/heads/$cleanNew")
                put("sha", sha)
            }.toString()
            val createReq = githubReq("https://api.github.com/repos/$cleanRepo/git/refs", pat)
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
            httpClient.newCall(createReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Create branch HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                "Created branch $cleanNew from $sourceBranch on $cleanRepo"
            }
        }
    }

    suspend fun createPullRequest(
        ownerSlashRepo: String,
        title: String,
        head: String,
        base: String = "",
        body: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val cleanRepo = ownerSlashRepo.trim().trim('/')
            require(cleanRepo.count { it == '/' } == 1 && !cleanRepo.contains("..")) {
                "Provide repository as owner/repo."
            }
            val targetBase = base.trim().ifBlank { resolveDefaultBranch(pat, cleanRepo) }
            val payload = JSONObject().apply {
                put("title", title.trim().ifBlank { "AIO Updates from $head" })
                put("head", head.trim())
                put("base", targetBase)
                if (body.isNotBlank()) put("body", body)
            }.toString()
            val req = githubReq("https://api.github.com/repos/$cleanRepo/pulls", pat)
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Create PR HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                val obj = JSONObject(raw)
                "Opened PR #${obj.optInt("number")}: ${obj.optString("html_url")}"
            }
        }
    }

    suspend fun triggerWorkflow(
        ownerSlashRepo: String,
        workflowIdOrFile: String,
        ref: String = "",
        inputs: JSONObject? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val cleanRepo = ownerSlashRepo.trim().trim('/')
            require(cleanRepo.count { it == '/' } == 1 && !cleanRepo.contains("..")) {
                "Provide repository as owner/repo."
            }
            val cleanWf = workflowIdOrFile.trim()
            require(cleanWf.isNotBlank()) { "Workflow filename or ID required." }
            val targetRef = ref.trim().ifBlank { resolveDefaultBranch(pat, cleanRepo) }
            val payload = JSONObject().apply {
                put("ref", targetRef)
                if (inputs != null && inputs.length() > 0) put("inputs", inputs)
            }.toString()
            val encodedWf = URLEncoder.encode(cleanWf, "UTF-8").replace("+", "%20")
            val req = githubReq(
                "https://api.github.com/repos/$cleanRepo/actions/workflows/$encodedWf/dispatches",
                pat
            ).post(payload.toRequestBody(JSON_MEDIA)).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Trigger workflow HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                "Dispatched workflow $cleanWf on $cleanRepo@$targetRef"
            }
        }
    }

    suspend fun syncProjectTreeToGitHub(
        ownerSlashRepo: String,
        files: Map<String, ByteArray>,
        commitMessage: String = "Sync Dusk project workspace",
        branch: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val cleanRepo = ownerSlashRepo.trim().trim('/')
            require(cleanRepo.count { it == '/' } == 1 && !cleanRepo.contains("..")) {
                "Provide repository as owner/repo."
            }
            require(files.isNotEmpty()) { "No project files to sync." }
            val targetBranch = branch.trim().ifBlank { resolveDefaultBranch(pat, cleanRepo) }

            val encodedBranch = URLEncoder.encode(targetBranch, "UTF-8").replace("+", "%20")
            val refReq = githubReq("https://api.github.com/repos/$cleanRepo/git/ref/heads/$encodedBranch", pat)
                .get()
                .build()
            val headSha = httpClient.newCall(refReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Git ref HTTP ${resp.code}: ${extractMessage(raw)}")
                JSONObject(raw).optJSONObject("object")?.optString("sha").orEmpty()
            }
            require(headSha.isNotBlank()) { "Empty HEAD SHA for $cleanRepo@$targetBranch" }

            val commitReq = githubReq("https://api.github.com/repos/$cleanRepo/git/commits/$headSha", pat)
                .get()
                .build()
            val baseTreeSha = httpClient.newCall(commitReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Git commit HTTP ${resp.code}: ${extractMessage(raw)}")
                JSONObject(raw).optJSONObject("tree")?.optString("sha").orEmpty()
            }
            require(baseTreeSha.isNotBlank()) { "Could not resolve base tree SHA." }

            val treeArr = JSONArray()
            files.forEach { (rawPath, bytes) ->
                val cleanPath = rawPath.trim().trimStart('/')
                if (cleanPath.isBlank() || cleanPath.contains("..")) return@forEach
                val blobBody = JSONObject().apply {
                    put("content", GitHubSealedBoxCrypto.encodeBase64(bytes))
                    put("encoding", "base64")
                }.toString()
                val blobReq = githubReq("https://api.github.com/repos/$cleanRepo/git/blobs", pat)
                    .post(blobBody.toRequestBody(JSON_MEDIA))
                    .build()
                val blobSha = httpClient.newCall(blobReq).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException("Blob $cleanPath HTTP ${resp.code}: ${extractMessage(raw)}")
                    JSONObject(raw).optString("sha")
                }
                treeArr.put(
                    JSONObject().apply {
                        put("path", cleanPath)
                        put("mode", "100644")
                        put("type", "blob")
                        put("sha", blobSha)
                    }
                )
            }

            val treePayload = JSONObject().apply {
                put("base_tree", baseTreeSha)
                put("tree", treeArr)
            }.toString()
            val newTreeSha = httpClient.newCall(
                githubReq("https://api.github.com/repos/$cleanRepo/git/trees", pat)
                    .post(treePayload.toRequestBody(JSON_MEDIA))
                    .build()
            ).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Git tree HTTP ${resp.code}: ${extractMessage(raw)}")
                JSONObject(raw).optString("sha")
            }

            val newCommitPayload = JSONObject().apply {
                put("message", commitMessage.ifBlank { "Sync Dusk project workspace" })
                put("tree", newTreeSha)
                put("parents", JSONArray().put(headSha))
            }.toString()
            val newCommitSha = httpClient.newCall(
                githubReq("https://api.github.com/repos/$cleanRepo/git/commits", pat)
                    .post(newCommitPayload.toRequestBody(JSON_MEDIA))
                    .build()
            ).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Git commit create HTTP ${resp.code}: ${extractMessage(raw)}")
                JSONObject(raw).optString("sha")
            }

            val patchRefPayload = JSONObject().apply {
                put("sha", newCommitSha)
                put("force", false)
            }.toString()
            httpClient.newCall(
                githubReq("https://api.github.com/repos/$cleanRepo/git/refs/heads/$encodedBranch", pat)
                    .patch(patchRefPayload.toRequestBody(JSON_MEDIA))
                    .build()
            ).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Update ref HTTP ${resp.code}: ${extractMessage(raw)}")
            }
            "Committed ${treeArr.length()} files to $cleanRepo@$targetBranch (${newCommitSha.take(7)})"
        }
    }

    suspend fun listWorkflowRunsAndArtifacts(
        ownerSlashRepo: String,
        limit: Int = 5
    ): Result<List<WorkflowRunSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val cleanRepo = ownerSlashRepo.trim().trim('/')
            require(cleanRepo.count { it == '/' } == 1 && !cleanRepo.contains("..")) {
                "Provide repository as owner/repo."
            }
            val safeLimit = limit.coerceIn(1, 15)
            val req = githubReq("https://api.github.com/repos/$cleanRepo/actions/runs?per_page=$safeLimit", pat)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Actions runs HTTP ${resp.code}: ${extractMessage(raw)}")
                val runs = JSONObject(raw).optJSONArray("workflow_runs") ?: JSONArray()
                buildList {
                    for (i in 0 until runs.length()) {
                        val o = runs.optJSONObject(i) ?: continue
                        val runId = o.optLong("id")
                        add(
                            WorkflowRunSummary(
                                id = runId,
                                name = o.optString("name", "Workflow"),
                                status = o.optString("status", "unknown"),
                                conclusion = o.optString("conclusion", ""),
                                htmlUrl = o.optString("html_url", ""),
                                updatedAt = o.optString("updated_at", ""),
                                artifactsUrl = "https://github.com/$cleanRepo/actions/runs/$runId"
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun fetchWorkflowRunDiagnostics(
        ownerSlashRepo: String,
        runId: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val cleanRepo = ownerSlashRepo.trim().trim('/')
            require(cleanRepo.count { it == '/' } == 1 && !cleanRepo.contains("..")) {
                "Provide repository as owner/repo."
            }
            require(runId > 0L) { "Valid workflow run ID required." }

            val runReq = githubReq("https://api.github.com/repos/$cleanRepo/actions/runs/$runId", pat).get().build()
            val (status, conclusion, htmlUrl) = httpClient.newCall(runReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Run HTTP ${resp.code}: ${extractMessage(raw)}")
                val o = JSONObject(raw)
                Triple(
                    o.optString("status", "unknown"),
                    o.optString("conclusion", ""),
                    o.optString("html_url", "https://github.com/$cleanRepo/actions/runs/$runId")
                )
            }

            val jobsReq = githubReq("https://api.github.com/repos/$cleanRepo/actions/runs/$runId/jobs?per_page=10", pat).get().build()
            val jobsJson = httpClient.newCall(jobsReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) JSONArray()
                else JSONObject(raw).optJSONArray("jobs") ?: JSONArray()
            }

            val sb = StringBuilder()
            sb.append("Run #$runId: status=$status")
            if (conclusion.isNotBlank()) sb.append(", conclusion=$conclusion")
            sb.append(" ($htmlUrl)")

            var targetJobId = 0L
            for (i in 0 until jobsJson.length()) {
                val job = jobsJson.optJSONObject(i) ?: continue
                val jId = job.optLong("id")
                val jName = job.optString("name", "job")
                val jConclusion = job.optString("conclusion", job.optString("status", ""))
                sb.append("\n- Job '$jName': $jConclusion")
                if (targetJobId == 0L || jConclusion.equals("failure", ignoreCase = true)) {
                    targetJobId = jId
                }
                val steps = job.optJSONArray("steps") ?: JSONArray()
                for (s in 0 until steps.length()) {
                    val step = steps.optJSONObject(s) ?: continue
                    if (step.optString("conclusion").equals("failure", ignoreCase = true)) {
                        sb.append(" [failed step: ${step.optString("name")}]")
                    }
                }
            }

            if (targetJobId > 0L && conclusion.equals("failure", ignoreCase = true)) {
                val logReq = githubReq("https://api.github.com/repos/$cleanRepo/actions/jobs/$targetJobId/logs", pat).get().build()
                val rawLog = runCatching {
                    httpClient.newCall(logReq).execute().use { resp ->
                        if (!resp.isSuccessful) ""
                        else resp.body?.string().orEmpty()
                    }
                }.getOrDefault("")
                if (rawLog.isNotBlank()) {
                    val errorLines = rawLog.lineSequence()
                        .map { it.replace(Regex("""^\d{4}-\d{2}-\d{2}T[\d:.]+Z\s*"""), "").trimEnd() }
                        .filter { line ->
                            val l = line.lowercase()
                            line.startsWith("e: ") ||
                                l.contains("failure: build failed") ||
                                l.contains("execution failed for task") ||
                                l.contains("unresolved reference") ||
                                l.contains("could not resolve") ||
                                l.contains("compilation error") ||
                                l.contains("syntax error") ||
                                l.contains("exception:") ||
                                l.contains("error:")
                        }
                        .take(40)
                        .toList()
                    if (errorLines.isNotEmpty()) {
                        sb.append("\n\nExtracted CI error lines:\n")
                        sb.append(errorLines.joinToString("\n").take(3_500))
                    } else {
                        val tail = rawLog.lines().takeLast(35).joinToString("\n").take(2_500)
                        sb.append("\n\nLog tail:\n").append(tail)
                    }
                }
            }
            sb.toString()
        }
    }

    suspend fun downloadWorkflowApkArtifact(
        ownerSlashRepo: String,
        runId: Long,
        destDir: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val cleanRepo = ownerSlashRepo.trim().trim('/')
            require(cleanRepo.count { it == '/' } == 1 && !cleanRepo.contains("..")) {
                "Provide repository as owner/repo."
            }
            require(runId > 0L) { "Valid workflow run ID required." }

            val artifactsReq = githubReq("https://api.github.com/repos/$cleanRepo/actions/runs/$runId/artifacts", pat)
                .get()
                .build()
            val downloadUrl = httpClient.newCall(artifactsReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Artifacts list HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                val artifacts = JSONObject(raw).optJSONArray("artifacts") ?: JSONArray()
                var chosenUrl = ""
                for (i in 0 until artifacts.length()) {
                    val item = artifacts.optJSONObject(i) ?: continue
                    if (item.optBoolean("expired", false)) continue
                    val name = item.optString("name").lowercase()
                    val url = item.optString("archive_download_url")
                    if (url.isNotBlank() && (name.contains("apk") || chosenUrl.isBlank())) {
                        chosenUrl = url
                        if (name.contains("apk")) break
                    }
                }
                chosenUrl
            }
            require(downloadUrl.isNotBlank()) {
                "No non-expired APK artifact found on GitHub Actions run #$runId."
            }

            val zipReq = githubReq(downloadUrl, pat).get().build()
            val zipBytes = httpClient.newCall(zipReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errRaw = resp.body?.string().orEmpty()
                    throw IllegalStateException("Artifact download HTTP ${resp.code}: ${extractMessage(errRaw)}")
                }
                resp.body?.bytes() ?: error("Empty artifact archive from run #$runId")
            }
            require(zipBytes.size > 64) { "Downloaded artifact zip was unexpectedly small (${zipBytes.size} bytes)." }

            destDir.mkdirs()
            var extractedApk: File? = null
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val cleanName = entry.name.replace('\\', '/').substringAfterLast('/')
                    if (!entry.isDirectory && cleanName.endsWith(".apk", ignoreCase = true) && !cleanName.contains("..")) {
                        val outFile = File(destDir, cleanName)
                        val bytes = zis.readBytes()
                        require(bytes.size >= 64 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
                        ) {
                            "Extracted file $cleanName is not a valid ZIP/APK archive."
                        }
                        outFile.writeBytes(bytes)
                        extractedApk = outFile
                        zis.closeEntry()
                        break
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            extractedApk ?: error("No .apk file found inside GitHub Actions artifact archive for run #$runId.")
        }
    }

    private fun resolveDefaultBranch(pat: String, repoFullName: String): String {
        val req = githubReq("https://api.github.com/repos/$repoFullName", pat).get().build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) "main"
                else JSONObject(resp.body?.string().orEmpty()).optString("default_branch", "main").ifBlank { "main" }
            }
        }.getOrDefault("main")
    }

    suspend fun listReleases(
        ownerSlashRepo: String,
        limit: Int = 10
    ): Result<List<GitHubReleaseInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val clean = ownerSlashRepo.trim().trim('/')
            require(clean.count { it == '/' } == 1 && !clean.contains("..")) {
                "Provide repository as owner/repo."
            }
            val safeLimit = limit.coerceIn(1, 30)
            val req = githubReq("https://api.github.com/repos/$clean/releases?per_page=$safeLimit", pat)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("List releases HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        add(parseReleaseInfo(obj))
                    }
                }
            }
        }
    }

    suspend fun createRelease(
        ownerSlashRepo: String,
        tagName: String,
        name: String = tagName,
        body: String = "",
        targetCommitish: String? = null,
        draft: Boolean = false,
        prerelease: Boolean = false,
        assetFile: File? = null,
        repoAssetPath: String? = null,
        assetName: String? = null,
        assetMimeType: String = "application/octet-stream"
    ): Result<GitHubReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val clean = ownerSlashRepo.trim().trim('/')
            require(clean.count { it == '/' } == 1 && !clean.contains("..")) {
                "Provide repository as owner/repo."
            }
            val cleanTag = tagName.trim()
            require(cleanTag.isNotBlank() && !cleanTag.contains(' ')) {
                "A valid release tag name without spaces (e.g. v1.0.0) is required."
            }

            val payload = JSONObject().apply {
                put("tag_name", cleanTag)
                put("name", name.trim().ifBlank { cleanTag })
                if (body.isNotBlank()) {
                    put("body", body)
                } else {
                    put("generate_release_notes", true)
                }
                if (!targetCommitish.isNullOrBlank()) {
                    put("target_commitish", targetCommitish.trim())
                }
                put("draft", draft)
                put("prerelease", prerelease)
            }.toString()

            val createReq = githubReq("https://api.github.com/repos/$clean/releases", pat)
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            var release = httpClient.newCall(createReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Create release HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                parseReleaseInfo(JSONObject(raw))
            }

            if (assetFile != null && assetFile.exists() && assetFile.isFile) {
                val uploadedUrl = uploadAssetToTemplate(
                    pat = pat,
                    uploadUrlTemplate = release.uploadUrlTemplate,
                    file = assetFile,
                    assetName = assetName?.trim()?.ifBlank { null } ?: assetFile.name,
                    mimeType = assetMimeType
                )
                release = release.copy(
                    assetCount = release.assetCount + 1,
                    uploadedAssetUrls = release.uploadedAssetUrls + uploadedUrl
                )
            } else if (!repoAssetPath.isNullOrBlank()) {
                val cleanRepoPath = repoAssetPath.trim().trimStart('/')
                val branchRef = targetCommitish?.trim()?.ifBlank { null } ?: resolveDefaultBranch(pat, clean)
                val encodedPath = cleanRepoPath.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                val fetchReq = githubReq("https://api.github.com/repos/$clean/contents/$encodedPath?ref=$branchRef", pat)
                    .header("Accept", "application/vnd.github.raw+json")
                    .get()
                    .build()
                val fetchedBytes = httpClient.newCall(fetchReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Fetch repo asset $cleanRepoPath HTTP ${resp.code}")
                    }
                    resp.body?.bytes() ?: ByteArray(0)
                }
                if (fetchedBytes.isNotEmpty()) {
                    val finalName = assetName?.trim()?.ifBlank { null }
                        ?: cleanRepoPath.substringAfterLast('/').ifBlank { "release-artifact.bin" }
                    val uploadedUrl = uploadBytesToTemplate(
                        pat = pat,
                        uploadUrlTemplate = release.uploadUrlTemplate,
                        bytes = fetchedBytes,
                        assetName = finalName,
                        mimeType = assetMimeType
                    )
                    release = release.copy(
                        assetCount = release.assetCount + 1,
                        uploadedAssetUrls = release.uploadedAssetUrls + uploadedUrl
                    )
                }
            }
            release
        }
    }

    suspend fun uploadReleaseAsset(
        ownerSlashRepo: String,
        tagName: String,
        file: File,
        assetName: String = file.name,
        mimeType: String = "application/octet-stream"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val clean = ownerSlashRepo.trim().trim('/')
            require(clean.count { it == '/' } == 1 && !clean.contains("..")) {
                "Provide repository as owner/repo."
            }
            require(file.exists() && file.isFile) { "Asset file does not exist." }
            val encodedTag = URLEncoder.encode(tagName.trim(), "UTF-8").replace("+", "%20")
            val getReq = githubReq("https://api.github.com/repos/$clean/releases/tags/$encodedTag", pat)
                .get()
                .build()
            val uploadUrlTemplate = httpClient.newCall(getReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Find release HTTP ${resp.code}: ${extractMessage(raw)}")
                }
                JSONObject(raw).optString("upload_url")
            }
            uploadAssetToTemplate(pat, uploadUrlTemplate, file, assetName, mimeType)
        }
    }

    private fun uploadAssetToTemplate(
        pat: String,
        uploadUrlTemplate: String,
        file: File,
        assetName: String,
        mimeType: String
    ): String {
        val baseUrl = uploadUrlTemplate.substringBefore('{').trim()
        require(baseUrl.startsWith("https://")) { "Release upload_url missing from GitHub response." }
        val encodedName = URLEncoder.encode(assetName.ifBlank { file.name }, "UTF-8").replace("+", "%20")
        val targetUrl = "$baseUrl?name=$encodedName"
        val media = mimeType.ifBlank { "application/octet-stream" }.toMediaType()
        val req = githubReq(targetUrl, pat)
            .post(file.asRequestBody(media))
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Upload release asset HTTP ${resp.code}: ${extractMessage(raw)}")
            }
            JSONObject(raw).optString("browser_download_url").ifBlank { targetUrl }
        }
    }

    private fun uploadBytesToTemplate(
        pat: String,
        uploadUrlTemplate: String,
        bytes: ByteArray,
        assetName: String,
        mimeType: String
    ): String {
        val baseUrl = uploadUrlTemplate.substringBefore('{').trim()
        require(baseUrl.startsWith("https://")) { "Release upload_url missing from GitHub response." }
        val encodedName = URLEncoder.encode(assetName.ifBlank { "artifact.bin" }, "UTF-8").replace("+", "%20")
        val targetUrl = "$baseUrl?name=$encodedName"
        val media = mimeType.ifBlank { "application/octet-stream" }.toMediaType()
        val req = githubReq(targetUrl, pat)
            .post(bytes.toRequestBody(media))
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Upload release asset HTTP ${resp.code}: ${extractMessage(raw)}")
            }
            JSONObject(raw).optString("browser_download_url").ifBlank { targetUrl }
        }
    }

    private fun parseReleaseInfo(o: JSONObject): GitHubReleaseInfo {
        val assets = o.optJSONArray("assets")
        return GitHubReleaseInfo(
            id = o.optLong("id"),
            tagName = o.optString("tag_name"),
            name = o.optString("name").ifBlank { o.optString("tag_name") },
            htmlUrl = o.optString("html_url"),
            uploadUrlTemplate = o.optString("upload_url"),
            draft = o.optBoolean("draft", false),
            prerelease = o.optBoolean("prerelease", false),
            assetCount = assets?.length() ?: 0
        )
    }

    suspend fun bootstrapWorkspaceTemplates(forceUpdate: Boolean = false): Result<PrivateRepoInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val repo = ensurePrivateWorkspaceRepo().getOrThrow()
                val pat = requirePat()
                val files = linkedMapOf(
                    ".gitignore" to WorkspaceTemplates.GITIGNORE,
                    "README.md" to WorkspaceTemplates.README_MD,
                    ".devcontainer/devcontainer.json" to WorkspaceTemplates.DEVCONTAINER_JSON,
                    "agent_runner/__init__.py" to "# AIO Autonomous Runner package\n",
                    "agent_runner/requirements.txt" to WorkspaceTemplates.REQUIREMENTS_TXT,
                    "agent_runner/autonomous_worker.py" to WorkspaceTemplates.AUTONOMOUS_WORKER_PY,
                    "agent_runner/server.py" to WorkspaceTemplates.SERVER_PY,
                    ".github/workflows/aio-autonomous-task.yml" to WorkspaceTemplates.WORKFLOW_YML
                )
                for ((path, content) in files) {
                    upsertRepoFile(
                        pat = pat,
                        repoFullName = repo.fullName,
                        branch = repo.defaultBranch,
                        path = path,
                        bytes = content.toByteArray(Charsets.UTF_8),
                        commitMessage = "aio-bootstrap: sync $path",
                        skipIfUnchanged = !forceUpdate
                    )
                }
                repo
            }
        }

    suspend fun createOrGetWorkspaceCodespace(
        repo: PrivateRepoInfo,
        preferredMachine: String = ""
    ): Result<CodespaceSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val outcome = computeManager.ensureCodespace(
                ownerSlashRepo = repo.fullName,
                ref = repo.defaultBranch,
                preferredMachine = preferredMachine,
                autoStart = true,
                waitMs = 10_000L
            ).getOrThrow()
            outcome.codespace
        }
    }

    /**
     * Ensures a usable GitHub Codespace exists and is awake/created automatically.
     * When [ownerSlashRepo] is blank and no usable Codespace exists yet, bootstraps the private
     * `aio-workspace` repo first and creates + boots a new Codespace on it.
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
            var resolvedRepo = ownerSlashRepo.trim().trim('/')
            if (resolvedRepo.isBlank()) {
                val existing = computeManager.refreshCodespaces().getOrNull()?.second.orEmpty()
                val usable = existing.firstOrNull {
                    !it.state.contains("delet", true) && !it.state.contains("archiv", true) && !it.state.contains("fail", true)
                }
                if (usable == null) {
                    val ws = bootstrapWorkspaceTemplates(forceUpdate = false).getOrNull()
                    if (ws != null) {
                        resolvedRepo = ws.fullName
                    }
                }
            }
            computeManager.ensureCodespace(
                ownerSlashRepo = resolvedRepo,
                ref = ref,
                preferredMachine = preferredMachine,
                autoStart = autoStart,
                waitMs = waitMs,
                customBridgeUrl = customBridgeUrl
            ).getOrThrow()
        }
    }

    suspend fun executeCommandInCodespace(
        codespaceName: String = "",
        ownerSlashRepo: String = "",
        taskType: String = "shell",
        payload: String,
        cwd: String = "",
        daemonBridgeUrl: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(payload.isNotBlank()) { "Command or Python script payload is required." }
            val cleanName = codespaceName.trim()
            val outcome = if (cleanName.isNotBlank()) {
                var cs = computeManager.getCodespace(cleanName).getOrThrow()
                if (!cs.state.equals("Available", ignoreCase = true)) {
                    computeManager.controlCodespace(cs.name, "start")
                    val deadline = System.currentTimeMillis() + 10_000L
                    while (!cs.state.equals("Available", true) && System.currentTimeMillis() < deadline) {
                        kotlinx.coroutines.delay(2_000L)
                        cs = computeManager.getCodespace(cleanName).getOrNull() ?: break
                    }
                }
                val (url, ok) = if (cs.state.equals("Available", true)) {
                    computeManager.probeCodespaceDaemon(cs.name, daemonBridgeUrl)
                } else {
                    (RemoteComputeManager.normalizeHttpUrl(daemonBridgeUrl).trimEnd('/').ifBlank {
                        "https://${cs.name}-8765.app.github.dev"
                    }) to false
                }
                CodespaceEnsureOutcome(
                    codespace = cs.copy(daemonUrl = url),
                    actionTaken = "checked_named",
                    daemonUrl = url,
                    daemonReachable = ok,
                    note = "Codespace ${cs.displayName} (${cs.state})"
                )
            } else {
                ensureCodespace(
                    ownerSlashRepo = ownerSlashRepo,
                    autoStart = true,
                    waitMs = 12_000L,
                    customBridgeUrl = daemonBridgeUrl
                ).getOrThrow()
            }

            if (!outcome.daemonReachable || outcome.daemonUrl.isBlank()) {
                return@runCatching buildString {
                    append("Codespace ${outcome.codespace.displayName} (${outcome.codespace.name}) on ${outcome.codespace.repository} ")
                    append("is currently ${outcome.codespace.state} (${outcome.actionTaken}). ")
                    if (outcome.codespace.state.equals("Available", ignoreCase = true)) {
                        append("Direct daemon bridge at ${outcome.daemonUrl} is booting or unreachable. Keep port 8765 private whenever supported, ensure AIO_DAEMON_TOKEN is set in Codespaces Secrets (daemon rejects unauthenticated requests with 503/401), or set your Compute Bridge URL in Settings. ")
                    } else {
                        append("It is still waking up/provisioning. ")
                    }
                    append("Open in browser: ${outcome.codespace.webUrl} — or emit `<offload_codespace>` to execute autonomously and sync results.")
                }
            }

            val daemonRepoScope = outcome.codespace.repository.ifBlank { ownerSlashRepo }.ifBlank { WorkspaceTemplates.WORKSPACE_REPO_NAME }
            val daemonToken = getOrCreateDaemonToken(daemonRepoScope)
            val body = JSONObject().apply {
                put("task", taskType.trim().ifBlank { "shell" })
                put("payload", payload)
                if (cwd.isNotBlank()) put("cwd", cwd.trim())
            }.toString()
            val req = Request.Builder()
                .url("${outcome.daemonUrl.trimEnd('/')}/run")
                .header("Authorization", "Bearer $daemonToken")
                .header("User-Agent", "AIO-Mobile/3.2")
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Codespace daemon HTTP ${resp.code}: ${raw.take(200)}")
                }
                val parsed = runCatching { JSONObject(raw) }.getOrNull()
                val exitCode = parsed?.optInt("returncode", 0) ?: 0
                val output = parsed?.optString("output")?.ifBlank { null } ?: raw
                "Codespace ${outcome.codespace.displayName} (exit=$exitCode):\n$output"
            }
        }
    }

    suspend fun syncKeysToGitHubSecrets(
        providersToSync: Set<SecretProviderKey> = SecretProviderKey.entries.toSet()
    ): Result<SecretSyncReport> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val repo = ensurePrivateWorkspaceRepo().getOrThrow()
            val nonBlankSecrets = providersToSync.mapNotNull { provider ->
                val rawVal = keyVault.getKey(provider).trim()
                if (rawVal.isBlank()) null else provider.envVarName to rawVal
            }
            require(nonBlankSecrets.isNotEmpty()) {
                "No non-empty AI provider API keys saved in Settings > Providers yet."
            }

            val csSynced = mutableListOf<String>()
            val actionsSynced = mutableListOf<String>()
            val notes = mutableListOf<String>()

            val csSecretsToSync = nonBlankSecrets + listOf("AIO_DAEMON_TOKEN" to getOrCreateDaemonToken(repo.fullName))

            // 1. User Codespaces Encrypted Secrets scoped to private aio-workspace repo ID
            val csKeyPair = fetchPublicKey(pat, "https://api.github.com/user/codespaces/secrets/public-key")
            if (csKeyPair != null) {
                csSecretsToSync.forEach { (envName, secretVal) ->
                    val sealed = GitHubSealedBoxCrypto.sealToBase64(secretVal, csKeyPair.second)
                    val body = JSONObject().apply {
                        put("encrypted_value", sealed)
                        put("key_id", csKeyPair.first)
                        put("selected_repository_ids", JSONArray().put(repo.id))
                    }.toString()
                    val putReq = githubReq("https://api.github.com/user/codespaces/secrets/$envName", pat)
                        .put(body.toRequestBody(JSON_MEDIA))
                        .build()
                    httpClient.newCall(putReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            csSynced += envName
                        } else {
                            notes += "Codespaces secret $envName HTTP ${resp.code}"
                        }
                    }
                }
            } else {
                notes += "Codespaces secrets public-key unavailable (check codespace:secrets/codespace scope)"
            }

            // 2. Private Repo Actions Encrypted Secrets (powers headless Actions fallback when Codespace sleeps)
            val actionsKeyPair = fetchPublicKey(
                pat,
                "https://api.github.com/repos/${repo.fullName}/actions/secrets/public-key"
            )
            if (actionsKeyPair != null) {
                nonBlankSecrets.forEach { (envName, secretVal) ->
                    val sealed = GitHubSealedBoxCrypto.sealToBase64(secretVal, actionsKeyPair.second)
                    val body = JSONObject().apply {
                        put("encrypted_value", sealed)
                        put("key_id", actionsKeyPair.first)
                    }.toString()
                    val putReq = githubReq(
                        "https://api.github.com/repos/${repo.fullName}/actions/secrets/$envName",
                        pat
                    ).put(body.toRequestBody(JSON_MEDIA)).build()
                    httpClient.newCall(putReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            actionsSynced += envName
                        } else {
                            notes += "Actions secret $envName HTTP ${resp.code}"
                        }
                    }
                }
            } else {
                notes += "Repo Actions secrets public-key unavailable (check repo scope)"
            }

            if (csSynced.isEmpty() && actionsSynced.isEmpty()) {
                throw IllegalStateException("Secret sync failed: ${notes.joinToString("; ")}")
            }
            SecretSyncReport(
                repoFullName = repo.fullName,
                codespaceSynced = csSynced,
                actionsSynced = actionsSynced,
                skippedReason = notes.distinct().joinToString("; ")
            )
        }
    }

    suspend fun dispatchOffloadTask(
        taskId: String,
        conversationId: String,
        messageId: String,
        title: String,
        prompt: String,
        targetType: String,
        providerId: String,
        modelId: String,
        daemonBridgeUrl: String
    ): Result<OffloadedTaskState> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = requirePat()
            val repo = bootstrapWorkspaceTemplates(forceUpdate = false).getOrThrow()

            val specJson = JSONObject().apply {
                put("taskId", taskId)
                put("title", title)
                put("prompt", prompt)
                put("targetType", targetType)
                put("providerId", providerId)
                put("modelId", modelId)
            }.toString(2)

            val initialStateObj = JSONObject().apply {
                put("taskId", taskId)
                put("seq", 1)
                put("phase", "QUEUED")
                put("runnerMode", "HYBRID")
                put("reasoningSummary", "Synced task spec to ${repo.fullName}; ensuring cloud Codespace & runner...")
                put("steps", JSONArray())
                put("activity", JSONArray())
                put("screenshots", JSONArray())
                put("verification", JSONObject().put("passed", false))
                put("artifactPath", "")
                put("error", "")
            }

            upsertRepoFile(
                pat = pat,
                repoFullName = repo.fullName,
                branch = repo.defaultBranch,
                path = "tasks/$taskId/spec.json",
                bytes = specJson.toByteArray(Charsets.UTF_8),
                commitMessage = "aio-task($taskId): queue task spec",
                skipIfUnchanged = false
            )
            upsertRepoFile(
                pat = pat,
                repoFullName = repo.fullName,
                branch = repo.defaultBranch,
                path = "tasks/$taskId/state.json",
                bytes = initialStateObj.toString(2).toByteArray(Charsets.UTF_8),
                commitMessage = "aio-task($taskId): initial queued state",
                skipIfUnchanged = false
            )

            // Proactively find, wake, or create+start a Codespace on aio-workspace cleanly
            val ensured = computeManager.ensureCodespace(
                ownerSlashRepo = repo.fullName,
                ref = repo.defaultBranch,
                autoStart = true,
                waitMs = 8_000L,
                customBridgeUrl = daemonBridgeUrl
            ).getOrNull()

            val cleanDaemon = (ensured?.daemonUrl?.takeIf { ensured.daemonReachable }
                ?: RemoteComputeManager.normalizeHttpUrl(daemonBridgeUrl)).trimEnd('/')
            var chosenMode = OffloadRunnerMode.GITHUB_ACTIONS
            var statusReason = buildString {
                if (ensured != null) {
                    append("${ensured.note} ")
                }
                append("Dispatched to private GitHub Actions runner (${repo.fullName}); continues even if phone locks or powers off.")
            }
            val daemonToken = getOrCreateDaemonToken(repo.fullName)
            runCatching {
                val csKeyPair = fetchPublicKey(pat, "https://api.github.com/user/codespaces/secrets/public-key")
                if (csKeyPair != null) {
                    val sealed = GitHubSealedBoxCrypto.sealToBase64(daemonToken, csKeyPair.second)
                    val secretBody = JSONObject().apply {
                        put("encrypted_value", sealed)
                        put("key_id", csKeyPair.first)
                        put("selected_repository_ids", JSONArray().put(repo.id))
                    }.toString()
                    val putReq = githubReq("https://api.github.com/user/codespaces/secrets/AIO_DAEMON_TOKEN", pat)
                        .put(secretBody.toRequestBody(JSON_MEDIA))
                        .build()
                    httpClient.newCall(putReq).execute().close()
                }
            }
            if (cleanDaemon.isNotBlank()) {
                val startedOnDaemon = runCatching {
                    val req = Request.Builder()
                        .url("$cleanDaemon/tasks")
                        .post(specJson.toRequestBody(JSON_MEDIA))
                        .header("Authorization", "Bearer $daemonToken")
                        .header("User-Agent", "AIO-Mobile/3.2")
                        .build()
                    httpClient.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
                if (startedOnDaemon) {
                    chosenMode = OffloadRunnerMode.CODESPACE_DAEMON
                    val csLabel = ensured?.codespace?.displayName ?: "Codespace"
                    statusReason = "Running live on $csLabel daemon ($cleanDaemon); synced to ${repo.fullName}."
                }
            }

            if (chosenMode == OffloadRunnerMode.GITHUB_ACTIONS) {
                val dispatchBody = JSONObject().apply {
                    put("ref", repo.defaultBranch)
                    put("inputs", JSONObject().apply {
                        put("task_id", taskId)
                        put("resume_from_repo", "true")
                    })
                }.toString()
                val dispatchReq = githubReq(
                    "https://api.github.com/repos/${repo.fullName}/actions/workflows/aio-autonomous-task.yml/dispatches",
                    pat
                ).post(dispatchBody.toRequestBody(JSON_MEDIA)).build()
                httpClient.newCall(dispatchReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        throw IllegalStateException("Workflow dispatch HTTP ${resp.code}: ${extractMessage(raw)}")
                    }
                }
            }

            OffloadedTaskState(
                taskId = taskId,
                conversationId = conversationId,
                messageId = messageId,
                title = title,
                prompt = prompt,
                targetType = targetType,
                repoFullName = repo.fullName,
                runnerMode = chosenMode,
                phase = OffloadPhase.QUEUED,
                seq = 1L,
                reasoningSummary = statusReason,
                workflowRunUrl = "https://github.com/${repo.fullName}/actions/workflows/aio-autonomous-task.yml",
                codespaceName = ensured?.codespace?.name.orEmpty()
            )
        }
    }

    /**
     * Conditional ETag / sinceSeq delta poll. Returns null when nothing changed (HTTP 304 Not Modified).
     */
    suspend fun pollTaskDelta(
        current: OffloadedTaskState,
        daemonBridgeUrl: String
    ): Result<OffloadedTaskState?> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanDaemon = RemoteComputeManager.normalizeHttpUrl(daemonBridgeUrl).trimEnd('/')
            var updated: OffloadedTaskState? = null

            if (current.runnerMode == OffloadRunnerMode.CODESPACE_DAEMON && cleanDaemon.isNotBlank()) {
                val daemonToken = getOrCreateDaemonToken(current.repoFullName)
                val url = "$cleanDaemon/tasks/${current.taskId}/delta?sinceSeq=${current.seq}"
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $daemonToken")
                    .header("User-Agent", "AIO-Mobile/3.1")
                if (current.lastEtag.isNotBlank()) reqBuilder.header("If-None-Match", current.lastEtag)
                val daemonRes = runCatching {
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        when (resp.code) {
                            304 -> Pair(false, null)
                            in 200..299 -> Pair(true, Pair(resp.header("ETag").orEmpty(), resp.body?.string().orEmpty()))
                            else -> Pair(false, null)
                        }
                    }
                }.getOrNull()
                if (daemonRes != null && !daemonRes.first && daemonRes.second == null) {
                    // 304 unchanged on live daemon — zero bytes parsed
                    return@runCatching null
                }
                val payload = daemonRes?.second
                if (payload != null && payload.second.isNotBlank()) {
                    updated = OffloadJsonCodec.parseRemoteStateJson(
                        rawJson = payload.second,
                        existing = current,
                        newEtag = payload.first.ifBlank { current.lastEtag }
                    )
                }
            }

            if (updated == null) {
                val pat = requirePat()
                val reqBuilder = githubReq(
                    "https://api.github.com/repos/${current.repoFullName}/contents/tasks/${current.taskId}/state.json",
                    pat
                )
                if (current.lastEtag.isNotBlank()) {
                    reqBuilder.header("If-None-Match", current.lastEtag)
                }
                httpClient.newCall(reqBuilder.get().build()).execute().use { resp ->
                    if (resp.code == 304) return@runCatching null
                    if (!resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        throw IllegalStateException("Repo state poll HTTP ${resp.code}: ${extractMessage(raw)}")
                    }
                    val etag = resp.header("ETag").orEmpty()
                    val jsonObj = JSONObject(resp.body?.string().orEmpty())
                    val decoded = decodeGitHubContentBase64(jsonObj.optString("content"))
                    updated = OffloadJsonCodec.parseRemoteStateJson(
                        rawJson = decoded,
                        existing = current,
                        newEtag = etag.ifBlank { current.lastEtag }
                    )
                }
            }

            val next = updated ?: return@runCatching null
            // Download any newly published verification screenshots
            val localShots = next.localScreenshotPaths.toMutableList()
            val taskDir = File(appContext.filesDir, "offload_tasks/${next.taskId}/screenshots").apply { mkdirs() }
            next.screenshotPaths.forEach { repoShotPath ->
                val name = repoShotPath.substringAfterLast('/').ifBlank { return@forEach }
                val dest = File(taskDir, name)
                if (!dest.exists()) {
                    val bytes = downloadTaskBinary(next.repoFullName, repoShotPath, cleanDaemon, next.taskId, name)
                    if (bytes != null && bytes.isNotEmpty()) {
                        dest.writeBytes(bytes)
                    }
                }
                if (dest.exists() && dest.absolutePath !in localShots) {
                    localShots += dest.absolutePath
                }
            }

            // Download verified artifact once finished
            var localArtifact = next.localArtifactPath
            if (next.phase == OffloadPhase.VERIFIED && next.artifactRepoPath.isNotBlank() && localArtifact.isBlank()) {
                val pat = keyVault.getCustomKey(RemoteComputeManager.GITHUB_PAT_ALIAS).trim()
                if (pat.isNotBlank()) {
                    val raw = downloadRawTextFromRepo(pat, next.repoFullName, next.artifactRepoPath)
                    if (raw != null && raw.isNotBlank()) {
                        val distDir = File(appContext.filesDir, "offload_tasks/${next.taskId}/dist").apply { mkdirs() }
                        val outFile = File(distDir, next.artifactRepoPath.substringAfterLast('/').ifBlank { "index.html" })
                        outFile.writeText(raw, Charsets.UTF_8)
                        localArtifact = outFile.absolutePath
                    }
                }
            }

            next.copy(
                localScreenshotPaths = localShots,
                localArtifactPath = localArtifact
            )
        }
    }

    suspend fun listRepoTree(repoFullName: String, branch: String = "main"): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pat = requirePat()
                val req = githubReq(
                    "https://api.github.com/repos/$repoFullName/git/trees/$branch?recursive=1",
                    pat
                ).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${extractMessage(raw)}")
                    val arr = JSONObject(raw).optJSONArray("tree") ?: JSONArray()
                    val paths = (0 until minOf(arr.length(), 140)).mapNotNull { i ->
                        val item = arr.optJSONObject(i) ?: return@mapNotNull null
                        val p = item.optString("path")
                        if (item.optString("type") == "tree") "$p/" else p
                    }
                    paths.joinToString("\n")
                }
            }
        }

    suspend fun readRepoFile(repoFullName: String, path: String, ref: String = "main"): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pat = requirePat()
                downloadRawTextFromRepo(pat, repoFullName, path, ref)
                    ?: throw IllegalStateException("File $path not found in $repoFullName")
            }
        }

    suspend fun searchRepoCode(repoFullName: String, query: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pat = requirePat()
                val encodedQ = URLEncoder.encode("$query repo:$repoFullName", "UTF-8")
                val req = githubReq("https://api.github.com/search/code?q=$encodedQ&per_page=15", pat).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${extractMessage(raw)}")
                    val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                    buildString {
                        for (i in 0 until items.length()) {
                            val o = items.optJSONObject(i) ?: continue
                            append("- ${o.optString("path")}\n")
                        }
                    }.ifBlank { "No code matches for '$query' in $repoFullName." }
                }
            }
        }

    private fun downloadTaskBinary(
        repoFullName: String,
        repoPath: String,
        cleanDaemon: String,
        taskId: String,
        fileName: String
    ): ByteArray? {
        if (cleanDaemon.isNotBlank()) {
            val daemonToken = getOrCreateDaemonToken(repoFullName)
            val daemonRes = runCatching {
                val req = Request.Builder()
                    .url("$cleanDaemon/tasks/$taskId/screenshot/$fileName")
                    .header("Authorization", "Bearer $daemonToken")
                    .header("User-Agent", "AIO-Mobile/3.1")
                    .build()
                httpClient.newCall(req).execute().use { if (it.isSuccessful) it.body?.bytes() else null }
            }.getOrNull()
            if (daemonRes != null) return daemonRes
        }
        val pat = keyVault.getCustomKey(RemoteComputeManager.GITHUB_PAT_ALIAS).trim()
        if (pat.isBlank()) return null
        val encodedPath = repoPath.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val req = githubReq("https://api.github.com/repos/$repoFullName/contents/$encodedPath", pat)
            .header("Accept", "application/vnd.github.raw+json")
            .get()
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { if (it.isSuccessful) it.body?.bytes() else null }
        }.getOrNull()
    }

    private fun downloadRawTextFromRepo(pat: String, repoFullName: String, path: String, ref: String = "main"): String? {
        val cleanPath = path.trimStart('/')
        val encodedPath = cleanPath.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val req = githubReq("https://api.github.com/repos/$repoFullName/contents/$encodedPath?ref=$ref", pat)
            .header("Accept", "application/vnd.github.raw+json")
            .get()
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }

    private fun fetchPublicKey(pat: String, url: String): Pair<String, String>? = runCatching {
        httpClient.newCall(githubReq(url, pat).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val o = JSONObject(resp.body?.string().orEmpty())
            val keyId = o.optString("key_id")
            val key = o.optString("key")
            if (keyId.isBlank() || key.isBlank()) null else keyId to key
        }
    }.getOrNull()

    private fun upsertRepoFile(
        pat: String,
        repoFullName: String,
        branch: String,
        path: String,
        bytes: ByteArray,
        commitMessage: String,
        skipIfUnchanged: Boolean
    ) {
        val cleanPath = path.trimStart('/')
        val encodedPath = cleanPath.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val apiUrl = "https://api.github.com/repos/$repoFullName/contents/$encodedPath"
        var existingSha: String? = null
        var existingBytes: ByteArray? = null

        httpClient.newCall(githubReq("$apiUrl?ref=$branch", pat).get().build()).execute().use { resp ->
            if (resp.isSuccessful) {
                val o = JSONObject(resp.body?.string().orEmpty())
                existingSha = o.optString("sha").takeIf { it.isNotBlank() }
                if (skipIfUnchanged) {
                    val contentB64 = o.optString("content")
                    if (contentB64.isNotBlank()) {
                        existingBytes = runCatching {
                            GitHubSealedBoxCrypto.decodeBase64(contentB64)
                        }.getOrNull()
                    }
                }
            }
        }

        if (skipIfUnchanged && existingBytes != null && existingBytes.contentEquals(bytes)) {
            return
        }

        val body = JSONObject().apply {
            put("message", commitMessage)
            put("content", GitHubSealedBoxCrypto.encodeBase64(bytes))
            put("branch", branch)
            if (!existingSha.isNullOrBlank()) put("sha", existingSha)
        }.toString()
        httpClient.newCall(githubReq(apiUrl, pat).put(body.toRequestBody(JSON_MEDIA)).build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val raw = resp.body?.string().orEmpty()
                throw IllegalStateException("GitHub write $path HTTP ${resp.code}: ${extractMessage(raw)}")
            }
        }
    }

    private fun parseRepoInfo(o: JSONObject, owner: String, repoName: String): PrivateRepoInfo = PrivateRepoInfo(
        id = o.optLong("id"),
        fullName = o.optString("full_name", "$owner/$repoName"),
        owner = o.optJSONObject("owner")?.optString("login").orEmpty().ifBlank { owner },
        name = o.optString("name", repoName),
        htmlUrl = o.optString("html_url", "https://github.com/$owner/$repoName"),
        defaultBranch = o.optString("default_branch", "main").ifBlank { "main" },
        isPrivate = o.optBoolean("private", true)
    )

    private fun decodeGitHubContentBase64(encoded: String): String {
        val decoded = GitHubSealedBoxCrypto.decodeBase64(encoded)
        return String(decoded, Charsets.UTF_8)
    }

    private fun extractMessage(raw: String): String =
        runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty().ifBlank { raw.take(160) }

    companion object {
        private val JSON_MEDIA = "application/json; charset=UTF-8".toMediaType()
    }
}
